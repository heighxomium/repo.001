#!/usr/bin/env python3
"""Fetch and deterministically build the app's all-ranks, 7-day hero rankings.

The Rone API returns fractional rates but no composite score or tier. This
producer validates the complete source slice against the bundled hero roster,
applies the documented achedon12/mlbb calculation, and atomically merges the
result into assets/heroes/ranking.json under its `rankings` key, preserving
the tier snapshot siblings (version/updated/tierSnapshot/heroes). It never
modifies the catalogue (assets/catalog/heroes.json).

Network fetching is explicit (--fetch); a captured response can be supplied
with --input-json for repeatable offline builds. The live API cannot be used as
a substitute for an authorized snapshot, and provider terms must be satisfied
before distributing generated data.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import logging
import math
import os
import tempfile
import time
from dataclasses import dataclass, replace
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from pathlib import Path
from typing import Any, Callable, Mapping, Sequence
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlparse, urlunparse
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_ROSTER = ROOT / "app/src/main/assets/catalog/heroes.json"
DEFAULT_OUTPUT = ROOT / "app/src/main/assets/heroes/ranking.json"
API_PATH = "/api/heroes/rank"
API_BASES = (
    "https://arena.fastapicloud.dev",
    "https://arena.rone.dev",
)
USER_AGENT = "MLBBPlus-DataBuilder/1.0 (hero-ranking snapshot; contact via repository)"
MAX_RESPONSE_BYTES = 4 * 1024 * 1024
HTTP_TIMEOUT_SECONDS = 15
MAX_ATTEMPTS = 3
MAX_RETRY_AFTER_SECONDS = 20
CALCULATOR_VERSION = "1"
FORMULA_ID = "achedon12-mlbb-tier-list-v1"

LOGGER = logging.getLogger("build_hero_rankings")
Transport = Callable[[str, float], bytes]


class RankingBuildError(ValueError):
    """Invalid or incomplete source data; the existing output remains untouched."""


@dataclass(frozen=True, slots=True)
class HeroRates:
    hero_id: int
    win_rate: float
    pick_rate: float
    ban_rate: float


@dataclass(frozen=True, slots=True)
class RankedHero:
    hero_id: int
    win_rate: float
    pick_rate: float
    ban_rate: float
    raw_score: float
    score: float
    adjusted_score: float
    low_sample: bool
    tier: str
    composite_rank: int = 0
    win_rate_rank: int = 0


TIER_ORDER = ("S+", "S", "A", "B", "C")
TIER_THRESHOLDS = (("S+", 56.0), ("S", 53.0), ("A", 50.5), ("B", 48.0))


def _positive_int(value: Any, field: str) -> int:
    if type(value) is not int or value <= 0:
        raise RankingBuildError(f"{field} must be a positive integer")
    return value


def _fraction(value: Any, field: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise RankingBuildError(f"{field} must be a numeric 0–1 fraction")
    result = float(value)
    if not math.isfinite(result) or not 0.0 <= result <= 1.0:
        raise RankingBuildError(f"{field} must be finite and between 0 and 1")
    return result


def parse_rone_pages(pages: Sequence[Mapping[str, Any]]) -> tuple[HeroRates, ...]:
    """Parse a complete set of Rone pages and reject malformed/duplicate data."""
    if not pages:
        raise RankingBuildError("source returned no pages")
    parsed: list[HeroRates] = []
    expected_total: int | None = None
    expected_kind: str | None = None
    for page_number, payload in enumerate(pages, start=1):
        if not isinstance(payload, Mapping):
            raise RankingBuildError(f"page {page_number}: response must be an object")
        if type(payload.get("code")) is not int or payload.get("code") != 0:
            raise RankingBuildError(f"page {page_number}: API code is not integer zero")
        data = payload.get("data")
        if isinstance(data, dict):
            # Full Rone response returned by --fetch.
            total = data.get("total")
            records = data.get("records")
            response_kind = "full"
        else:
            # Compact jq projection recommended for manual/Termux capture.
            total = payload.get("total")
            records = payload.get("records")
            response_kind = "compact"
        if expected_kind is None:
            expected_kind = response_kind
        elif response_kind != expected_kind:
            raise RankingBuildError("source response shape changed between pages")
        if type(total) is not int or total < 0:
            field = "data.total" if response_kind == "full" else "total"
            raise RankingBuildError(f"page {page_number}: {field} must be a non-negative integer")
        if expected_total is None:
            expected_total = total
        elif total != expected_total:
            raise RankingBuildError("source total changed between pages")
        if not isinstance(records, list):
            field = "data.records" if response_kind == "full" else "records"
            raise RankingBuildError(f"page {page_number}: {field} must be an array")
        for record_number, record in enumerate(records, start=1):
            context = f"page {page_number} record {record_number}"
            if not isinstance(record, dict):
                raise RankingBuildError(f"{context}: record must be an object")
            if response_kind == "full":
                row = record.get("data")
                if not isinstance(row, dict):
                    raise RankingBuildError(f"{context}: expected record.data object")
                fields = ("main_heroid", "main_hero_win_rate", "main_hero_appearance_rate", "main_hero_ban_rate")
            else:
                row = record
                fields = ("heroId", "winRate", "pickRate", "banRate")
            if not isinstance(row, dict):
                raise RankingBuildError(f"{context}: expected a hero record object")
            hero_id_field, win_field, pick_field, ban_field = fields
            parsed.append(HeroRates(
                hero_id=_positive_int(row.get(hero_id_field), f"{context}.{hero_id_field}"),
                win_rate=_fraction(row.get(win_field), f"{context}.{win_field}"),
                pick_rate=_fraction(row.get(pick_field), f"{context}.{pick_field}"),
                ban_rate=_fraction(row.get(ban_field), f"{context}.{ban_field}"),
            ))
    if expected_total is None:
        raise RankingBuildError("source pages did not provide a total")
    if len(parsed) != expected_total:
        raise RankingBuildError(f"pagination incomplete: received {len(parsed)} rows, expected {expected_total}")
    ids = [row.hero_id for row in parsed]
    if len(ids) != len(set(ids)):
        raise RankingBuildError("source contains duplicate hero IDs")
    return tuple(parsed)


def load_roster(path: Path) -> tuple[int, ...]:
    """Read stable positive hero IDs from the app's existing heroes asset."""
    try:
        document = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RankingBuildError(f"cannot read hero roster {path}: {exc}") from exc
    if not isinstance(document, dict) or not isinstance(document.get("heroes"), list):
        raise RankingBuildError("hero roster must be an object with a heroes array")
    ids: list[int] = []
    for index, hero in enumerate(document["heroes"], start=1):
        if not isinstance(hero, dict):
            raise RankingBuildError(f"roster hero {index} must be an object")
        ids.append(_positive_int(hero.get("id"), f"roster hero {index}.id"))
    if not ids or len(ids) != len(set(ids)):
        raise RankingBuildError("hero roster must be non-empty and have unique IDs")
    return tuple(sorted(ids))


