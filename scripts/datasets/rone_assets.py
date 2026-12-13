#!/usr/bin/env python3
"""Shared asset helpers for the Rone producers.

The producers in this repository all write into JSON sidecars that the Android
app reads through ``DatasetStore``. Those files have a contract: an envelope
with ``version`` / ``updated`` / container array, records joined to the
catalogue by numeric id, deterministic serialization, and atomic replacement
so a failed build never leaves a half-written asset behind.

This module is the single implementation of that contract. Field validators
raise the same error type as the client, and every writer refuses to touch a
document it does not understand.
"""
from __future__ import annotations

import json
import math
import os
import tempfile
from collections.abc import Iterable, Mapping
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:  # package import (scripts.datasets.rone_assets) used by the unit tests
    from .rone_client import RoneError
except ImportError:  # direct script execution: python3 scripts/<producer>.py
    from rone_client import RoneError


# The credit Rone's hosted-API terms require wherever its data is shown: in the app, in
# the overlay, or in a published dataset (docs/main/links.md §4, terms re-read
# 2026-12-05). The prescribed wording is "Data from [Rone Arena API](https://arena.rone.dev).
# Game data © Moonton."; the app renders plain text, so the domain is named inline instead
# of hyperlinked, which the terms accept. Every producer takes the sentence from here
# rather than restating it, and validate_assets.py fails the build when a generated
# attribution field — or the app's `settings_data_sources_credit` string, the one place the
# credit is rendered — drifts from it.
RONE_ATTRIBUTION = "Data from Rone Arena API (arena.rone.dev). Game data © Moonton."

# Credits that shipped before the terms were re-read. sync_attribution.py rewrites them in
# already-generated assets (the sentence is baked into six fields across five files); the
# validator treats any of them as stale wherever it finds one.
LEGACY_RONE_ATTRIBUTIONS = (
    "Statistics provided by Rone Arena API (arena.rone.dev).",
)


def positive_int(value: Any, field: str) -> int:
    """Return a positive int; bools are rejected because they are ints in Python."""
    if type(value) is not int or value <= 0:
        raise RoneError(f"{field} must be a positive integer")
    return value


def fraction(value: Any, field: str) -> float:
    """Return a finite 0-1 fraction; Rone reports rates as fractions, never 0-100."""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise RoneError(f"{field} must be a numeric 0-1 fraction")
    result = float(value)
    if not math.isfinite(result) or not 0.0 <= result <= 1.0:
        raise RoneError(f"{field} must be finite and between 0 and 1")
    return result


def signed_fraction(value: Any, field: str) -> float:
    """Return a finite delta that may be negative, e.g. a win-rate difference."""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise RoneError(f"{field} must be a numeric fraction")
    result = float(value)
    if not math.isfinite(result):
        raise RoneError(f"{field} must be finite")
    return result


def envelope_records(payload: Mapping[str, Any], endpoint: str) -> list[Mapping[str, Any]]:
    """Return `data.records`, rejecting a malformed envelope.

    Every Rone endpoint wraps its rows in the same `{code, data, message, traceID}`
    envelope, so the shape check lives here once instead of being re-typed per
    producer. Non-object rows are dropped rather than raising: an endpoint is
    allowed to publish a null placeholder and the producers already tolerate it.
    """
    data = payload.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{endpoint}: response has no data object")
    records = data.get("records")
    if not isinstance(records, list):
        raise RoneError(f"{endpoint}: data.records must be an array")
    return [record for record in records if isinstance(record, dict)]


def envelope_record_data(record: Mapping[str, Any], where: str) -> dict[str, Any]:
    """Return one record's `data` object, rejecting a malformed record.

    [where] names the position that failed, e.g. `/api/x: records[2]`, so the
    message reads the same as the per-record checks the producers used to inline
    (`<endpoint>: records[2].data must be an object`).
    """
    data = record.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{where}.data must be an object")
    return data


