"""Pure projections for the reference tables: spells, talents, roles and game version."""

from __future__ import annotations

import re
from collections.abc import Mapping
from typing import Any

from .academy_config import _data_of, _records, _text
from .rone_assets import positive_int
from .rone_client import RoneError

# --------------------------------------------------------------------------- #
# Pure projections
# --------------------------------------------------------------------------- #

def project_spells(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/spells`.

    The display name lives at `data.__data.skillname`; the sibling
    `data.skillname` is a broken reference token (`"@__data.skillname1"`), so the
    nested value is authoritative and the token is never written.
    """
    endpoint = "/api/academy/spells"
    spells: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        inner = data.get("__data")
        if not isinstance(inner, dict):
            raise RoneError(f"{endpoint}: records[{index}].data.__data must be an object")
        spell_id = positive_int(inner.get("skillid"), f"{endpoint}: records[{index}].skillid")
        spells.append({
            "id": spell_id,
            "name": _text(inner.get("skillname")),
            "shortDescription": _text(data.get("skillshortdesc")),
            "description": _text(inner.get("skilldesc")),
        })
    if not spells:
        raise RoneError(f"{endpoint}: no spells returned")
    return sorted(spells, key=lambda spell: spell["id"])


def project_talents(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/emblems`, which publishes emblem talents (not trees)."""
    endpoint = "/api/academy/emblems"
    talents: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        skill = data.get("emblemskill")
        if not isinstance(skill, dict):
            raise RoneError(f"{endpoint}: records[{index}].data.emblemskill must be an object")
        talents.append({
            "id": positive_int(skill.get("skillid"), f"{endpoint}: records[{index}].skillid"),
            "name": _text(skill.get("skillname")),
            "description": _text(skill.get("skilldesc")),
            "tier": data.get("gifttiers") if type(data.get("gifttiers")) is int else 0,
            "giftId": data.get("giftid") if type(data.get("giftid")) is int else 0,
        })
    if not talents:
        raise RoneError(f"{endpoint}: no emblem talents returned")
    return sorted(talents, key=lambda talent: talent["id"])


def project_roles(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/roles`: one role per emblem, with its attribute text."""
    endpoint = "/api/academy/roles"
    roles: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        detail = data.get("emblem_detail")
        detail_data = detail.get("data") if isinstance(detail, dict) else None
        attributes: list[str] = []
        if isinstance(detail_data, dict):
            emblem_attr = detail_data.get("emblemattr")
            attr_text = emblem_attr.get("emblemattr") if isinstance(emblem_attr, dict) else None
            if isinstance(attr_text, str):
                attributes = [line.strip() for line in attr_text.splitlines() if line.strip()]
        name = _text(data.get("emblem_title"))
        if not name:
            raise RoneError(f"{endpoint}: records[{index}] has no emblem_title")
        roles.append({
            "id": positive_int(data.get("emblem_id"), f"{endpoint}: records[{index}].emblem_id"),
            "name": name,
            "attributes": attributes,
        })
    if not roles:
        raise RoneError(f"{endpoint}: no roles returned")
    return sorted(roles, key=lambda role: role["id"])


def project_game_version(payload: Mapping[str, Any]) -> str:
    """Return the newest `game_version` from `/academy/meta/version`."""
    endpoint = "/api/academy/meta/version"
    versions: list[tuple[int, str]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        version = _text(data.get("game_version"))
        if not version:
            continue
        created = record.get("createdAt")
        versions.append((created if type(created) is int else 0, version))
    if not versions:
        raise RoneError(f"{endpoint}: no game_version entries returned")
    versions.sort()
    return versions[-1][1]


_TIP_SPLIT = re.compile(r"(?=\+\d)")


def split_stat_tips(value: Any) -> list[str]:
    """Split upstream's concatenated stat text into one entry per stat.

    `equiptips` arrives as `"+40 Movement Speed+10 Mana Regen"` with no separator,
    so every `+` that introduces a number starts a new stat — whether or not a
    space precedes it. Text without any `+<digit>` is kept whole rather than
    dropped.
    """
    text = _text(value)
    if not text:
        return []
    parts = [part.strip() for part in _TIP_SPLIT.split(text) if part.strip()]
    return parts or [text]


def normalize_academy_name(value: str) -> str:
    """Case-, punctuation- and article-insensitive name key.

    Python port of the Kotlin `normalizeAcademyName` join: fold case, drop a
    possessive `'s` suffix and a standalone "the", and glue the remaining
    words together ("Haas's Claws" == "Haas' Claws" == "haasclaws"). The two
    sides of the join must keep matching rules or items silently stop resolving.
    """
    text = value.strip().lower()
    text = re.sub(r"'s(?![\w])", "", text)
    parts = re.split(r"[^\w]+", text)
    return "".join(part for part in parts if part and part != "the")


