#!/usr/bin/env python3
"""Rewrite the Rone credit baked into generated assets to the sentence the terms require.

The credit is data, not only UI: the producers stamp it into their envelopes, so it
ships inside the bundled assets and is republished to the CDN mirror by
``sync_cdn_assets.py``. When the wording changes — as it did when the hosted-API terms
were re-read on 2026-12-05 (``docs/main/links.md`` §4) — every generation built before
that still carries the old sentence in fields whose names end in ``attribution``
(``academy/reference.json``, ``academy/equipment.json``, ``heroes/academy.json``,
``heroes/ranking.json`` twice, ``heroes/synergies.json``).

Re-running the producers would fix them too, but only with a live crawl, and it would
churn the ranking and matchup rows as well. This rewrites the credit and nothing else:

* only a string value that **exactly equals** a member of
  ``rone_assets.LEGACY_RONE_ATTRIBUTIONS`` is replaced, at any depth and under any key;
* files are re-serialised through ``rone_assets.atomic_write_json``, which is byte for
  byte how the producers wrote them, so the diff is the credit line alone;
* a credit that mentions Rone but is neither current nor a known legacy sentence is
  reported and fails the run — an unknown variant gets read, not guessed at.

Run: python3 -m scripts.datasets.sync_attribution [--assets-dir PATH] [--dry-run]
Exit 0 when every asset carries the current credit, 1 otherwise.
"""
from __future__ import annotations

import argparse
import json
import sys
from collections.abc import Iterator
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

try:  # package import (scripts.datasets.sync_attribution) used by the unit tests
    from .rone_assets import LEGACY_RONE_ATTRIBUTIONS, RONE_ATTRIBUTION, atomic_write_json
except ImportError:  # direct script execution: python3 -m scripts.datasets.sync_attribution
    from rone_assets import LEGACY_RONE_ATTRIBUTIONS, RONE_ATTRIBUTION, atomic_write_json

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_ASSETS = ROOT / "app" / "src" / "main" / "assets"

# A key is a credit field when its name ends in "attribution" (attribution,
# matchupAttribution, trendAttribution). Case-insensitive: the app's own data files are
# camelCase, but a future producer is not obliged to be.
CREDIT_KEY_SUFFIX = "attribution"
PROVIDER_MARKERS = ("rone", "arena.rone.dev")


@dataclass
class Replacement:
    """One credit value that was (or would be) rewritten."""

    file: str
    path: str
    old: str


@dataclass
class SyncReport:
    """What a run found and did."""

    scanned: int = 0
    replacements: list[Replacement] = field(default_factory=list)
    rewritten_files: list[str] = field(default_factory=list)
    unknown_credits: list[Replacement] = field(default_factory=list)
    unparsable: list[str] = field(default_factory=list)

    @property
    def clean(self) -> bool:
        return not self.unknown_credits and not self.unparsable


def iter_json_files(assets_dir: Path) -> Iterator[Path]:
    """Every ``*.json`` under ``assets_dir``, in a stable order."""
    return iter(sorted(assets_dir.rglob("*.json")))


def walk_strings(document: Any, path: str = "") -> Iterator[tuple[str, Any, str | int, Any]]:
    """Yield ``(json_path, container, key, value)`` for every string in ``document``.

    The container and key are yielded with the value so a caller can rewrite in place
    without a second traversal.
    """
    if isinstance(document, dict):
        for key, value in document.items():
            child_path = f"{path}.{key}" if path else str(key)
            if isinstance(value, str):
                yield child_path, document, key, value
            else:
                yield from walk_strings(value, child_path)
    elif isinstance(document, list):
        for index, value in enumerate(document):
            child_path = f"{path}[{index}]"
            if isinstance(value, str):
                yield child_path, document, index, value
            else:
                yield from walk_strings(value, child_path)


def is_credit_key(key: str | int) -> bool:
    """True for a mapping key whose name marks the value as an attribution line."""
    return isinstance(key, str) and key.lower().endswith(CREDIT_KEY_SUFFIX)


def mentions_provider(value: str) -> bool:
    lowered = value.lower()
    return any(marker in lowered for marker in PROVIDER_MARKERS)


def sync_document(document: Any, relative_name: str) -> tuple[list[Replacement], list[Replacement]]:
    """Rewrite legacy credits in ``document`` in place.

    Returns ``(replacements, unknown_credits)``. Only exact matches against the known
    legacy sentences are touched; anything else that looks like a Rone credit in a credit
    field is reported for a human to read.
    """
    replacements: list[Replacement] = []
    unknown: list[Replacement] = []
    # Materialised before the loop: the rewrite below replaces a value in the container
    # the generator is still walking.
    for json_path, container, key, value in list(walk_strings(document)):
        stripped = value.strip()
        if stripped in LEGACY_RONE_ATTRIBUTIONS:
            container[key] = RONE_ATTRIBUTION  # type: ignore[index]
            replacements.append(Replacement(relative_name, json_path, stripped))
        elif is_credit_key(key) and mentions_provider(stripped) and stripped != RONE_ATTRIBUTION:
            unknown.append(Replacement(relative_name, json_path, stripped))
    return replacements, unknown


def sync_assets(assets_dir: Path, *, dry_run: bool = False) -> SyncReport:
    """Scan every asset, rewriting stale credits unless ``dry_run``."""
    report = SyncReport()
    if not assets_dir.is_dir():
        report.unparsable.append(f"{assets_dir} is not a directory")
        return report
    for path in iter_json_files(assets_dir):
        relative = path.relative_to(assets_dir).as_posix()
        report.scanned += 1
        try:
            document = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
            report.unparsable.append(f"{relative}: {exc}")
            continue
        replacements, unknown = sync_document(document, relative)
        report.unknown_credits.extend(unknown)
        if not replacements:
            continue
        report.replacements.extend(replacements)
        report.rewritten_files.append(relative)
        if not dry_run:
            atomic_write_json(path, document)
    return report


def render(report: SyncReport, *, dry_run: bool) -> str:
    """The stdout report: one line per credit, then the totals."""
    lines: list[str] = []
    verb = "would rewrite" if dry_run else "rewrote"
    for item in report.replacements:
        lines.append(f"{verb} {item.file} :: {item.path}")
    for item in report.unknown_credits:
        lines.append(f"UNRECOGNISED CREDIT {item.file} :: {item.path} = {item.old!r}")
    for entry in report.unparsable:
        lines.append(f"UNPARSABLE {entry}")
    lines.append(
        f"scanned {report.scanned} JSON files: {len(report.replacements)} credit(s) "
        f"{verb} in {len(report.rewritten_files)} file(s), "
        f"{len(report.unknown_credits)} unrecognised, {len(report.unparsable)} unparsable"
    )
    lines.append(f"current credit: {RONE_ATTRIBUTION}")
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--assets-dir", type=Path, default=DEFAULT_ASSETS,
                        help=f"asset directory to scan (default: {DEFAULT_ASSETS})")
    parser.add_argument("--dry-run", action="store_true",
                        help="report what would change without writing any file")
    args = parser.parse_args(argv)

    report = sync_assets(args.assets_dir.expanduser().resolve(), dry_run=args.dry_run)
    sys.stdout.write(render(report, dry_run=args.dry_run))
    return 0 if report.clean else 1


if __name__ == "__main__":
    raise SystemExit(main())