def _js_round_2(value: float) -> float:
    """Match the reference's Math.round(value * 100) / 100 for non-negative rates."""
    return math.floor(value * 100.0 + 0.5) / 100.0


def calculate_rankings(rates: Sequence[HeroRates], expected_ids: Sequence[int]) -> tuple[RankedHero, ...]:
    """Calculate tiers and ranks using achedon12/mlbb's measured-rate method."""
    if not expected_ids:
        raise RankingBuildError("expected hero roster is empty")
    normalized_expected = tuple(_positive_int(hero_id, "expected hero ID") for hero_id in expected_ids)
    if len(normalized_expected) != len(set(normalized_expected)):
        raise RankingBuildError("expected hero roster contains duplicate IDs")
    normalized_rates: list[HeroRates] = []
    for index, row in enumerate(rates, start=1):
        if not isinstance(row, HeroRates):
            raise RankingBuildError(f"rate row {index} must be a HeroRates record")
        normalized_rates.append(HeroRates(
            hero_id=_positive_int(row.hero_id, f"rate row {index}.hero_id"),
            win_rate=_fraction(row.win_rate, f"rate row {index}.win_rate"),
            pick_rate=_fraction(row.pick_rate, f"rate row {index}.pick_rate"),
            ban_rate=_fraction(row.ban_rate, f"rate row {index}.ban_rate"),
        ))
    rates = tuple(normalized_rates)
    expected = set(normalized_expected)
    actual = {row.hero_id for row in rates}
    if len(actual) != len(rates):
        raise RankingBuildError("duplicate hero IDs in rates")
    missing = sorted(expected - actual)
    unknown = sorted(actual - expected)
    if missing or unknown:
        raise RankingBuildError(f"hero roster mismatch; missing={missing}, unknown={unknown}")

    calculated: list[RankedHero] = []
    for row in rates:
        # The reference formula consumes percentage points: 0.506 -> 50.6.
        win_rate = row.win_rate * 100.0
        pick_rate = row.pick_rate * 100.0
        ban_rate = row.ban_rate * 100.0
        raw_score = win_rate + ban_rate * 0.25
        tier = next((name for name, threshold in TIER_THRESHOLDS if raw_score >= threshold), "C")
        adjusted_win_rate = 50.0 + (win_rate - 50.0) * pick_rate / (pick_rate + 0.3)
        adjusted_score = adjusted_win_rate + ban_rate * 0.25
        low_sample = pick_rate < 0.3 or abs(win_rate - adjusted_win_rate) >= 2.0
        calculated.append(RankedHero(
            hero_id=row.hero_id,
            win_rate=row.win_rate,
            pick_rate=row.pick_rate,
            ban_rate=row.ban_rate,
            raw_score=raw_score,
            score=_js_round_2(raw_score),
            adjusted_score=_js_round_2(adjusted_score),
            low_sample=low_sample,
            tier=tier,
        ))

    sorted_rows = sorted(
        calculated,
        key=lambda row: (
            TIER_ORDER.index(row.tier),
            row.low_sample,
            -row.adjusted_score,
            -row.score,
            row.hero_id,
        ),
    )
    win_rate_order = sorted(calculated, key=lambda row: (-row.win_rate, row.hero_id))
    win_rate_ranks = {row.hero_id: rank for rank, row in enumerate(win_rate_order, start=1)}
    return tuple(
        replace(row, composite_rank=rank, win_rate_rank=win_rate_ranks[row.hero_id])
        for rank, row in enumerate(sorted_rows, start=1)
    )


