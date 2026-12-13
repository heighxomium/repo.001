#!/usr/bin/env python3
"""Publish one private dataset generation (docs/temp/temp.rep.1212.md#archive-private-dataset-contract §7).

    # validate only: prints the generation, count, bytes and manifest digest; uploads nothing
    python3 -m scripts.delivery.publish_private_dataset --source app/src/main/assets --dry-run

    # publish: stage, read back every byte, commit, then activate with a CAS on the epoch
    python3 -m scripts.delivery.publish_private_dataset --source app/src/main/assets \\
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

from scripts.delivery import private_dataset_contract as contract
from scripts.delivery import private_dataset_publish as publish
from scripts.validation import validate_assets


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
    parser.add_argument(
        "--inspect",
        action="store_true",
        help="read the active generation epoch and pointer, writing nothing (needs credentials)",
    )
    args = parser.parse_args(argv)

    if sum(bool(flag) for flag in (args.confirm_publish, args.dry_run, args.inspect)) > 1:
        parser.error("Choose one of --dry-run, --inspect or --confirm-publish.")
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
        if args.confirm_publish or args.inspect:
            print(f"FAIL: {error}", file=sys.stderr)
            return 1
    if args.inspect:
        # Read-only: the operator needs the current epoch to pass --expected-epoch, and guessing it
        # (or omitting the CAS) is how a publish overwrites a generation someone else activated.
        assert publisher is not None
        try:
            epoch = publisher.current_epoch()
        except publish.PublishError as error:
            print(f"FAIL: {error}", file=sys.stderr)
            return 1
        print(json.dumps({"active_epoch": epoch, "expected_paths": len(expected)}, indent=2))
        return 0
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
    # `Result.summary` is a field holding the plan's counts; calling it raised TypeError, so a
    # successful dry run printed no summary at all and exited 1 (the CLI's failure path never
    # returned, so its own tests -- which never went through main() -- did not catch it).
    summary = {
        "activated": result.activated,
        "dry_run": result.dry_run,
        "epoch": result.epoch,
        **result.summary,
    }
    # A stable, machine-readable line so a workflow can show the result without parsing prose.
    print("PUBLISH_SUMMARY " + json.dumps(summary, sort_keys=True))
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
