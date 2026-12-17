"""Rate parsing and roster loading for the ranking producer: captured pages to
HeroRates, and the bundled roster's expected id sequence."""

from __future__ import annotations

import json
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from .rone_assets import fraction as _fraction
from .rone_assets import positive_int as _positive_int
from .rone_client import RoneError

# The step's historical name for the shared client error; same class, one except.
RankingBuildError = RoneError


@dataclass(frozen=True, slots=True)
class HeroRates:
    hero_id: int
    win_rate: float
    pick_rate: float
    ban_rate: float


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