def _decode_page(body: bytes, page: int) -> Mapping[str, Any]:
    try:
        payload = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RankingBuildError(f"page {page}: invalid UTF-8 JSON: {exc}") from exc
    if not isinstance(payload, dict):
        raise RankingBuildError(f"page {page}: JSON root must be an object")
    return payload


def _validated_base(value: str) -> str:
    try:
        parsed = urlparse(value)
        hostname = parsed.hostname
        port = parsed.port
    except ValueError as exc:
        raise RankingBuildError("API base URL is malformed") from exc
    allowed_hosts = {urlparse(base).hostname for base in API_BASES}
    if parsed.scheme != "https" or hostname not in allowed_hosts or parsed.username or parsed.password:
        raise RankingBuildError("API base must be one of the documented HTTPS Rone hosts")
    if port not in (None, 443):
        raise RankingBuildError("API base must use the standard HTTPS port")
    return f"https://{parsed.netloc}"


class AllowlistedRedirectHandler(HTTPRedirectHandler):
    """Reject redirects to hosts outside the explicitly documented Rone domains."""

    def redirect_request(self, request: Request, file: Any, code: int, message: str, headers: Any, new_url: str) -> Request | None:
        parsed = urlparse(new_url)
        _validated_base(f"{parsed.scheme}://{parsed.netloc}")
        return super().redirect_request(request, file, code, message, headers, new_url)


def _http_get(url: str, timeout: float) -> bytes:
    request = Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    opener = build_opener(AllowlistedRedirectHandler())
    with opener.open(request, timeout=timeout) as response:
        body = response.read(MAX_RESPONSE_BYTES + 1)
    if len(body) > MAX_RESPONSE_BYTES:
        raise RankingBuildError("API response exceeded the 4 MiB safety limit")
    return body


