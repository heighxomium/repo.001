#!/usr/bin/env python3
"""Refresh the hero rates and tiers in heroes.json from the Rone Arena API.

This is the script the refresh plan (scripts/refresh.yml) describes. It reads
the scope from the plan, so it writes only the fields the plan allows, and it
writes nothing at all unless the run completes and the result validates.

What it does:
  1. Reads the plan. If the rates task is disabled, there is nothing to do.
  2. Requests the declared scope (all ranks, the declared number of days) from
     the hosted API. One request returns the whole roster, so a run costs one
     call; the API allows 50 requests every 10 seconds per address, and a 429
     carrying UPSTREAM_RATE_LIMITED means the game's own service is throttling
     and the answer is to wait, not to retry harder.
  3. Validates the response before trusting it: the envelope, the roster size,
     unique known ids, every rate a finite decimal in [0, 1], and complete
     coverage of the roster.
  4. Computes the tier with the declared method (scripts/tier_method.py):
     shrink the win rate toward the roster mean, gate the heroes whose sample
     is too thin to rank, band the rest by score, damp the boundary, and apply
     the absolute floors as a downward veto.
  5. Writes a temporary file, validates it, and only then replaces
     heroes.json. A failed run leaves the previous file untouched.

The rates are used exactly as the API reports them. The win rate and the
appearance rate are decimals already; the ban rate is the share of the hero's
appearances that ended in a ban, which is the published definition the tier
list is built on, and it is not scaled.

Usage:
  python3 scripts/update_hero_rates.py                    # refresh heroes.json
  python3 scripts/update_hero_rates.py --check            # report, write nothing
  python3 scripts/update_hero_rates.py --input FILE       # use a captured response
  python3 scripts/update_hero_rates.py --output FILE      # write somewhere else
  python3 scripts/update_hero_rates.py --source URL       # override the API host

Exit codes: 0 = the file is up to date (or was written), 1 = the run failed
and the existing file was left untouched, 2 = usage or environment error.
"""
import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import refresh_plan  # noqa: E402  (same directory; needs PyYAML)
import tier_method  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
HEROES_PATH = ROOT / "app" / "src" / "main" / "assets" / "heroes.json"
PLAN_PATH = Path(__file__).resolve().parent / "refresh.yml"

DEFAULT_SOURCE = "https://arena.rone.dev"
FAILOVER_SOURCE = "https://arena.fastapicloud.dev"

# The service terms ask every caller to identify itself. The terms also say
# not to put an email address in the User-Agent when a permission has been
# issued, because that form is published; a repository address is used for the
# same reason.
USER_AGENT = "MLBBPlus/1.0 (+https://github.com/heighxomium/repo.001)"

TIERS = tier_method.TIERS

# The sentence about the rates always ends with this phrase. Finding the end
# of the sentence by its phrase rather than by the first full stop keeps the
# replacement idempotent.
RATE_SENTENCE_END = "not live ranked data"


class RunError(Exception):
    """A failure that must leave the existing file untouched."""


# ---------------------------------------------------------------------------
# Fetching
# ---------------------------------------------------------------------------

def fetch_json(url, timeout=120, attempts=4):
    """GET a URL and parse the JSON body, handling the documented failures.

    - A 429 without a body code means this address is over the limit: wait out
      the block and try again, once at a time.
    - A 429 carrying UPSTREAM_RATE_LIMITED means the game's own service is
      throttling: waiting a few minutes is the answer, and hammering it makes
      it worse.
    - A 503 means the host is shedding load or in maintenance. The body names
      the alternative endpoint, so read it rather than assuming a host.
    """
    delay = 10
    last = None
    for _attempt in range(1, attempts + 1):
        request = urllib.request.Request(url, headers={
            "User-Agent": USER_AGENT,
            "Accept": "application/json",
        })
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                body = response.read().decode("utf-8")
                print("  HTTP %s, %s, %d bytes"
                      % (response.status,
                         response.headers.get("Content-Type", "?"), len(body)))
            payload = json.loads(body)
            if not isinstance(payload, dict):
                raise RunError(
                    "the response was not an object. It began with: %s"
                    % " ".join(body[:300].split()))
            return payload
        except urllib.error.HTTPError as exc:
            body = exc.read().decode("utf-8", "replace")
            last = "HTTP %s from %s" % (exc.code, url)
            code = None
            try:
                code = json.loads(body).get("code")
            except ValueError:
                pass
            if exc.code == 429:
                if code == "UPSTREAM_RATE_LIMITED" or "UPSTREAM_RATE_LIMITED" in body:
                    raise RunError(
                        "the game service is rate limiting us (UPSTREAM_RATE_LIMITED). "
                        "This is not something to retry quickly; the existing file was "
                        "left untouched.")
                print("  rate limited by this address, waiting %ds" % delay)
                time.sleep(delay)
                delay += 10
                continue
            if exc.code == 503:
                alternative = alternative_endpoint(body)
                raise RunError(
                    "the service is shedding load or in maintenance (%s).%s The "
                    "existing file was left untouched."
                    % (last, (" It names an alternative endpoint: %s." % alternative)
                       if alternative else ""))
            if exc.code == 403:
                raise RunError(
                    "%s. The service documents a failover host (%s); the existing "
                    "file was left untouched." % (last, FAILOVER_SOURCE))
            raise RunError("%s. The existing file was left untouched." % last)
        except urllib.error.URLError as exc:
            last = "%s" % exc.reason
            print("  %s, retrying in %ds" % (last, delay))
            time.sleep(delay)
            delay += 10
        except ValueError as exc:
            raise RunError("the response was not JSON (%s). The existing file was "
                           "left untouched." % exc)
    raise RunError("%s after %d attempts. The existing file was left untouched."
                   % (last, attempts))


