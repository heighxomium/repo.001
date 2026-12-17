"""The five pipeline stages: reference, equipment, buildpath, heroes and the roster audit."""

from __future__ import annotations

import json
from collections.abc import Mapping, Sequence
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from .academy_config import (
    ACADEMY_PATH,
    ATTRIBUTION,
    BUILDPATH_PATH,
    CATALOG_ITEMS_PATH,
    DEFAULT_ROSTER,
    EQUIPMENT_PATH,
    LOGGER,
    PRICE_PATH,
    REFERENCE_PATH,
    SCHEMA_VERSION,
    _text,
)
from .academy_equipment_projectors import (
    EQUIPMENT_CATALOG_OVERRIDES,
    _catalog_item_ids,
    _catalog_items,
    project_buildpath_updates,
    project_equipment,
)
from .academy_hero_projectors import (
    project_builds,
    project_duration_win_rate,
    project_hero_lanes,
    project_hero_titles,
)
from .academy_reference_projectors import (
    project_game_version,
    project_roles,
    project_spells,
    project_talents,
)
from .rone_assets import (
    atomic_write_json,
    bump_updated,
    iso_utc,
    load_json_document,
    load_sidecar,
    overlay_by_id,
    positive_int,
    rounded,
)
from .rone_client import RoneError

# --------------------------------------------------------------------------- #
# Stages
# --------------------------------------------------------------------------- #

def _envelope(generated_at: str, endpoint: str, **extra: Any) -> dict[str, Any]:
    document = {
        "schemaVersion": SCHEMA_VERSION,
        "version": f"academy-{generated_at[:10]}",
        "updated": generated_at[:10],
        "generatedAt": generated_at,
        "provider": "Rone Arena API",
        "sourceEndpoint": endpoint,
        "attribution": ATTRIBUTION,
    }
    document.update(extra)
    return document


def stage_reference(source: Any, *, reference_path: Path = REFERENCE_PATH, dry_run: bool = False) -> int:
    """academy/reference.json: spells, emblem talents, roles and the game version."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    document = _envelope(
        generated_at,
        "https://arena.rone.dev/api/academy/{spells,emblems,roles,meta/version}",
        gameVersion=project_game_version(source.meta_version()),
        spells=project_spells(source.spells()),
        talents=project_talents(source.emblems()),
        roles=project_roles(source.roles()),
    )
    _validate_reference(document)
    if dry_run:
        LOGGER.info(
            "reference: dry run, %d spells, %d talents, %d roles",
            len(document["spells"]), len(document["talents"]), len(document["roles"]),
        )
        return 0
    atomic_write_json(reference_path, document)
    LOGGER.info(
        "reference: wrote %d spells, %d talents, %d roles to %s",
        len(document["spells"]), len(document["talents"]), len(document["roles"]),
        reference_path,
    )
    return 1


def _validate_reference(document: Mapping[str, Any]) -> None:
    """Fail closed on an empty or self-inconsistent reference document."""
    for key in ("spells", "talents", "roles"):
        section = document.get(key)
        if not isinstance(section, list) or not section:
            raise RoneError(f"academy/reference.json: '{key}' must be a non-empty array")
        ids = [entry["id"] for entry in section if "id" in entry]
        if ids and len(ids) != len(set(ids)):
            raise RoneError(f"academy/reference.json: duplicate ids in '{key}'")
    if not _text(document.get("gameVersion")):
        raise RoneError("academy/reference.json: gameVersion is required")


def stage_equipment(
    source: Any,
    *,
    equipment_path: Path = EQUIPMENT_PATH,
    catalog_items_path: Path = CATALOG_ITEMS_PATH,
    dry_run: bool = False,
) -> int:
    """academy/equipment.json: the full published equipment catalogue."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    active_ids = set(_catalog_item_ids(catalog_items_path).values())
    for key, target in EQUIPMENT_CATALOG_OVERRIDES.items():
        if target not in active_ids:
            raise RoneError(f"EQUIPMENT_CATALOG_OVERRIDES[{key!r}] -> {target} is not an active catalogue item")
    catalog_item_ids = _catalog_item_ids(catalog_items_path)
    equipment = project_equipment(
        source.equipment(), source.equipment_expanded(), catalog_item_ids=catalog_item_ids
    )
    document = _envelope(
        generated_at,
        "https://arena.rone.dev/api/academy/equipment",
        equipment=equipment,
    )
    ids = [entry["id"] for entry in equipment]
    if len(ids) != len(set(ids)):
        raise RoneError("academy/equipment.json: duplicate equipment ids")
    if dry_run:
        LOGGER.info("equipment: dry run, %d entries", len(equipment))
        return 0
    atomic_write_json(equipment_path, document)
    LOGGER.info("equipment: wrote %d entries to %s", len(equipment), equipment_path)
    return 1


def _catalog_prices(price_path: Path) -> dict[int, int | None]:
    """`{catalogue item id: shop price or None}` from `items/price.json`."""
    _document, records = load_sidecar(price_path, "items")
    prices: dict[int, int | None] = {}
    for record in records:
        item_id = positive_int(record.get("id"), f"{price_path} item id")
        value = record.get("price")
        if value is not None and type(value) is not int:
            raise RoneError(f"{price_path}: item {item_id} price must be an integer or null")
        prices[item_id] = value
    return prices


