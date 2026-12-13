#!/usr/bin/env python3
"""Stage two synthetic files in private Storage, verify them, then remove exactly those objects.

The point of this probe is the *publishing* path without a publish: it proves the service key can
write into ``datasets/<generation>/``, that every uploaded byte reads back identical, that the
manifest is written last, and that nothing is activated. Cleanup then proves the exact objects can
be removed and that the removal is independently confirmed.

Both halves go through one implementation (`private_dataset_staging.stage` and `.discard`), so the
probe exercises the same code the publisher uses instead of a second, drifting copy.
"""
from __future__ import annotations

import sys
import tempfile
from pathlib import Path

from scripts.delivery import private_dataset_staging as staging
from scripts.probes import test_supabase_publisher as probe


def main() -> int:
    secret = staging.os.environ.get("SUPABASE_SECRET_KEY", "")
    created: list[str] = []
    generation = ""
    try:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / "sample").mkdir()
            (root / "sample" / "one.json").write_text('{"sample":1}\n', encoding="utf-8")
            (root / "sample" / "two.json").write_text('{"sample":2}\n', encoding="utf-8")
            # `created` is filled as objects land, so a failure mid-upload still knows exactly
            # which names exist; the generation comes back only on success, which is why the
            # rollback below also derives it from the recorded names.
            generation, _ = staging.stage(
                root, ["sample/one.json", "sample/two.json"], secret, created
            )
        print(
            f"PASS: staged {len(created)} synthetic object(s) for {generation}, every byte "
            "verified, manifest last, nothing activated.",
            flush=True,
        )
    except (staging.StagingError, probe.Failure, OSError) as error:
        print(f"FAIL: staging failed: {error}", file=sys.stderr)
        # A failure mid-upload never returns a generation, but every recorded name starts with
        # `datasets/<generation>/`, so the prefix is recoverable from the names themselves.
        if not generation and created:
            generation = created[0].split("/")[1]
        # A partial prefix must never be left behind; rolling back is itself checked.
        if generation and created:
            try:
                leftovers = staging.discard(generation, created, secret)
            except staging.StagingError as cleanup_error:
                print(f"FAIL: rollback of {generation} could not run: {cleanup_error}", file=sys.stderr)
                return 1
            if leftovers:
                print(
                    f"FAIL: rollback of {generation} left {len(leftovers)} object(s) behind.",
                    file=sys.stderr,
                )
                return 1
            print(f"PASS: rolled back {len(created)} object(s) from the failed attempt.", flush=True)
        return 1

    # Success path: remove what this run created and confirm each removal.
    try:
        leftovers = staging.discard(generation, created, secret)
    except staging.StagingError as error:
        print(f"FAIL: cleanup of {generation} could not run: {error}", file=sys.stderr)
        return 1
    if leftovers:
        print(
            f"FAIL: cleanup of {generation} left {len(leftovers)} object(s) behind: "
            + ", ".join(leftovers[:3]),
            file=sys.stderr,
        )
        return 1
    print(f"PASS: exact synthetic objects removed and confirmed for {generation}.", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