def alternative_endpoint(body):
    """The body of a 503 names the host to use instead, if there is one."""
    try:
        payload = json.loads(body)
    except ValueError:
        return None
    for key in ("alternative_endpoint", "alternativeEndpoint", "data"):
        value = payload.get(key)
        if isinstance(value, str) and value.startswith("http"):
            return value
        if isinstance(value, dict):
            for inner in ("alternative_endpoint", "alternativeEndpoint", "url"):
                if isinstance(value.get(inner), str):
                    return value[inner]
    return None


def fetch_payload(source, endpoint, params, size=200):
    """One request returns the whole roster, so a run costs one call."""
    query = dict(params)
    query["size"] = size
    url = "%s%s?%s" % (source.rstrip("/"), endpoint,
                       urllib.parse.urlencode(query))
    print("  GET %s" % url)
    return fetch_json(url)


def read_envelope(payload):
    """Check the envelope and return (data, records)."""
    if not isinstance(payload, dict):
        raise RunError("the response was not an object")
    if payload.get("code") != 0:
        raise RunError("the service answered with code %r" % payload.get("code"))
    data = payload.get("data")
    if not isinstance(data, dict):
        raise RunError("the response carried no data object")
    records = data.get("records")
    if not isinstance(records, list) or not records:
        raise RunError("the response carried no records")
    return data, records


# ---------------------------------------------------------------------------
# Reading the response
# ---------------------------------------------------------------------------

def read_records(records):
    """Pull the three rates and the id out of each record."""
    out = {}
    for index, row in enumerate(records):
        payload = row.get("data") if isinstance(row, dict) else None
        if not isinstance(payload, dict):
            raise RunError("record %d has no data object" % index)
        hero_id = payload.get("main_heroid")
        if not isinstance(hero_id, int) or isinstance(hero_id, bool):
            raise RunError("record %d has no numeric main_heroid" % index)
        if hero_id in out:
            raise RunError("hero id %d appears twice in the response" % hero_id)
        rates = {}
        for key in ("main_hero_win_rate", "main_hero_appearance_rate",
                    "main_hero_ban_rate"):
            value = payload.get(key)
            if not isinstance(value, (int, float)) or isinstance(value, bool):
                raise RunError("hero %d has a non-numeric %s" % (hero_id, key))
            if not 0.0 <= float(value) <= 1.0:
                raise RunError("hero %d has %s=%r, outside 0 to 1"
                               % (hero_id, key, value))
            rates[key] = float(value)
        name = ""
        hero = payload.get("main_hero")
        if isinstance(hero, dict) and isinstance(hero.get("data"), dict):
            name = str(hero["data"].get("name") or "")
        out[hero_id] = {
            "id": hero_id,
            "name": name,
            "winRate": rates["main_hero_win_rate"],
            "pickRate": rates["main_hero_appearance_rate"],
            "banRate": rates["main_hero_ban_rate"],
        }
    return out


def validate_coverage(rates, roster_ids):
    """Every hero in the roster must be measured, and no stranger may appear."""
    missing = sorted(roster_ids - set(rates))
    if missing:
        raise RunError("the response is missing %d hero(s) from the roster: %s"
                       % (len(missing), ", ".join(str(h) for h in missing[:10])))
    unknown = sorted(set(rates) - roster_ids)
    if unknown:
        raise RunError("the response carries %d hero(s) that are not in the "
                       "roster: %s"
                       % (len(unknown), ", ".join(str(h) for h in unknown[:10])))