def fetch_rone_pages(
    base_url: str = API_BASES[0],
    *,
    transport: Transport = _http_get,
    sleeper: Callable[[float], None] = time.sleep,
) -> tuple[Mapping[str, Any], ...]:
    """Fetch pages sequentially, with bounded retries and host-checked failover."""
    base = _validated_base(base_url)
    page_size = 1000
    page = 1
    total: int | None = None
    pages: list[Mapping[str, Any]] = []
    received = 0
    while total is None or received < total:
        query = urlencode({"days": 7, "rank": "all", "sort_field": "win_rate", "sort_order": "desc", "size": page_size, "index": page, "lang": "en"})
        parsed = urlparse(base)
        url = urlunparse((parsed.scheme, parsed.netloc, API_PATH, "", query, ""))
        body: bytes | None = None
        for attempt in range(MAX_ATTEMPTS):
            try:
                body = transport(url, HTTP_TIMEOUT_SECONDS)
                break
            except HTTPError as exc:
                retry_after = exc.headers.get("Retry-After", "1") if exc.headers else "1"
                if exc.code not in (429, 503) or attempt + 1 >= MAX_ATTEMPTS:
                    exc.close()
                    raise RankingBuildError(f"Rone API returned HTTP {exc.code}") from exc
                try:
                    delay = max(0.0, float(retry_after))
                except ValueError:
                    try:
                        retry_time = parsedate_to_datetime(retry_after)
                        delay = max(0.0, retry_time.timestamp() - time.time())
                    except (TypeError, ValueError, OverflowError):
                        delay = 1.0
                delay = min(MAX_RETRY_AFTER_SECONDS, delay)
                if exc.code == 503:
                    try:
                        error_body = exc.read(MAX_RESPONSE_BYTES)
                        error_payload = json.loads(error_body.decode("utf-8"))
                        endpoint = error_payload.get("alternative_endpoint") if isinstance(error_payload, dict) else None
                        if isinstance(endpoint, str):
                            base = _validated_base(endpoint)
                            parsed = urlparse(base)
                            url = urlunparse((parsed.scheme, parsed.netloc, API_PATH, "", query, ""))
                    except (UnicodeDecodeError, json.JSONDecodeError, RankingBuildError):
                        pass
                exc.close()
                LOGGER.warning("Rone API HTTP %d; retrying in %.1fs (attempt %d/%d)", exc.code, delay, attempt + 1, MAX_ATTEMPTS)
                sleeper(delay)
            except (URLError, TimeoutError) as exc:
                if attempt + 1 >= MAX_ATTEMPTS:
                    raise RankingBuildError(f"Rone API request failed: {exc}") from exc
                delay = min(float(2 ** attempt), MAX_RETRY_AFTER_SECONDS)
                LOGGER.warning("Rone API request failed; retrying in %.1fs (attempt %d/%d)", delay, attempt + 1, MAX_ATTEMPTS)
                sleeper(delay)
        if body is None:
            raise RankingBuildError("Rone API returned no response body")
        payload = _decode_page(body, page)
        data = payload.get("data")
        if not isinstance(data, dict) or type(data.get("total")) is not int:
            raise RankingBuildError(f"page {page}: missing valid data.total")
        if total is None:
            total = data["total"]
        elif total != data["total"]:
            raise RankingBuildError("source total changed while paginating")
        records = data.get("records")
        if not isinstance(records, list):
            raise RankingBuildError(f"page {page}: data.records must be an array")
        pages.append(payload)
        received += len(records)
        if received < total and not records:
            raise RankingBuildError("pagination stopped before data.total was satisfied")
        page += 1
        if page > 1000:
            raise RankingBuildError("refusing to fetch more than 1000 pages")
    if received != total:
        raise RankingBuildError(f"pagination returned {received} rows, expected {total}")
    return tuple(pages)


def _rate_rows_document(rates: Sequence[HeroRates]) -> list[dict[str, Any]]:
    return [
        {"heroId": row.hero_id, "winRate": row.win_rate, "pickRate": row.pick_rate, "banRate": row.ban_rate}
        for row in sorted(rates, key=lambda row: row.hero_id)
    ]


def make_asset(
    rankings: Sequence[RankedHero],
    rates: Sequence[HeroRates],
    *,
    generated_at: datetime,
    source_base: str,
) -> dict[str, Any]:
    if generated_at.tzinfo is None or generated_at.utcoffset() is None:
        raise RankingBuildError("generated_at must include a timezone")
    fetched = generated_at.astimezone(timezone.utc).replace(microsecond=0)
    generated_text = fetched.isoformat().replace("+00:00", "Z")
    fingerprint = hashlib.sha256(
        json.dumps(_rate_rows_document(rates), sort_keys=True, separators=(",", ":")).encode("utf-8")
    ).hexdigest()[:16]
    return {
        "schemaVersion": 1,
        "version": f"rone-all-7d-{fetched:%Y%m%d}-{fingerprint}",
        "generatedAt": generated_text,
        "provider": "Rone Arena API",
        "sourceEndpoint": f"{source_base.rstrip('/')}{API_PATH}",
        "attribution": "Statistics provided by Rone Arena API (arena.rone.dev).",
        "scope": {"rank": "all", "days": 7, "locale": "en"},
        "rateUnits": "fraction",
        "calculatorVersion": CALCULATOR_VERSION,
        "formulaId": FORMULA_ID,
        "tiers": {name: threshold for name, threshold in TIER_THRESHOLDS},
        "reliability": {"pickRateThresholdPercent": 0.3, "fragileWinRateAdjustmentPoints": 2.0},
        "heroes": [
            {
                "heroId": row.hero_id,
                "winRate": row.win_rate,
                "pickRate": row.pick_rate,
                "banRate": row.ban_rate,
                "score": row.score,
                "adjustedScore": row.adjusted_score,
                "lowSample": row.low_sample,
                "tier": row.tier,
                "compositeRank": row.composite_rank,
                "winRateRank": row.win_rate_rank,
            }
            for row in rankings
        ],
    }