def stage_buildpath(
    source: Any,
    *,
    buildpath_path: Path = BUILDPATH_PATH,
    catalog_items_path: Path = CATALOG_ITEMS_PATH,
    price_path: Path = PRICE_PATH,
    patch: str = "",
    dry_run: bool = False,
) -> int:
    """`items/buildpath.json`: live Academy recipes joined to catalogue item ids."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    catalog_items = _catalog_items(catalog_items_path)
    catalog_item_ids = _catalog_item_ids(catalog_items_path)
    equipment = project_equipment(
        source.equipment(), source.equipment_expanded(), catalog_item_ids=catalog_item_ids
    )
    document, records = load_sidecar(buildpath_path, "items")
    updates = project_buildpath_updates(
        equipment,
        catalog_items,
        _catalog_prices(price_path),
        {int(record["id"]): record for record in records},
    )
    merged, changed = overlay_by_id(list(records), updates, what=str(buildpath_path))
    if not changed:
        LOGGER.info("buildpath: nothing to write; %s left untouched", buildpath_path.name)
        return 0
    payload = dict(bump_updated(document, generated_at, changed))
    prefix = f"{patch}-" if patch else ""
    payload["version"] = f"{prefix}livegraph-{generated_at[:10]}"
    metadata = dict(payload.get("buildTreeMetadata") or {})
    metadata.update({
        "updated": generated_at[:10],
        "method": (
            "buildComponents is projected from the live Academy targetequipid reverse graph joined "
            "by catalogId (plus reviewed overrides); buildsInto is its exact reverse edge. "
            "quantityVerified is true only when an override or an identical prior component set "
            "verifies the count; unverified counts default to 1 and render no xN badge."
        ),
        "source": "Rone Arena API /api/academy/equipment/expanded",
    })
    if patch:
        metadata["patch"] = patch
    payload["buildTreeMetadata"] = metadata
    payload["items"] = merged
    if dry_run:
        LOGGER.info("buildpath: dry run, %d records would change in %s", changed, buildpath_path.name)
        return changed
    atomic_write_json(buildpath_path, payload)
    LOGGER.info("buildpath: wrote %d changed records to %s", changed, buildpath_path)
    return changed


def catalogue_patch(roster_path: Path) -> str:
    """The catalogue's patch label, e.g. "2.2.23" from version "2.2.23-tier-2026-11-23"."""
    document = load_json_document(roster_path, "hero catalogue")
    version = document.get("version")
    return _text(version).split("-")[0] if isinstance(version, str) else ""


def _load_or_seed_sidecar(
    path: Path, roster_ids: Sequence[int], generated_at: str, patch: str = "",
) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    """Load the academy sidecar, or seed it with one bare record per roster hero.

    Install-time validation requires every hero sidecar to cover the whole
    catalogue roster, so a first run seeds `{"id": n}` rows that this and later
    runs fill in. The seeded `version` follows the sidecar convention
    (`<catalogue patch>-academy-<date>`); `updated` is the generation date.
    """
    if path.is_file():
        return load_sidecar(path)
    prefix = f"{patch}-" if patch else ""
    document = {
        "version": f"{prefix}academy-{generated_at[:10]}",
        "updated": generated_at[:10],
        "provider": "Rone Arena API",
        "attribution": ATTRIBUTION,
        "heroes": [{"id": hero_id} for hero_id in roster_ids],
    }
    return document, document["heroes"]


def stage_heroes(
    source: Any, roster_ids: Sequence[int], *, academy_path: Path = ACADEMY_PATH, dry_run: bool = False,
    patch: str = "",
) -> int:
    """heroes/academy.json: lanes, measured builds and the duration win-rate series.

    One lane lookup per hero decides which lanes to query; builds are fetched
    for every published lane and the timeline for the first one (the endpoint is
    lane-scoped and the first lane is the hero's primary). Heroes the source has
    no data for keep whatever record they already have.
    """
    generated_at = iso_utc(datetime.now(timezone.utc))
    document, records = _load_or_seed_sidecar(academy_path, roster_ids, generated_at, patch)
    updates: dict[int, dict[str, Any]] = {}
    for hero_id in roster_ids:
        lane_payload = source.hero_lane(hero_id)
        if lane_payload is None:
            continue
        lanes = project_hero_lanes(lane_payload)
        if not lanes:
            continue
        builds: list[dict[str, Any]] = []
        for lane_slug, lane_label in lanes:
            payload = source.hero_builds(hero_id, lane_slug)
            if payload is not None:
                builds.extend(project_builds(payload, lane_label))
        # Keys are prefixed where the catalogue record already has one: sidecar keys overlay
        # catalogue keys in the loader, so a bare `lanes` would shadow heroes.json's own lanes.
        update: dict[str, Any] = {
            "id": hero_id,
            "academyLanes": [label for _slug, label in lanes],
            "builds": builds,
        }
        timeline_payload = source.hero_timeline(hero_id, lanes[0][0])
        if timeline_payload is not None:
            projected = project_duration_win_rate(timeline_payload)
            if projected is not None:
                update.update(projected)
                update["durationLane"] = lanes[0][1]
        updates[hero_id] = update
    return _write_sidecar(
        academy_path,
        document,
        records,
        updates,
        label="heroes",
        generated_at=generated_at,
        dry_run=dry_run,
    )