def trim_response(payload):
    """The part of the response the updater reads, and nothing else.

    The service also sends the head-to-head records and the portrait URLs.
    Neither is used to build a tier, and keeping them would make the test
    fixture several times larger than the data it proves.
    """
    data, records = read_envelope(payload)
    kept = []
    for row in records:
        source = row.get("data") if isinstance(row, dict) else None
        if not isinstance(source, dict):
            continue
        hero = source.get("main_hero")
        name = ""
        if isinstance(hero, dict) and isinstance(hero.get("data"), dict):
            name = str(hero["data"].get("name") or "")
        kept.append({"data": {
            "main_hero": {"data": {"name": name}},
            "main_heroid": source.get("main_heroid"),
            "main_hero_win_rate": source.get("main_hero_win_rate"),
            "main_hero_appearance_rate": source.get("main_hero_appearance_rate"),
            "main_hero_ban_rate": source.get("main_hero_ban_rate"),
        }})
    return {"code": payload.get("code"), "message": payload.get("message"),
            "data": {"records": kept, "total": data.get("total", len(kept))},
            "traceID": payload.get("traceID")}


# ---------------------------------------------------------------------------
# Writing
# ---------------------------------------------------------------------------

def apply_to_document(doc, rates, result, run_date, scope, days, plan_patch,
                      attribution):
    """Write only the fields the plan allows. Everything else is untouched."""
    tiers = result["tiers"]
    written = []
    for hero in doc.get("heroes", []):
        hero_id = hero.get("id")
        record = rates.get(hero_id)
        if not record:
            continue
        hero["winRate"] = round(record["winRate"], 6)
        hero["pickRate"] = round(record["pickRate"], 6)
        hero["banRate"] = round(record["banRate"], 6)
        hero["tier"] = tiers[hero_id]
        hero["isMeta"] = tiers[hero_id] == "S+"
        hero["tierUpdated"] = run_date
        hero["tierSource"] = "%s, %s (win rate + 0.25 x ban rate)" % (
            attribution.get("sourceName", "Rone Arena API"), scope)
        hero["tierSourceUrl"] = attribution.get("sourceUrl", "")
        hero["tierPatch"] = plan_patch
        written.append(hero_id)

    snapshot = doc.get("tierSnapshot") or {}
    snapshot.update({
        "patch": plan_patch,
        "updated": run_date,
        "scope": "All ranks, all lanes",
        "source": attribution.get("sourceName", "Rone Arena API"),
        "url": attribution.get("sourceUrl", ""),
        "method": ("Win rate + 0.25 x ban rate. The win rate is shrunk toward "
                   "the roster mean by sample size, the roster is banded by "
                   "score (S+ 10 %, S 25 %, A 55 %, B 80 %, C the rest), the "
                   "absolute floors are applied as a downward veto, and the "
                   "tier boundary is damped by 0.4 points."),
        "counts": tier_method.counts(tiers),
    })
    doc["tierSnapshot"] = snapshot

    # The version keeps its patch prefix, which the asset validator compares
    # with patch_notes.json, and carries the date of this refresh.
    version = str(doc.get("version", ""))
    prefix = version.split("-")[0] or plan_patch
    doc["version"] = "%s-tier-%s" % (prefix, run_date)
    doc["updated"] = run_date

    # The source prose names where the rates came from. Only the sentence
    # about the rates is replaced; the rest of the provenance is content
    # information and stays. The credit and the non-affiliation line the data
    # requires are appended, so a reader of the numbers sees them.
    source = str(doc.get("source", ""))
    new_sentence = (
        "Win/Pick/Ban rates are all-ranks figures over the past %d days, "
        "measured %s, sourced from the %s, which reads Moonton's public game "
        "services. They shift daily, treat as tier guidance not live ranked "
        "data." % (days, run_date, attribution.get("sourceName", "Rone Arena API")))
    source = replace_rate_sentence(source, new_sentence)
    credit = str(attribution.get("credit") or "").strip()
    non_affiliation = str(attribution.get("nonAffiliation") or "").strip()
    lines = [source.rstrip()]
    if credit and credit not in source:
        lines.append(credit)
    if non_affiliation and non_affiliation not in source:
        lines.append(non_affiliation)
    doc["source"] = "\n".join(lines)

    doc["_meta"] = {
        "schemaVersion": 1,
        "dataVersion": "%sT%sZ" % (run_date,
                                   datetime.now(timezone.utc).strftime("%H:%M:%S")),
        "gamePatch": plan_patch,
        "source": "Rone Arena API (aggregating Moonton's game service)",
        "tierMethod": {
            "bands": dict(result["params"]["bands"]),
            "floors": dict(result["params"]["floors"]),
            "shrinkPriorAppearance": result["params"]["shrinkPriorAppearance"],
            "unstableAppearance": result["params"]["unstableAppearance"],
            "hysteresis": result["params"]["hysteresis"],
            "adjusted": sorted(result["adjusted"]),
            "gated": sorted(result["gated"]),
        },
    }
    return written