def validate_asset(asset: Mapping[str, Any], expected_ids: Sequence[int]) -> None:
    """Validate output schema, roster completeness, and calculated fields."""
    if type(asset.get("schemaVersion")) is not int or asset["schemaVersion"] != 1:
        raise RankingBuildError("unsupported ranking asset schemaVersion")
    if asset.get("formulaId") != FORMULA_ID or asset.get("calculatorVersion") != CALCULATOR_VERSION:
        raise RankingBuildError("asset calculator metadata does not match this producer")
    if asset.get("scope") != {"rank": "all", "days": 7, "locale": "en"}:
        raise RankingBuildError("asset scope is not all-ranks / 7-day / English")
    if asset.get("rateUnits") != "fraction":
        raise RankingBuildError("asset rateUnits must be fraction")
    if asset.get("tiers") != {name: threshold for name, threshold in TIER_THRESHOLDS}:
        raise RankingBuildError("asset tier thresholds do not match this calculator")
    if asset.get("reliability") != {"pickRateThresholdPercent": 0.3, "fragileWinRateAdjustmentPoints": 2.0}:
        raise RankingBuildError("asset reliability metadata does not match this calculator")
    if not isinstance(asset.get("version"), str) or not asset["version"].startswith("rone-all-7d-"):
        raise RankingBuildError("asset version is missing or malformed")
    if not isinstance(asset.get("attribution"), str) or not asset["attribution"].strip():
        raise RankingBuildError("asset attribution is required")
    endpoint = asset.get("sourceEndpoint")
    allowed_endpoints = {f"{base}{API_PATH}" for base in API_BASES}
    if not isinstance(endpoint, str) or endpoint not in allowed_endpoints:
        raise RankingBuildError("asset sourceEndpoint is not a documented Rone endpoint")
    generated_at = asset.get("generatedAt")
    if not isinstance(generated_at, str):
        raise RankingBuildError("asset generatedAt must be an ISO-8601 UTC timestamp")
    try:
        parsed_date = datetime.fromisoformat(generated_at.replace("Z", "+00:00"))
    except ValueError as exc:
        raise RankingBuildError("asset generatedAt must be an ISO-8601 UTC timestamp") from exc
    if parsed_date.utcoffset() != timezone.utc.utcoffset(parsed_date):
        raise RankingBuildError("asset generatedAt must be UTC")

    heroes = asset.get("heroes")
    if not isinstance(heroes, list) or not heroes:
        raise RankingBuildError("asset heroes must be a non-empty array")
    ids: list[int] = []
    source_rates: list[HeroRates] = []
    for index, hero in enumerate(heroes, start=1):
        if not isinstance(hero, dict):
            raise RankingBuildError(f"asset heroes[{index}] must be an object")
        hero_id = _positive_int(hero.get("heroId"), f"asset heroes[{index}].heroId")
        ids.append(hero_id)
        source_rates.append(HeroRates(
            hero_id=hero_id,
            win_rate=_fraction(hero.get("winRate"), f"asset heroes[{index}].winRate"),
            pick_rate=_fraction(hero.get("pickRate"), f"asset heroes[{index}].pickRate"),
            ban_rate=_fraction(hero.get("banRate"), f"asset heroes[{index}].banRate"),
        ))
    if set(ids) != set(expected_ids) or len(ids) != len(set(ids)):
        raise RankingBuildError("asset hero IDs do not exactly match the expected roster")
    recomputed = calculate_rankings(source_rates, expected_ids)
    for actual, expected in zip(heroes, recomputed, strict=True):
        expected_fields = {
            "heroId": expected.hero_id,
            "score": expected.score,
            "adjustedScore": expected.adjusted_score,
            "lowSample": expected.low_sample,
            "tier": expected.tier,
            "compositeRank": expected.composite_rank,
            "winRateRank": expected.win_rate_rank,
        }
        if any(actual.get(field) != value for field, value in expected_fields.items()):
            raise RankingBuildError(f"asset calculated fields do not match formula for hero {expected.hero_id}")


