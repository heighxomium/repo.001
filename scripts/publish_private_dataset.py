#!/usr/bin/env python3
"""Publish one private dataset generation (docs/temp/private-dataset-contract.md §7).

    # validate only: prints the generation, count, bytes and manifest digest; uploads nothing
    python3 scripts/publish_private_dataset.py --source app/src/main/assets --dry-run

    # publish: stage, read back every byte, commit, then activate with a CAS on the epoch
    python3 scripts/publish_private_dataset.py --source app/src/main/assets \\
        --confirm-publish --actor ci:github-actions --expected-epoch 3

The expected set is read from ``DatasetStore.kt`` (the client's own manifest) unless
``--expected-file`` supplies a newline-separated list. Never pass credentials on the command line:
``SUPABASE_URL`` and ``SUPABASE_SECRET_KEY`` come from the environment.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from scripts import private_dataset_contract as contract
from scripts import private_dataset_publish as publish
from scripts import validate_assets


def default_expected() -> list[str]:
    return contract.expected_bundled_paths()


def semantic_validator(assets: Path):
    """Reuse the repository's asset validator over the same tree the publisher uploads."""

    def validate(root: Path) -> None:
        if root.resolve() != assets.resolve():
            # Only the bundled tree has the validator's cross-reference knowledge.
            return
        code = validate_assets.main(["--assets-dir", str(root)])
        if code:
            raise publish.PublishError("Semantic validation failed; refusing to publish.")

    return validate


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", type=Path, default=Path("app/src/main/assets"))
    parser.add_argument("--expected-file", type=Path, help="newline-separated expected paths")
    parser.add_argument("--confirm-publish", action="store_true", help="upload, commit and activate")
    parser.add_argument("--dry-run", action="store_true", help="validate and print the plan only")
    parser.add_argument("--actor", default="publisher:unknown", help="audit label (not a secret)")
    parser.add_argument("--expected-epoch", type=int, help="refuse if the active epoch differs")
    parser.add_argument("--generation", help="fixed generation id (testing only)")
    parser.add_argument("--skip-semantic-validation", action="store_true")
    args = parser.parse_args(argv)

    if args.confirm_publish and args.dry_run:
        parser.error("Choose --dry-run or --confirm-publish, not both.")
    expected = (
        [line.strip() for line in args.expected_file.read_text(encoding="utf-8").splitlines() if line.strip()]
        if args.expected_file
        else default_expected()
    )
    if not expected:
        print("FAIL: the expected set is empty.", file=sys.stderr)
        return 1
    try:
        publisher = publish.Publisher.from_env()
    except publish.PublishError as error:
        publisher = None
        if args.confirm_publish:
            print(f"FAIL: {error}", file=sys.stderr)
            return 1
    try:
        result = publish.publish(
            args.source,
            expected,
            publisher,
            actor=args.actor,
            confirm=args.confirm_publish,
            expected_epoch=args.expected_epoch,
            semantic_validator=None if args.skip_semantic_validation else semantic_validator(args.source),
            generation=args.generation,
        )
    except publish.PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    summary = {"activated": result.activated, "dry_run": result.dry_run, "epoch": result.epoch, **result.summary()}
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