def replace_rate_sentence(source, replacement):
    """Replace the sentence about the rates, and only that sentence.

    The sentence always ends with the same phrase, so the end of the sentence
    is found by that phrase rather than by the first full stop: the replacement
    itself contains a full stop, and looking for the first one would cut the
    sentence in half and duplicate its tail on the next run.
    """
    marker = "Win/Pick/Ban rates"
    index = source.find(marker)
    if index < 0:
        return (source + " " + replacement).strip()
    end = source.find(RATE_SENTENCE_END, index)
    if end < 0:
        end = source.find(". ", index)
        if end < 0:
            return (source + " " + replacement).strip()
    else:
        end += len(RATE_SENTENCE_END)
    return (source[:index] + replacement.rstrip(".") + source[end:]).strip()


def write_atomically(doc, path):
    """Write to a temporary file, then replace. Never a half-written file."""
    text = json.dumps(doc, ensure_ascii=False, indent=2) + "\n"
    temporary = path.with_suffix(path.suffix + ".tmp")
    try:
        with temporary.open("w", encoding="utf-8") as handle:
            handle.write(text)
            handle.flush()
            os.fsync(handle.fileno())
        # Read it back and parse it before it is allowed to replace the good
        # file: a truncated or malformed write must never reach the bundle.
        json.loads(temporary.read_text(encoding="utf-8"))
        temporary.replace(path)
    finally:
        if temporary.exists():
            temporary.unlink()


def without_dates(doc):
    """The document with the dates taken out.

    A weekly run almost never changes a rate, and a commit that only moves a
    date is noise. The dates are the fields that say when the snapshot was
    taken; everything else is what it says.
    """
    copy = json.loads(json.dumps(doc))
    copy.pop("updated", None)
    version = str(copy.get("version", ""))
    if "-tier-" in version:
        copy["version"] = version.split("-tier-")[0]
    meta = copy.get("_meta") or {}
    meta.pop("dataVersion", None)
    snapshot = copy.get("tierSnapshot") or {}
    snapshot.pop("updated", None)
    # The source prose carries the date it measured the rates on.
    copy["source"] = re.sub(r"\b\d{4}-\d{2}-\d{2}\b", "",
                            str(copy.get("source", "")))
    for hero in copy.get("heroes", []):
        hero.pop("tierUpdated", None)
    return copy


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