def _is_rate(value: object) -> bool:
    """True for a finite numeric rate; bool is an int subclass and is never a rate."""
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def _normalize_academy_record(record: dict[str, Any]) -> dict[str, Any]:
    """Round every published rate on one academy row to RATE_DECIMALS."""
    row = dict(record)
    builds = row.get("builds")
    if isinstance(builds, list):
        row["builds"] = [
            {**build, **{key: rounded(build[key]) for key in ("pickRate", "winRate") if _is_rate(build.get(key))}}
            if isinstance(build, dict)
            else build
            for build in builds
        ]
    buckets = row.get("durationWinRate")
    if isinstance(buckets, list):
        normalized_buckets = []
        for bucket in buckets:
            if isinstance(bucket, dict) and _is_rate(bucket.get("winRate")):
                normalized_buckets.append({**bucket, "winRate": rounded(bucket["winRate"])})
            else:
                normalized_buckets.append(bucket)
        row["durationWinRate"] = normalized_buckets
    total = row.get("durationTotalWinRate")
    if _is_rate(total):
        row["durationTotalWinRate"] = rounded(total)
    return row


def _write_sidecar(
    path: Path,
    document: Mapping[str, Any],
    records: Sequence[Mapping[str, Any]],
    updates: Mapping[int, Mapping[str, Any]],
    *,
    label: str,
    generated_at: str,
    dry_run: bool,
) -> int:
    original = [dict(record) for record in records]
    merged, _ = overlay_by_id(list(records), updates, what=str(path))
    normalized = [_normalize_academy_record(record) for record in merged]
    changed = sum(1 for before, after in zip(original, normalized, strict=True) if before != after)
    if not changed:
        LOGGER.info("%s: nothing to write; %s left untouched", label, path.name)
        return 0
    payload = dict(bump_updated(document, generated_at, changed))
    payload["heroes"] = normalized
    if dry_run:
        LOGGER.info("%s: dry run, %d records would change in %s", label, changed, path.name)
        return changed
    atomic_write_json(path, payload)
    LOGGER.info("%s: wrote %d changed records to %s", label, changed, path.name)
    return changed


def stage_audit(source: Any, roster_path: Path = DEFAULT_ROSTER) -> int:
    """Report-only: game version, hero titles and lane assignments vs the catalogue."""
    catalogue = load_json_document(roster_path, "hero catalogue")
    heroes = catalogue.get("heroes")
    if not isinstance(heroes, list) or not heroes:
        raise RoneError("hero catalogue must contain a non-empty heroes array")
    by_id = {hero.get("id"): hero for hero in heroes if isinstance(hero, dict)}

    titles = project_hero_titles(source.hero_catalog())
    game_version = project_game_version(source.meta_version())
    missing_titles = sorted(set(by_id) - set(titles))
    new_titles = sorted(set(titles) - set(by_id))

    lane_mismatches: list[str] = []
    for hero_id in sorted(by_id):
        lane_payload = source.hero_lane(hero_id)
        if lane_payload is None:
            continue
        lanes = project_hero_lanes(lane_payload)
        if not lanes:
            continue
        hero = by_id[hero_id]
        catalogue_lanes = hero.get("lanes") if isinstance(hero.get("lanes"), list) else [hero.get("lane")]
        catalogue_lanes = [lane for lane in catalogue_lanes if isinstance(lane, str)]
        upstream = [label for _slug, label in lanes]
        if catalogue_lanes and not set(upstream) & set(catalogue_lanes):
            lane_mismatches.append(f"hero {hero_id}: catalogue {catalogue_lanes} vs upstream {upstream}")

    report = {
        "generatedAt": iso_utc(datetime.now(timezone.utc)),
        "attribution": ATTRIBUTION,
        "academyGameVersion": game_version,
        "catalogueVersion": catalogue.get("version"),
        "roster": {"catalogue": len(by_id), "academyTitles": len(titles)},
        "heroesWithoutAcademyTitle": missing_titles,
        "academyHeroIdsNotInCatalogue": new_titles,
        "laneMismatches": lane_mismatches,
    }
    print(json.dumps(report, indent=2, sort_keys=True, ensure_ascii=False))
    if missing_titles:
        LOGGER.warning("%d catalogue hero(s) have no academy title", len(missing_titles))
    if new_titles:
        LOGGER.warning("%d academy hero id(s) are absent from the catalogue: %s", len(new_titles), new_titles)
    if lane_mismatches:
        LOGGER.warning(
            "%d hero lane assignment(s) disagree with the academy lane endpoint",
            len(lane_mismatches),
        )
    return 0