def _atomic_write_json(path: Path, payload: Mapping[str, Any]) -> None:
    """Serialize deterministically and atomically; a failed build preserves old data."""
    path.parent.mkdir(parents=True, exist_ok=True)
    encoded = (json.dumps(payload, ensure_ascii=False, sort_keys=True, indent=2, allow_nan=False) + "\n").encode("utf-8")
    temporary_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(mode="wb", dir=path.parent, prefix=f".{path.name}.", suffix=".tmp", delete=False) as handle:
            temporary_path = Path(handle.name)
            handle.write(encoded)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary_path, path)
    except OSError as exc:
        raise RankingBuildError(f"could not atomically write {path}: {exc}") from exc
    finally:
        if temporary_path is not None and temporary_path.exists():
            temporary_path.unlink()


def write_asset_atomic(asset: Mapping[str, Any], path: Path, expected_ids: Sequence[int]) -> None:
    """Validate a rankings document and replace the target file atomically."""
    validate_asset(asset, expected_ids)
    _atomic_write_json(path, asset)


# Sibling keys that must already exist in heroes/ranking.json before a merge:
# the tier snapshot (version/updated/tierSnapshot/heroes) is produced by the
# data pipeline, not by this script, and must survive every regeneration.
RANKING_SIBLING_KEYS = ("version", "updated", "tierSnapshot", "heroes")


def merge_ranking_document(existing: Mapping[str, Any], rankings: Mapping[str, Any]) -> dict[str, Any]:
    """Place a fresh Rone doc under `rankings`, preserving the tier snapshot.

    Top-level `updated` drives the app's per-file staleness check for this
    file, so it is bumped to the generation date; otherwise an older in-app
    override would keep shadowing the regenerated snapshot.
    """
    if not isinstance(existing, Mapping):
        raise RankingBuildError("existing heroes/ranking.json must be a JSON object")
    missing = [key for key in RANKING_SIBLING_KEYS if key not in existing]
    if missing:
        raise RankingBuildError(
            f"existing heroes/ranking.json is missing {', '.join(missing)}; refusing to overwrite the tier snapshot"
        )
    if not isinstance(existing.get("heroes"), list) or not existing["heroes"]:
        raise RankingBuildError("existing heroes/ranking.json tier snapshot heroes must be a non-empty array")
    merged = dict(existing)
    merged["rankings"] = dict(rankings)
    generated_at = rankings.get("generatedAt")
    if isinstance(generated_at, str) and len(generated_at) >= 10:
        merged["updated"] = generated_at[:10]
    return merged


def write_merged_ranking_atomic(path: Path, rankings: Mapping[str, Any], expected_ids: Sequence[int]) -> None:
    """Validate the rankings doc, merge it into the existing file, write atomically."""
    validate_asset(rankings, expected_ids)
    try:
        existing = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RankingBuildError(f"cannot read existing tier snapshot {path}: {exc}") from exc
    _atomic_write_json(path, merge_ranking_document(existing, rankings))


def _load_input(path: Path) -> tuple[Mapping[str, Any], ...]:
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RankingBuildError(f"cannot read source JSON {path}: {exc}") from exc
    pages = payload if isinstance(payload, list) else [payload]
    if any(not isinstance(page, dict) for page in pages):
        raise RankingBuildError("source JSON must be one response object or an array of response objects")
    return tuple(pages)


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    source_group = parser.add_mutually_exclusive_group(required=True)
    source_group.add_argument("--input-json", type=Path, help="raw API response, compact Termux jq projection, or an array of paginated responses")
    source_group.add_argument("--fetch", action="store_true", help="fetch the selected all-ranks / 7-day Rone API slice")
    parser.add_argument("--api-base", choices=API_BASES, default=API_BASES[0], help="documented Rone HTTPS host")
    parser.add_argument("--roster", type=Path, default=DEFAULT_ROSTER, help="heroes.json roster (default: bundled app roster)")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="output JSON path (default: app assets/heroes/ranking.json)")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    try:
        pages = fetch_rone_pages(args.api_base) if args.fetch else _load_input(args.input_json)
        rates = parse_rone_pages(pages)
        roster_ids = load_roster(args.roster)
        rankings = calculate_rankings(rates, roster_ids)
        asset = make_asset(rankings, rates, generated_at=datetime.now(timezone.utc), source_base=args.api_base)
        write_merged_ranking_atomic(args.output, asset, roster_ids)
    except RankingBuildError as exc:
        LOGGER.error("ranking build aborted: %s", exc)
        return 1
    LOGGER.info("wrote %d ranked heroes to %s.rankings (version %s)", len(rankings), args.output, asset["version"])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