def main(argv=None):
    parser = argparse.ArgumentParser(
        description=__doc__,
        formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true",
                        help="fetch and report what would change; write nothing")
    parser.add_argument("--source", default=DEFAULT_SOURCE,
                        help="API host to use (default: %s)" % DEFAULT_SOURCE)
    parser.add_argument("--plan", default=str(PLAN_PATH),
                        help="path to the refresh plan")
    parser.add_argument("--input", default=None,
                        help="read a captured API response instead of fetching")
    parser.add_argument("--heroes", default=str(HEROES_PATH),
                        help="the heroes.json to read (default: the bundled one)")
    parser.add_argument("--output", default=None,
                        help="write the result here instead of overwriting the "
                             "heroes.json that was read")
    parser.add_argument("--emit-fixture", default=None,
                        help="write the trimmed response the run used here, so "
                             "the test fixture matches what the service sent")
    parser.add_argument("--only-if-changed", action="store_true",
                        help="do not write when only the dates changed")
    args = parser.parse_args(argv)

    plan = refresh_plan.load_plan(Path(args.plan))
    report = refresh_plan.Report()
    refresh_plan.validate_structure(plan, report)
    if report.errors:
        print("\nThe plan is not valid, so nothing was fetched.")
        return 1

    heroes_task = ((plan.get("datasets") or {}).get("heroes") or {}).get("tasks") or {}
    rates_task = heroes_task.get("rates") or {}
    tier_task = heroes_task.get("tier") or {}
    if not rates_task.get("enabled"):
        print("The plan does not enable the rates task. Nothing to do.")
        return 0

    endpoint = rates_task.get("endpoint", "/api/heroes/rank")
    params = dict(rates_task.get("params") or {})
    params.pop("size", None)
    tier_params = dict(tier_task.get("params") or {})
    plan_patch = str(plan.get("patch"))
    attribution = plan.get("attribution") or {}

    print("Refresh scope")
    print("-------------")
    print("  endpoint     %s" % endpoint)
    print("  params       %s" % params)
    print("  method       %s" % tier_task.get("method"))
    print("  patch        %s" % plan_patch)
    print("  publishing   %s" % ((plan.get("publish") or {}).get("mode")))

    source_path = Path(args.heroes)
    target = Path(args.output) if args.output else source_path
    if not source_path.is_file():
        print("\n%s is missing, so there is nothing to refresh." % source_path)
        return 2
    doc = json.loads(source_path.read_text(encoding="utf-8"))
    roster_ids = {hero.get("id") for hero in doc.get("heroes", []) if hero.get("id")}

    print("\nFetching")
    print("-------")
    try:
        if args.input:
            payload = json.loads(Path(args.input).read_text(encoding="utf-8"))
            print("  reading the captured response %s" % args.input)
        else:
            payload = fetch_payload(args.source, endpoint, params)
        data, records = read_envelope(payload)
        rates = read_records(records)
        validate_coverage(rates, roster_ids)
    except RunError as exc:
        print("\nFAILED: %s" % exc)
        return 1
    except (OSError, ValueError) as exc:
        print("\nFAILED: could not read the response (%s). The existing file was "
              "left untouched." % exc)
        return 1

    total = data.get("total")
    print("  %d records, service reports %s, roster has %d"
          % (len(rates), total, len(roster_ids)))
    if isinstance(total, int) and total != len(rates):
        print("\nFAILED: the service reports %d records but sent %d. The "
              "existing file was left untouched." % (total, len(rates)))
        return 1

    if args.emit_fixture:
        fixture = Path(args.emit_fixture)
        fixture.parent.mkdir(parents=True, exist_ok=True)
        fixture.write_text(
            json.dumps(trim_response(payload), ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8")
        print("  wrote the trimmed response to %s" % fixture)

    result = tier_method.compute([rates[hero_id] for hero_id in sorted(rates)],
                                 {hero.get("id"): hero.get("tier")
                                  for hero in doc.get("heroes", [])},
                                 tier_params)
    result["params"] = tier_params
    tiers = result["tiers"]
    counts = tier_method.counts(tiers)

    print("\nResult")
    print("------")
    print("  mean win rate (weighted) %.4f" % result["mean"])
    print("  tiers  " + "  ".join("%s=%d" % (t, counts.get(t, 0)) for t in TIERS))
    print("  gated (too few games, tier carried) %d" % len(result["gated"]))
    print("  held by the damping                 %d" % len(result["held"]))

    previous = {hero.get("id"): hero.get("tier") for hero in doc.get("heroes", [])}
    changed = [hero_id for hero_id, tier in tiers.items()
               if previous.get(hero_id) != tier]
    print("  tier changes %d of %d" % (len(changed), len(roster_ids)))
    if changed:
        by_id = {hero.get("id"): hero for hero in doc.get("heroes", [])}
        for hero_id in sorted(changed)[:10]:
            hero = by_id.get(hero_id, {})
            print("    %-14s %s -> %s" % (hero.get("name"), previous.get(hero_id),
                                          tiers[hero_id]))
        if len(changed) > 10:
            print("    ... and %d more" % (len(changed) - 10))

    if args.check:
        print("\n--check: nothing was written.")
        return 0

    run_date = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    days = int(params.get("days", 7))
    scope = "all ranks, past %d days" % days
    before = json.loads(target.read_text(encoding="utf-8")) if target.is_file() else None
    apply_to_document(doc, rates, result, run_date, scope, days, plan_patch,
                      attribution)
    if args.only_if_changed and before is not None \
            and without_dates(before) == without_dates(doc):
        print("\nNothing changed but the dates, so %s was left as it was." % target)
        return 0
    write_atomically(doc, target)
    print("\nWrote %s" % target)
    print("Run scripts/validate_assets.py and scripts/refresh_plan.py --check "
          "before publishing.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        print("\ninterrupted")
        sys.exit(2)
    except RunError as exc:
        print("\nFAILED: %s" % exc)
        sys.exit(1)
