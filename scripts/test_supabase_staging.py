#!/usr/bin/env python3
"""Stage two synthetic files in private Storage, verify, then remove exact objects."""
from __future__ import annotations

import json
import os
import sys
import tempfile
from pathlib import Path

from scripts import private_dataset_staging as staging
from scripts import test_supabase_publisher as probe


def main() -> int:
    secret = os.environ.get("SUPABASE_SECRET_KEY", "")
    try:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / "sample").mkdir()
            (root / "sample" / "one.json").write_text('{"sample":1}\n', encoding="utf-8")
            (root / "sample" / "two.json").write_text('{"sample":2}\n', encoding="utf-8")
            generation, data = staging.stage(root, ["sample/one.json", "sample/two.json"], secret)
        print("PASS: two synthetic files and their manifest staged and verified; no generation activated.", flush=True)
        names = [f"dataset-staging/{generation}/files/{entry['path']}" for entry in data["files"]]
        names.append(f"dataset-staging/{generation}/manifest.json")
        status, result = probe.send("DELETE", "/storage/v1/object/default", secret,
                                    json.dumps({"prefixes": names}).encode())
        if status != 200:
            raise staging.StagingError(f"Cleanup failed for {generation} (HTTP {status}).")
        try:
            removed = json.loads(result)
            removed_names = {item["name"] for item in removed if isinstance(item, dict) and "name" in item}
            if not isinstance(removed, list) or removed_names != set(names):
                raise ValueError("incorrect cleanup response")
        except (ValueError, TypeError, KeyError):
            raise staging.StagingError(f"Cleanup was not confirmed for {generation}.") from None
        print("PASS: exact synthetic staging objects removed.", flush=True)
    except (staging.StagingError, probe.Failure, OSError) as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
