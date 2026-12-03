#!/usr/bin/env python3
"""Validate the data refresh plan (scripts/refresh.yml) and run the checks it names.

The plan is the scope contract for a data refresh: which datasets change, which
fields the updater may write, which checks prove the work happened, and how the
result is published. This script is the gate in front of it.

What it does:
  1. Loads the plan and rejects anything it does not understand. Unknown keys
     are errors, never "off" — a typo in a key must not silently disable a
     task.
  2. Checks the plan against the assets it describes: the files exist, their
     patch numbers agree with the plan, and every enabled task names checks
     that exist.
  3. Runs the checks the plan names, and reports each one as PASS or FAIL.
  4. Prints the write scope: exactly which fields this run may change, and
     which fields it must not.

Usage:
  python3 scripts/refresh_plan.py            # print the plan and its scope
  python3 scripts/refresh_plan.py --check    # validate and run the checks (CI)

Exit codes: 0 = plan valid and every named check passed, 1 = a failure,
2 = usage or environment error (missing PyYAML, unreadable plan).

Requires PyYAML. Install it with: pip install -r scripts/requirements.txt
"""
import argparse
import json
import sys
from pathlib import Path

try:
    import yaml
except ImportError:  # pragma: no cover - environment problem, not a plan problem
    print("PyYAML is required to read the refresh plan.")
    print("Install it with: pip install -r scripts/requirements.txt")
    sys.exit(2)

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tier_method  # noqa: E402  (the tier method, shared with the updater)

ROOT = Path(__file__).resolve().parent.parent
PLAN_PATH = Path(__file__).resolve().parent / "refresh.yml"
ASSETS = ROOT / "app" / "src" / "main" / "assets"

SUPPORTED_SCHEMA_VERSION = 1
SERVERS = ("original", "advanced")
PUBLISH_MODES = ("pull-request", "commit")

# ---------------------------------------------------------------------------
# The vocabulary. A plan may narrow what a task may write, never widen it.
# ---------------------------------------------------------------------------

# Fields a task type is allowed to write at all. The plan's `write` list must
# be a subset; anything else is an error.
TASK_ALLOWED_WRITE = {
    "rates": {"winRate", "pickRate", "banRate"},
    "tier": {"tier", "isMeta", "tierUpdated", "tierSource", "tierSourceUrl",
             "tierPatch"},
    "provenance": {"_meta", "version", "updated", "source", "tierSnapshot"},
    "prices": {"price", "sellPrice"},
    "portraits": {"image"},
}

# Keys each level of the plan may contain.
PLAN_KEYS = {"schemaVersion", "patch", "server", "publish", "datasets",
             "attribution"}
ATTRIBUTION_KEYS = {"credit", "nonAffiliation", "sourceName", "sourceUrl"}
PUBLISH_KEYS = {"mode", "validate", "branch"}
DATASET_KEYS = {"file", "files", "tasks", "enabled", "verify_only", "source", "verify"}
TASK_KEYS = {"enabled", "source", "endpoint", "params", "method", "write",
             "verify", "never_write", "fields", "verify_only", "reason",
             "ban_rate_basis"}

# The parameters of the tier method, declared in the plan so they are reviewed
# as data rather than buried in code.
TIER_PARAM_KEYS = {"bands", "floors", "shrinkPriorAppearance",
                   "unstableAppearance", "hysteresis"}
TIER_TIERS = ("S+", "S", "A", "B", "C")

# The ban rate as the API reports it: the share of the hero's appearances that
# ended in a ban. This is the published definition, and it is used unchanged.
# Scaling it by the appearance rate would demote exactly the heroes the
# published tier list ranks highest.
BAN_RATE_BASES = {"per-appearance"}

# The measurement scope this project agreed on for the rate refresh:
# all ranks over the past 7 days (see docs/temp/canvas-12022026.md, open
# decision 3, and docs/temp/review-2026-12-03.md). A plan may ask for a
# different window, but it has to say why, so the change is reviewed rather
# than slipped in.
AGREED_SCOPE = {"days": 7, "rank": "all"}

