"""Download-manifest sync: DatasetStore.kt's file list against the assets on disk."""

import re

from .asset_check_state import (
    ASSETS,
    BUILD_ONLY_ASSET_JSON_PATHS,
    ROOT,
    check,
)
from .check_guides import guide_roles, meta_types_by_role

# Download-manifest sync: DatasetStore.files is both the updater's download list and
# (via validateDataset's 1 + 2*types size rule) coupled to each meta.json "types" index.
# A data-only change that adds a file without a matching manifest edit therefore bricks
# every in-app update on-device while CI stays green — so CI compares the manifest,
# expanded from DatasetStore.kt source, against the files actually on disk here.
kt_manifest = ROOT / "app" / "src" / "main" / "java" / "com" / "mlbb" / "plus" / "ui" / "model" / "DatasetStore.kt"
if not kt_manifest.is_file():
    check(False, f"Kotlin manifest not found: {kt_manifest}")
else:
    kt_source = kt_manifest.read_text(encoding="utf-8")
    kt_guide_types = {
        m.group(1): re.findall(r'"([^"]+)"', m.group(2))
        for m in re.finditer(r'guidePaths\("(\w+)",\s*listOf\((.*?)\)\)', kt_source, re.S)
    }
    kt_paths = set()
    for literal in re.findall(r'"([^"]+)"', kt_source):
        if "$" in literal or "/" not in literal or not literal.endswith(".json"):
            continue
        if re.fullmatch(r"[A-Za-z0-9_./-]+", literal):
            kt_paths.add(literal)
    for role, type_ids in kt_guide_types.items():
        kt_paths.add(f"guides/{role}/meta.json")
        for type_id in type_ids:
            kt_paths.add(f"guides/{role}/{type_id}/profile.json")
            kt_paths.add(f"guides/{role}/{type_id}/steps.json")
    # Build-time provenance, not a downloadable dataset file: icons/manifest.json is
    # written by build_image_assets.py and recorded here, and the app never reads it
    # (the .webp bytes it describes are bundled, not downloaded). It is therefore not
    # part of DatasetStore.allPaths, so it must not count as an unlisted dataset.
    BUILD_ONLY_ASSET_JSON = BUILD_ONLY_ASSET_JSON_PATHS
    disk_paths = {
        p.relative_to(ASSETS).as_posix()
        for p in ASSETS.rglob("*.json")
        if p.relative_to(ASSETS).as_posix() not in BUILD_ONLY_ASSET_JSON
    }
    only_disk = sorted(disk_paths - kt_paths)
    only_kotlin = sorted(kt_paths - disk_paths)
    # Only the exact provenance file is exempt; any *other* JSON under icons/ is a
    # dataset the updater would try to download, so it must still be declared.
    stray_icons_json = sorted(
        p for p in disk_paths if p.startswith("icons/") and p.endswith(".json")
    )
    check(not stray_icons_json,
          f"unexpected JSON under assets/icons/ (only {sorted(BUILD_ONLY_ASSET_JSON)} may live there): "
          f"{stray_icons_json[:5]}")
    check(
        not only_disk and not only_kotlin,
        "DatasetStore.kt manifest does not match the files on disk "
        f"(on disk but not in Kotlin: {only_disk}; in Kotlin but not on disk: {only_kotlin})",
    )
    if not only_disk and not only_kotlin:
        print(f"kotlin manifest: {len(kt_paths)} paths match disk")
    for role in guide_roles:
        meta_types = meta_types_by_role.get(role, [])
        if not meta_types:
            continue  # already reported by load_guide_doc
        disk_types = sorted(p.name for p in (ASSETS / "guides" / role).iterdir() if p.is_dir())
        check(
            disk_types == sorted(str(t) for t in meta_types),
            f"{role}_guide.json: meta types {sorted(str(t) for t in meta_types)} != guide directories {disk_types}",
        )

