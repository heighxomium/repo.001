#!/usr/bin/env python3
"""Image-dataset producer: fetch the API's icon art into bundled media files.

The text datasets already carry the identity key of every icon family
(`HeroSkill.skillId`, `AcademySpell/AcademyTalent/AcademyRole.id`, equipment
`id`), so the app derives icon paths from them — `icons/skills/{id}.webp` and
siblings (support/docs/main/data.md, "Media datasets"). This producer owns the bytes
behind those paths as its own task with its own manifest, independent of the
text producers (support/docs/main/data.md "Media datasets"): a failing
image host never touches a text refresh, and every file it writes is
content-hash-stable (never re-written for identical bytes).

Families and their upstream identity:

  icons/skills/{skillId}.webp    hero detail  heroskilllist[].skilllist[].skillicon
  icons/spells/{id}.webp         /api/academy/spells    data.__data.skillid + skillicon
  icons/talents/{id}.webp        /api/academy/emblems   data.emblemskill.skillid + skillicon
  icons/emblems/{id}.webp        /api/academy/roles     data.emblem_id + emblem_icon
  icons/equipment/{equipid}.webp /api/academy/equipment equipid + equipicon (Academy id space)
  items/portraits/{catalogId}.webp  same feed, resolved through `catalogId` ONLY
  heroes/wallpapers/{heroId}.webp /api/heroes/{id}/wallpapers skin00 landscape wallpaper

Two equipment id spaces exist and collide numerically (Academy `2008` is
Corrosion Scythe; catalogue `2008` is Ice Queen Wand). `AssetImage` reads
`items/portraits/{catalogueId}.webp`, so `items` NEVER keys by raw `equipid`:
an equipment icon lands in `items/portraits/` only under its verified `catalogId`
(name join + reviewed overrides), while every Academy row also lands under its
own id in `icons/equipment/`.

Policy: wsrv.nl icon proxy URLs request a bounded square WebP (`output=webp&w=…&h=…&fit=cover`),
so `.webp` files are real WebP at icon resolution rather than full-size PNG/SVG bytes.
Default-skin hero wallpapers (`skinid == "skin00"`, excluding the shared `"/"` banner and
non-default skins) request landscape aspect-preserving WebP (`w=960&output=webp&q=78`).
Bytes still pass a magic-byte check (webp/png/jpeg — raw SVG and HTML are rejected per
file) and are stored as fetched, so the manifest is hash-stable by construction. A
per-file failure logs a warning and leaves the previous file untouched — the same
left-untouched semantics as the text stages. The manifest (`icons/manifest.json`)
records per file: sha256, bytes, width, height, source URL and fetchedAt; identical
content keeps its existing entry verbatim, so unchanged runs rewrite nothing.

Images use their own downloader because icon URLs sit behind the wsrv.nl image
proxy rather than the Rone API hosts; both the initial host and every redirect
target are restricted to the documented HTTPS image hosts (`wsrv.nl`,
`images.weserv.nl`, `akmweb.youngjoygame.com`).

Run:
  python3 -m support.scripts build-image-assets --stage all --input-dir support/test/api
  python3 -m support.scripts build-image-assets --stage all --fetch
"""
from __future__ import annotations

import logging
from pathlib import Path

from .build_academy_assets import _catalog_item_ids
from .image_bytes import image_size, sha256_hex, sniff_image
from .image_config import (
    ASSETS,
    FAMILY_DIRS,
    LOGGER,
    IconTarget,
)
from .image_download import AllowlistedImageRedirectHandler, build, image_http_get, load_manifest, manifest_path
from .image_sources import CapturedSource, LiveSource
from .image_targets import (
    collect_targets,
    extract_wallpapers,
    normalize_icon_url,
    normalize_wallpaper_url,
    validated_image_url,
)
from .image_verification import manifest_orphans, verify_manifest
from .rone_client import RoneError

# The producer's public surface: everything tests import from here.
__all__ = [
    "FAMILY_DIRS",
    "AllowlistedImageRedirectHandler",
    "CapturedSource",
    "IconTarget",
    "LiveSource",
    "build",
    "collect_targets",
    "extract_wallpapers",
    "image_http_get",
    "image_size",
    "load_manifest",
    "manifest_orphans",
    "manifest_path",
    "normalize_icon_url",
    "normalize_wallpaper_url",
    "run",
    "sha256_hex",
    "sniff_image",
    "validated_image_url",
    "verify_manifest",
]

# --------------------------------------------------------------------------- #
# The script's job
# --------------------------------------------------------------------------- #


def run(stage: str = "all", input_dir: Path | None = None,
        assets_dir: Path = ASSETS, dry_run: bool = False) -> int:
    """Build the bundled image datasets from the API's icon URLs; 0 written, 1 aborted.

    ``all`` builds every family. ``input_dir`` replays captured responses instead of fetching
    (tests, offline comparisons); ``dry_run`` reports without writing.
    """
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    assets_dir = Path(assets_dir)
    families = tuple(FAMILY_DIRS) if stage == "all" else (stage,)
    if stage != "all" and stage not in FAMILY_DIRS:
        raise ValueError(f"unknown stage: {stage}")

    def build_and_check() -> int:
        source = CapturedSource(Path(input_dir)) if input_dir else LiveSource()
        manifest = load_manifest(manifest_path(assets_dir))
        catalog_ids = _catalog_item_ids(assets_dir / "catalog" / "items.json") if "items" in families else None
        targets = collect_targets(source, families, catalog_item_ids=catalog_ids)
        LOGGER.info("image targets: %d (%s)", len(targets), ", ".join(families))
        document = build(
            targets,
            assets_dir,
            transport=image_http_get,
            dry_run=dry_run,
            manifest=manifest,
        )
        if dry_run:
            return 0
        # Self-check before the post-build validator runs: a manifest that disagrees
        # with the bytes on disk, or a leftover file no entry claims, used to surface
        # only after every stage had already finished (Worker (Main) #47693006311).
        problems = verify_manifest(assets_dir, document)
        orphans = manifest_orphans(assets_dir, document, families=families)
        # items/portraits/ holds a curated legacy set that predates the manifest, so an
        # unclaimed file there is a warning; every other family is fully producer-owned,
        # and an unclaimed file is a stale leftover that breaks the post-build validator.
        hard_orphans = [o for o in orphans if not o.startswith("items/")]
        for soft in (o for o in orphans if o.startswith("items/")):
            LOGGER.warning("%s is not in the manifest (curated legacy file?)", soft)
        if problems or hard_orphans:
            for problem in problems[:5]:
                LOGGER.error("%s", problem)
            for orphan in hard_orphans[:5]:
                LOGGER.error("unclaimed file under a family directory: %s", orphan)
            raise RoneError(
                f"image output failed its own check: {len(problems)} manifest problem(s), "
                f"{len(hard_orphans)} unclaimed file(s)"
            )
        return 0

    try:
        return build_and_check()
    except RoneError as exc:
        LOGGER.error("%s", exc)
        return 1

if __name__ == "__main__":
    raise SystemExit(run())