# Checks this script can actually run. A plan may only name checks that exist:
# that is what turns a checkbox into a claim.
CHECKS = {
    "rates.units": "every winRate / pickRate / banRate is a decimal in [0, 1]",
    "rates.coverage": "every hero carries all three rates",
    "tier.invariant": "isMeta is true exactly when tier is S+",
    "tier.counts": "tierSnapshot.counts matches the real tier distribution",
    "tier.monotonic": "among heroes with stable samples, a higher score never has a worse tier",
    "provenance.version": "root version / updated / source are present and agree with the plan patch",
    "items.price": "shop items have a positive price and sellPrice <= price",
    "portraits.present": "every declared local portrait path resolves to a file",
    "patchnotes.ids": "every patch-change id resolves to a roster hero or item",
    "guides.patch": "every guide's meta.patch matches the plan patch",
}

# Tasks that take no `write` list because they never write.
VERIFY_ONLY_TASKS = {"content"}


class Report:
    def __init__(self):
        self.errors = []
        self.warnings = []
        self.passed = []

    def error(self, msg):
        self.errors.append(msg)
        print("ERROR: %s" % msg)

    def warn(self, msg):
        self.warnings.append(msg)
        print("WARN:  %s" % msg)

    def ok(self, msg):
        self.passed.append(msg)
        print("PASS:  %s" % msg)


# ---------------------------------------------------------------------------
# Loading and schema checks
# ---------------------------------------------------------------------------

def load_plan(path):
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as exc:
        print("Could not read %s: %s" % (path, exc))
        sys.exit(2)
    try:
        plan = yaml.safe_load(text)
    except yaml.YAMLError as exc:
        print("%s is not valid YAML: %s" % (path, exc))
        sys.exit(2)
    if not isinstance(plan, dict):
        print("%s must contain a mapping at the top level." % path)
        sys.exit(2)
    return plan


def unknown_keys(mapping, allowed, where, report):
    for key in mapping:
        if key not in allowed:
            report.error("%s: unknown key %r (allowed: %s)"
                         % (where, key, ", ".join(sorted(allowed))))


def dataset_files(dataset):
    """The asset paths a dataset covers: one exact file, or a list of globs."""
    paths = []
    if dataset.get("file"):
        paths.append(dataset["file"])
    for pattern in dataset.get("files") or []:
        paths.append(pattern)
    return paths