def iso_utc(moment: datetime) -> str:
    """Format a timezone-aware datetime as an ISO-8601 UTC timestamp."""
    if moment.tzinfo is None or moment.utcoffset() is None:
        raise RoneError("timestamp must include a timezone")
    return moment.astimezone(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


# Published rates are rounded to this many decimals (0.01 pp precision) before
# they reach an asset: 6-decimal fractions were ~10% of some sidecars for
# precision nothing displays (docs/main/data.md). Trend *series* points
# use one extra decimal because patchTrend is their first-to-last difference:
# at 4 dp every difference below 0.02 pp collapses to zero.
RATE_DECIMALS = 4
TREND_RATE_DECIMALS = 5


def rounded(value: float, decimals: int = RATE_DECIMALS) -> float:
    """Round a published rate/delta to [decimals] decimals."""
    return round(float(value), decimals)


def atomic_write_json(path: Path, payload: Mapping[str, Any]) -> None:
    """Serialize deterministically and replace the target file atomically."""
    path.parent.mkdir(parents=True, exist_ok=True)
    try:
        encoded = (
            json.dumps(payload, ensure_ascii=False, sort_keys=True, indent=2, allow_nan=False) + "\n"
        ).encode("utf-8")
    except ValueError as exc:  # non-finite floats are refused before anything is written
        raise RoneError(f"cannot serialize {path.name}: {exc}") from exc
    temporary_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="wb", dir=path.parent, prefix=f".{path.name}.", suffix=".tmp", delete=False
        ) as handle:
            temporary_path = Path(handle.name)
            handle.write(encoded)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary_path, path)
    except OSError as exc:
        raise RoneError(f"could not atomically write {path}: {exc}") from exc
    finally:
        if temporary_path is not None and temporary_path.exists():
            temporary_path.unlink()


def load_json_document(path: Path, what: str) -> dict[str, Any]:
    """Read a JSON object from disk; anything else is a hard failure."""
    try:
        document = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RoneError(f"cannot read {what} {path}: {exc}") from exc
    if not isinstance(document, dict):
        raise RoneError(f"{what} {path} must be a JSON object")
    return document


def load_sidecar(path: Path, container: str = "heroes") -> tuple[dict[str, Any], list[dict[str, Any]]]:
    """Read a sidecar and return it with its mutable record list.

    Every hero sidecar in this repository has the same envelope: ``version``,
    ``updated`` and a ``heroes`` array of records joined to the catalogue by
    ``id``. A file without that shape is refused rather than guessed at.
    """
    document = load_json_document(path, "sidecar")
    records = document.get(container)
    if not isinstance(records, list) or not records:
        raise RoneError(f"{path} must contain a non-empty '{container}' array")
    for index, record in enumerate(records, start=1):
        if not isinstance(record, dict):
            raise RoneError(f"{path} {container}[{index}] must be an object")
        if "id" not in record:
            raise RoneError(f"{path} {container}[{index}] has no id")
    return document, records


def record_ids(records: Iterable[Mapping[str, Any]], what: str) -> tuple[int, ...]:
    """Return the sorted unique ids of a record list, rejecting duplicates."""
    ids: list[int] = []
    for index, record in enumerate(records, start=1):
        ids.append(positive_int(record.get("id"), f"{what} record {index}.id"))
    if len(ids) != len(set(ids)):
        raise RoneError(f"{what} contains duplicate ids")
    return tuple(sorted(ids))


def overlay_by_id(
    records: list[dict[str, Any]],
    updates: Mapping[int, Mapping[str, Any]],
    *,
    what: str,
) -> tuple[list[dict[str, Any]], int]:
    """Merge per-id updates into a record list additively.

    Existing keys are only replaced by keys the update names, record order is
    preserved, and an update for an id that the sidecar does not contain is a
    hard failure: writing a record the catalogue cannot join would corrupt the
    dataset. Returns the new list and the number of records that changed.
    """
    if not updates:
        return list(records), 0
    known = {record.get("id") for record in records}
    unknown = sorted(set(updates) - {id_ for id_ in known if isinstance(id_, int)})
    if unknown:
        raise RoneError(f"{what}: updates reference unknown hero ids {unknown[:5]}")
    merged: list[dict[str, Any]] = []
    changed = 0
    for record in records:
        update = updates.get(record.get("id"))
        if update is None:
            merged.append(dict(record))
            continue
        next_record = dict(record)
        next_record.update(update)
        if next_record != record:
            changed += 1
        merged.append(next_record)
    return merged, changed


def bump_updated(document: Mapping[str, Any], generated_at: str, changed: int) -> dict[str, Any]:
    """Copy a document, advancing ``updated`` to the generation date when content changed.

    The app refuses to install a generation whose ``updated`` is older than the
    installed one, so a stage that changes records must also advance the date;
    a stage that changed nothing must leave it alone.
    """
    result = dict(document)
    if changed and isinstance(generated_at, str) and len(generated_at) >= 10:
        result["updated"] = generated_at[:10]
    return result