def validate_structure(plan, report):
    unknown_keys(plan, PLAN_KEYS, "plan", report)

    version = plan.get("schemaVersion")
    if version != SUPPORTED_SCHEMA_VERSION:
        report.error("schemaVersion %r is not supported (expected %d)"
                     % (version, SUPPORTED_SCHEMA_VERSION))

    patch = plan.get("patch")
    if not isinstance(patch, str) or not patch.strip():
        report.error("patch must be a non-empty string")
    elif "-" in patch and not patch.split("-")[0].isdigit():
        report.error("patch %r should start with a patch number" % patch)

    if plan.get("server") not in SERVERS:
        report.error("server must be one of %s" % ", ".join(SERVERS))

    validate_attribution(plan, report)

    publish = plan.get("publish")
    if not isinstance(publish, dict):
        report.error("publish must be a mapping")
    else:
        unknown_keys(publish, PUBLISH_KEYS, "publish", report)
        if publish.get("mode") not in PUBLISH_MODES:
            report.error("publish.mode must be one of %s" % ", ".join(PUBLISH_MODES))
        if publish.get("mode") == "commit" and not publish.get("branch"):
            report.error("publish.mode 'commit' needs an explicit publish.branch")

    datasets = plan.get("datasets")
    if not isinstance(datasets, dict) or not datasets:
        report.error("datasets must be a non-empty mapping")
        return

    for name, dataset in datasets.items():
        where = "datasets.%s" % name
        if not isinstance(dataset, dict):
            report.error("%s must be a mapping" % where)
            continue
        unknown_keys(dataset, DATASET_KEYS, where, report)

        for path_name in dataset_files(dataset):
            if not any(ROOT.glob(path_name)):
                report.error("%s: no file matches %s" % (where, path_name))

        tasks = dataset.get("tasks")
        if tasks is None:
            # A flat dataset (patch_notes, guides) declares checks directly.
            for key in ("verify",):
                value = dataset.get(key)
                if value:
                    check_names(value, "%s.%s" % (where, key), report)
            continue
        if not isinstance(tasks, dict) or not tasks:
            report.error("%s.tasks must be a non-empty mapping" % where)
            continue

        for task_name, task in tasks.items():
            task_where = "%s.tasks.%s" % (where, task_name)
            if not isinstance(task, dict):
                report.error("%s must be a mapping" % task_where)
                continue
            unknown_keys(task, TASK_KEYS, task_where, report)

            enabled = task.get("enabled")
            if not isinstance(enabled, bool):
                report.error("%s.enabled must be true or false" % task_where)
                continue

            write = task.get("write")
            never = task.get("never_write") or []

            if enabled:
                if task_name in VERIFY_ONLY_TASKS:
                    report.error("%s is a verify-only task and cannot be enabled "
                                 "for a write run" % task_where)
                allowed = TASK_ALLOWED_WRITE.get(task_name)
                if allowed is None:
                    report.error("%s: task type %r is not implemented"
                                 % (task_where, task_name))
                elif write is None:
                    report.error("%s.enabled is true but no write list is given"
                                 % task_where)
                else:
                    if not isinstance(write, list) or not write:
                        report.error("%s.write must be a non-empty list" % task_where)
                    else:
                        extra = [f for f in write if f not in allowed]
                        if extra:
                            report.error("%s.write lists fields this task may not "
                                         "write: %s (allowed: %s)"
                                         % (task_where, ", ".join(extra),
                                            ", ".join(sorted(allowed))))
                        clash = [f for f in write if f in never]
                        if clash:
                            report.error("%s.write lists fields marked never_write: %s"
                                         % (task_where, ", ".join(clash)))
                        missing = allowed - set(write)
                        if missing:
                            report.warn("%s writes %d of %d fields the task may write; "
                                        "%s will not change"
                                        % (task_where, len(write), len(allowed),
                                           ", ".join(sorted(missing))))
                verify = task.get("verify")
                if not verify:
                    report.error("%s.enabled is true but names no verify checks"
                                 % task_where)
                else:
                    check_names(verify, "%s.verify" % task_where, report)
            else:
                if task.get("verify") and not task.get("verify_only"):
                    report.warn("%s is disabled, so it writes nothing; its checks "
                                "still run as read-only verification" % task_where)

        validate_rates_task(where, tasks, report)
        validate_tier_task(where, tasks, report)


def validate_attribution(plan, report):
    """The credit and the non-affiliation line are part of the contract.

    The hosted service requires a visible credit for the data it serves, and
    the game publisher's mark is not this project's to claim. Both lines are
    declared here so that a refresh cannot quietly drop them: the plan would
    have to be edited, and that edit is reviewed.
    """
    attribution = plan.get("attribution")
    if attribution is None:
        report.error("plan.attribution is missing: the credit the data "
                     "requires and the non-affiliation line must be declared")
        return
    if not isinstance(attribution, dict):
        report.error("plan.attribution must be a mapping")
        return
    unknown_keys(attribution, ATTRIBUTION_KEYS, "plan.attribution", report)
    credit = str(attribution.get("credit") or "")
    if not credit:
        report.error("plan.attribution.credit is empty: the data credit must "
                     "be a visible string")
    elif "Moonton" not in credit:
        report.error("plan.attribution.credit must name the publisher of the "
                     "game data, which the terms require: %r" % credit)
    non_affiliation = str(attribution.get("nonAffiliation") or "")
    if not non_affiliation:
        report.error("plan.attribution.nonAffiliation is empty: the project "
                     "must say that it is not affiliated with, endorsed by, or "
                     "sponsored by anyone")
    elif "not affiliated" not in non_affiliation.lower():
        report.error("plan.attribution.nonAffiliation must say that the "
                     "project is not affiliated: %r" % non_affiliation)
    source_url = str(attribution.get("sourceUrl") or "")
    if source_url and not source_url.startswith("https://"):
        report.error("plan.attribution.sourceUrl must be an https URL: %r"
                     % source_url)


def validate_tier_task(where, tasks, report):
    """The tier method's parameters are data, so they are checked like data."""
    tier = tasks.get("tier")
    if not isinstance(tier, dict) or not tier.get("enabled"):
        return
    tier_where = "%s.tasks.tier" % where
    if tier.get("method") != "bands-floor-veto":
        report.error("%s.method must be 'bands-floor-veto'" % tier_where)
    params = tier.get("params")
    if not isinstance(params, dict):
        report.error("%s.params must be a mapping" % tier_where)
        return
    unknown_keys(params, TIER_PARAM_KEYS, "%s.params" % tier_where, report)

    bands = params.get("bands")
    if not isinstance(bands, dict):
        report.error("%s.params.bands must be a mapping of tier to share" % tier_where)
    else:
        unknown_keys(bands, set(TIER_TIERS[:-1]), "%s.params.bands" % tier_where, report)
        shares = [bands.get(t) for t in TIER_TIERS[:-1]]
        if any(not isinstance(s, (int, float)) for s in shares):
            report.error("%s.params.bands must give a number for every tier "
                         "except %s" % (tier_where, TIER_TIERS[-1]))
        elif list(shares) != sorted(shares) or shares[0] <= 0 or shares[-1] >= 1:
            report.error("%s.params.bands must increase and stay inside (0, 1)"
                         % tier_where)

    floors = params.get("floors")
    if not isinstance(floors, dict):
        report.error("%s.params.floors must be a mapping of tier to score" % tier_where)
    else:
        unknown_keys(floors, set(TIER_TIERS[:-1]), "%s.params.floors" % tier_where, report)
        values = [floors.get(t) for t in TIER_TIERS[:-1]]
        if any(not isinstance(v, (int, float)) for v in values):
            report.error("%s.params.floors must give a number for every tier "
                         "except %s" % (tier_where, TIER_TIERS[-1]))
        elif list(values) != sorted(values, reverse=True):
            report.error("%s.params.floors must decrease from %s to %s"
                         % (tier_where, TIER_TIERS[0], TIER_TIERS[-2]))

    for key in ("shrinkPriorAppearance", "unstableAppearance"):
        value = params.get(key)
        if not isinstance(value, (int, float)) or not 0 < value < 1:
            report.error("%s.params.%s must be a rate between 0 and 1"
                         % (tier_where, key))
    prior = params.get("shrinkPriorAppearance")
    unstable = params.get("unstableAppearance")
    if isinstance(prior, (int, float)) and isinstance(unstable, (int, float)) \
            and prior > unstable:
        report.error("%s.params.shrinkPriorAppearance must not exceed "
                     "unstableAppearance" % tier_where)

    hysteresis = params.get("hysteresis")
    if not isinstance(hysteresis, (int, float)) or hysteresis < 0:
        report.error("%s.params.hysteresis must be a non-negative number of "
                     "score points" % tier_where)


def validate_rates_task(where, tasks, report):
    rates = tasks.get("rates")
    if not isinstance(rates, dict) or not rates.get("enabled"):
        return
    rates_where = "%s.tasks.rates" % where
    if rates.get("source") != "rone-arena":
        report.error("%s.source must be 'rone-arena'" % rates_where)
    params = rates.get("params")
    if not isinstance(params, dict):
        report.error("%s.params must be a mapping" % rates_where)
    else:
        for key in ("days", "rank"):
            if key not in params:
                report.error("%s.params is missing %r" % (rates_where, key))
        unknown_keys(params, {"days", "rank", "size", "sort_field"},
                     "%s.params" % rates_where, report)
    basis = rates.get("ban_rate_basis")
    if basis not in BAN_RATE_BASES:
        report.error("%s.ban_rate_basis must be one of %s (the ban rate is used "
                     "as the API reports it; scaling it by the appearance rate "
                     "would demote the heroes the published list ranks highest)"
                     % (rates_where, ", ".join(sorted(BAN_RATE_BASES))))
    write = rates.get("write") or []
    if sorted(write) != ["banRate", "pickRate", "winRate"]:
        report.error("%s.write must be exactly [winRate, pickRate, banRate] "
                     "(the rates task writes rates and nothing else)" % rates_where)

    if isinstance(params, dict):
        deviates = {k: v for k, v in params.items() if k in AGREED_SCOPE
                    and v != AGREED_SCOPE[k]}
        if deviates:
            detail = ", ".join("%s=%r (agreed: %r)"
                               % (k, v, AGREED_SCOPE[k]) for k, v in sorted(deviates.items()))
            reason = (rates.get("reason") or "").strip()
            if reason:
                report.warn("%s deviates from the agreed measurement scope: %s — "
                            "reason given: %s" % (rates_where, detail, reason))
            else:
                report.error("%s deviates from the agreed measurement scope: %s. "
                             "Add a reason to the task if that is intended."
                             % (rates_where, detail))


def check_names(value, where, report):
    if isinstance(value, str):
        value = [value]
    if not isinstance(value, list):
        report.error("%s must be a list of check names" % where)
        return
    for name in value:
        if name not in CHECKS:
            report.error("%s names an unknown check %r (known: %s)"
                         % (where, name, ", ".join(sorted(CHECKS))))


# ---------------------------------------------------------------------------
# The checks themselves
# ---------------------------------------------------------------------------

def load_json(path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as exc:
        print("Could not read %s: %s" % (path, exc))
        return None


def run_checks(plan, report):
    patch = str(plan.get("patch", ""))
    datasets = plan.get("datasets") or {}

    heroes = load_json(ASSETS / "heroes.json") if (ASSETS / "heroes.json").is_file() else None
    items = load_json(ASSETS / "items.json") if (ASSETS / "items.json").is_file() else None

    requested = collect_checks(datasets)

    if "rates.units" in requested and heroes:
        bad = []
        for hero in heroes.get("heroes", []):
            for key in ("winRate", "pickRate", "banRate"):
                value = hero.get(key)
                if not isinstance(value, (int, float)) or not 0.0 <= value <= 1.0:
                    bad.append("%s.%s=%r" % (hero.get("name"), key, value))
        if bad:
            report.error("rates.units: %d value(s) outside [0, 1]: %s"
                         % (len(bad), ", ".join(bad[:5])))
        else:
            report.ok("rates.units: every rate is a decimal in [0, 1]")

    if "rates.coverage" in requested and heroes:
        missing = [h.get("name") for h in heroes.get("heroes", [])
                   if any(h.get(k) is None for k in ("winRate", "pickRate", "banRate"))]
        if missing:
            report.error("rates.coverage: %d hero(es) missing a rate: %s"
                         % (len(missing), ", ".join(map(str, missing[:5]))))
        else:
            report.ok("rates.coverage: every hero carries all three rates")

    if "tier.invariant" in requested and heroes:
        bad = [h.get("name") for h in heroes.get("heroes", [])
               if bool(h.get("isMeta")) != (h.get("tier") == "S+")]
        if bad:
            report.error("tier.invariant: isMeta disagrees with tier S+ for %d hero(es): %s"
                         % (len(bad), ", ".join(map(str, bad[:5]))))
        else:
            report.ok("tier.invariant: isMeta is true exactly when tier is S+")

    if "tier.counts" in requested and heroes:
        declared = (heroes.get("tierSnapshot") or {}).get("counts") or {}
        actual = {}
        for hero in heroes.get("heroes", []):
            tier = hero.get("tier")
            actual[tier] = actual.get(tier, 0) + 1
        if declared != actual:
            report.error("tier.counts: tierSnapshot.counts %s does not match the "
                         "real distribution %s" % (declared, actual))
        else:
            report.ok("tier.counts: tierSnapshot.counts matches the distribution")

    if "tier.monotonic" in requested and heroes:
        # The tiers and the rates in this file must come from the same run for
        # the ordering to mean anything. Before the refresh pipeline exists the
        # file holds tiers from one snapshot and rates from another, so the
        # check reports that instead of failing on pre-existing data.
        meta = heroes.get("_meta") or {}
        method = meta.get("tierMethod") or {}
        if not meta.get("dataVersion") or not method.get("bands"):
            report.warn("tier.monotonic: skipped — heroes.json carries no "
                        "_meta.dataVersion and _meta.tierMethod, so its tiers "
                        "and its rates come from different snapshots and the "
                        "ordering between them means nothing")
        else:
            # The file records the parameters it was produced with, so the
            # check reads the same numbers the updater used.
            params = {
                "bands": method.get("bands"),
                "floors": method.get("floors"),
                "shrinkPriorAppearance": method.get("shrinkPriorAppearance"),
                "unstableAppearance": method.get("unstableAppearance"),
                "hysteresis": method.get("hysteresis"),
            }
            try:
                tier_method.validate_params(params)
            except tier_method.TierError as exc:
                report.error("tier.monotonic: the method recorded in "
                             "_meta.tierMethod is not usable (%s)" % exc)
            else:
                records = []
                for hero in heroes.get("heroes", []):
                    wr = hero.get("winRate")
                    pr = hero.get("pickRate")
                    br = hero.get("banRate")
                    if not all(isinstance(value, (int, float))
                               for value in (wr, pr, br)):
                        continue
                    records.append({"id": hero.get("id"), "winRate": wr,
                                    "pickRate": pr, "banRate": br})
                prepared = tier_method.prepare(records, params)
                score_of = {record["id"]: record["score"]
                            for record in prepared["records"]}
                # Two groups of heroes are deliberately out of the plain
                # order: the ones whose sample was too thin to rank, and the
                # ones whose tier the damping or the floors moved away from
                # the band. Both are recorded in the file.
                excluded = set(method.get("gated") or []) | set(method.get("adjusted") or [])
                rank = tier_method.TIER_RANK
                rows = []
                unexplained = []
                for hero in heroes.get("heroes", []):
                    hero_id = hero.get("id")
                    if hero_id not in score_of:
                        continue
                    tier = hero.get("tier")
                    if tier not in rank:
                        unexplained.append("%s has the unknown tier %r"
                                           % (hero.get("name"), tier))
                        continue
                    # A tier that is neither the one the method produces nor
                    # one the file records as adjusted was changed by hand.
                    expected = prepared["floored"].get(hero_id)
                    if (expected is not None and tier != expected
                            and hero_id not in excluded):
                        unexplained.append("%s is %s where the method gives %s"
                                           % (hero.get("name"), tier, expected))
                    if hero_id in excluded:
                        continue
                    rows.append((score_of[hero_id], rank[tier], hero.get("name")))
                if unexplained:
                    report.error("tier.monotonic: %d hero(s) whose tier does not "
                                 "follow the method: %s"
                                 % (len(unexplained), "; ".join(unexplained[:5])))
                rows.sort(key=lambda row: -row[0])
                inversions = [(rows[i - 1][2], rows[i][2])
                              for i in range(1, len(rows))
                              if rows[i][1] < rows[i - 1][1]]
                if inversions:
                    report.error("tier.monotonic: %d hero pair(s) where a higher "
                                 "score has a worse tier: %s"
                                 % (len(inversions),
                                    ", ".join("%s > %s" % pair
                                              for pair in inversions[:5])))
                if not unexplained and not inversions:
                    report.ok("tier.monotonic: among %d heroes with stable "
                              "samples, a higher score never has a worse tier"
                              % len(rows))

    if "provenance.version" in requested and heroes:
        version = str(heroes.get("version", ""))
        problems = []
        if not version:
            problems.append("version is empty")
        elif patch and version.split("-")[0] != patch.split("-")[0]:
            problems.append("version %r does not start with the plan patch %r"
                            % (version, patch))
        for key in ("updated", "source"):
            if not heroes.get(key):
                problems.append("%s is empty" % key)
        if problems:
            report.error("provenance.version: " + "; ".join(problems))
        else:
            report.ok("provenance.version: version / updated / source present and "
                      "consistent with the plan patch")

    if "items.price" in requested and items:
        bad = []
        for item in items.get("items", []):
            if item.get("priceType") == "granted":
                continue
            price = item.get("price")
            sell = item.get("sellPrice")
            if not isinstance(price, int) or price <= 0:
                bad.append("%s price=%r" % (item.get("name"), price))
            elif isinstance(sell, int) and sell > price:
                bad.append("%s sellPrice=%r > price=%r" % (item.get("name"), sell, price))
        if bad:
            report.error("items.price: %d item(s) with an implausible price: %s"
                         % (len(bad), "; ".join(bad[:5])))
        else:
            report.ok("items.price: every shop item has a positive price and "
                      "sellPrice <= price")

    if "portraits.present" in requested:
        missing = []
        for dataset_name, doc in (("heroes", heroes), ("items", items)):
            if not doc:
                continue
            for record in doc.get(dataset_name, []):
                for key in ("image", "portrait"):
                    path_value = (record.get(key) or "").strip()
                    if not path_value or path_value.startswith(
                            ("http://", "https://", "file://", "content://")):
                        continue
                    if not (ASSETS / path_value).exists():
                        missing.append("%s -> %s" % (record.get("name"), path_value))
        if missing:
            report.error("portraits.present: %d portrait path(s) do not resolve: %s"
                         % (len(missing), "; ".join(missing[:5])))
        else:
            report.ok("portraits.present: every declared local portrait resolves")

    if "patchnotes.ids" in requested:
        notes = load_json(ASSETS / "patch_notes.json")
        if notes and heroes:
            names = {str(h.get("name", "")).lower(): h.get("id")
                     for h in heroes.get("heroes", [])}
            bad = []
            for change in notes.get("heroChanges", []):
                expected = names.get(str(change.get("heroName", "")).lower())
                if expected is None or expected != change.get("heroId"):
                    bad.append("%s heroId=%s" % (change.get("heroName"), change.get("heroId")))
            if bad:
                report.error("patchnotes.ids: %d patch row(s) point at the wrong hero: %s"
                             % (len(bad), "; ".join(bad[:5])))
            else:
                report.ok("patchnotes.ids: every patch row resolves to its roster hero")

    if "guides.patch" in requested:
        stale = []
        for path in sorted(ASSETS.glob("*_guide.json")):
            doc = load_json(path)
            if not doc:
                continue
            guide_patch = str((doc.get("meta") or {}).get("patch", ""))
            if patch and guide_patch.split("-")[0] != patch.split("-")[0]:
                stale.append("%s is on %s" % (path.name, guide_patch or "?"))
        if stale:
            report.warn("guides.patch: %d guide(s) are not on the plan patch %s: %s"
                        % (len(stale), patch, "; ".join(stale)))
        else:
            report.ok("guides.patch: every guide is on the plan patch")


def collect_checks(datasets):
    names = set()
    for dataset in datasets.values():
        if not isinstance(dataset, dict):
            continue
        tasks = dataset.get("tasks")
        if isinstance(tasks, dict):
            for task in tasks.values():
                if isinstance(task, dict):
                    verify = task.get("verify")
                    if isinstance(verify, str):
                        names.add(verify)
                    elif isinstance(verify, list):
                        names.update(verify)
        verify = dataset.get("verify")
        if isinstance(verify, str):
            names.add(verify)
        elif isinstance(verify, list):
            names.update(verify)
    return names


# ---------------------------------------------------------------------------
# Reporting
# ---------------------------------------------------------------------------

def print_scope(plan):
    print("\nWrite scope")
    print("----------")
    datasets = plan.get("datasets") or {}
    for name, dataset in datasets.items():
        if not isinstance(dataset, dict):
            continue
        files = ", ".join(dataset_files(dataset)) or "(no file)"
        tasks = dataset.get("tasks")
        if not isinstance(tasks, dict):
            state = "enabled" if dataset.get("enabled") else "read-only"
            print("  %-12s %s (%s)" % (name, files, state))
            continue
        for task_name, task in tasks.items():
            if not isinstance(task, dict):
                continue
            verify = ", ".join(task.get("verify") or [])
            if not task.get("enabled"):
                if verify:
                    print("  %-12s %-22s    read-only check: %s" % (name, task_name, verify))
                continue
            write = ", ".join(task.get("write") or [])
            print("  %-12s %-22s -> %s" % (name, task_name, write or "(nothing)"))
            if verify:
                print("  %-12s %-22s    verified by: %s" % ("", "", verify))
            never = task.get("never_write") or []
            if never:
                print("  %-12s %-22s    must not touch: %s"
                      % ("", "", ", ".join(never)))


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true",
                        help="validate the plan and run the checks it names")
    parser.add_argument("--plan", default=str(PLAN_PATH),
                        help="path to the plan (default: scripts/refresh.yml)")
    args = parser.parse_args()

    plan = load_plan(Path(args.plan))
    report = Report()

    validate_structure(plan, report)

    print("Plan: %s" % Path(args.plan).relative_to(ROOT))
    print("Patch %s (%s server), publish via %s"
          % (plan.get("patch"), plan.get("server"),
             (plan.get("publish") or {}).get("mode")))

    if args.check:
        print("\nChecks")
        print("------")
        run_checks(plan, report)

    print_scope(plan)

    print("\n%d error(s), %d warning(s), %d check(s) passed"
          % (len(report.errors), len(report.warnings), len(report.passed)))
    return 1 if report.errors else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        print("\ninterrupted")
        sys.exit(2)
