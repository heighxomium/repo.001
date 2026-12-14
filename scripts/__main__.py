"""The one command line for ``scripts/``: ``python3 -m scripts <command> [options]``.

Every module in this repository is a library: import it, call a function, get an exit code back.
This file is the only place that reads ``sys.argv``, prints usage, defines a flag or decides what a
missing value means. There is therefore exactly one place to look for "what can I run" and exactly
one place to change when a flag moves.

Why one dispatcher instead of a CLI per module:

- A module used three ways — by a workflow, by a person debugging a stage, and by the unit tests —
  had three ways to construct the same call, and only the tests exercised a per-module parser, so a
  flag could drift from a workflow without failing anything.
- A module that owns an argument parser cannot be imported for one function without its author
  wondering which of the two APIs is the real one.
- Importing a parser-building module at parse time also ran whatever that module does on import.
  Nothing here imports a command module until the command runs: ``--help`` is cheap and cannot have
  side effects.
- ``scripts/tests/test_script_layout.py`` enforces the rule: no ``__main__`` block and no
  ``argparse`` anywhere under ``scripts/`` except this file.

Conventions shared by every command: exit 0 success, 1 a check failed, 2 the command could not run
(missing credentials, tool or input) — including a library's own precondition, which raises
``ValueError`` and is reported as ``error: ...`` without a traceback. Nothing prints a secret, and
nothing prompts.
"""
from __future__ import annotations

import argparse
import importlib
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# Choices live here because this is the file that has to reject a wrong value. They are asserted
# against the modules that define them by `test_script_layout`, so they cannot drift silently.
ACADEMY_STAGES = ("reference", "equipment", "buildpath", "heroes", "audit")
ENRICHMENT_STAGES = ("detail", "matchups", "trends", "audit", "all")
IMAGE_STAGES = ("all", "skills", "spells", "talents", "emblems", "equipment", "items")
CHECK_IDS = ("diff", "ruff", "gitleaks", "actionlint", "semgrep", "python-tests", "assets", "node-tests")
STORAGE_PROBES = ("publisher", "staging", "access")
DELIVERY_PROBES = ("endpoint", "live")


def _call(module_path: str, function: str, **values) -> int:
    """Import the command's module only when it runs, and drop the values it should default."""
    module = importlib.import_module(module_path)
    return getattr(module, function)(**{name: value for name, value in values.items() if value is not None})


def _seconds(value: str) -> int:
    """Whole seconds, bounded: a timeout of 0 or of a day is a typo, not a policy."""
    try:
        seconds = int(value)
    except ValueError:
        raise argparse.ArgumentTypeError("Expected positive whole seconds.") from None
    if not 1 <= seconds <= 86_400:
        raise argparse.ArgumentTypeError("Timeout must be between 1 and 86400 seconds.")
    return seconds


def _hero_ids(value: str) -> tuple[int, ...]:
    try:
        ids = tuple(int(part) for part in value.replace(",", " ").split())
    except ValueError:
        raise argparse.ArgumentTypeError(f"not a list of hero ids: {value}") from None
    if not ids or any(hero <= 0 for hero in ids):
        raise argparse.ArgumentTypeError("hero ids must be positive integers")
    if len(set(ids)) != len(ids):
        raise argparse.ArgumentTypeError("hero ids must be unique")
    return ids


# --- command builders -----------------------------------------------------------------------
#
# One function per command. Each declares its flags and a handler; nothing is imported here.


def _add_validate_assets(subparsers) -> None:
    parser = subparsers.add_parser(
        "validate-assets",
        help="validate bundled JSON assets, portraits and the download manifest",
        description="Join every sidecar by id the way the app does, then check the whole tree.",
    )
    parser.add_argument("--assets-dir", type=Path, help="asset directory to validate (default: bundled app assets)")
    parser.add_argument("--strings-xml", type=Path, help="string resources holding the provider credit")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.validation.validate_assets", "validate",
        assets_dir=args.assets_dir, strings_xml=args.strings_xml,
    ))


def _producer(subparsers, name: str, stages: tuple[str, ...], *, default_stage: str | None,
              help_text: str, description: str) -> argparse.ArgumentParser:
    parser = subparsers.add_parser(name, help=help_text, description=description,
                                   formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--stage", choices=stages, required=default_stage is None,
                        default=default_stage, help="which stage to run")
    parser.add_argument("--fetch", action="store_true", help="fetch from the documented Rone hosts")
    parser.add_argument("--input-dir", type=Path,
                        help="read captured responses from this directory instead of the network")
    parser.add_argument("--dry-run", action="store_true", help="report what would change without writing")
    return parser


def _add_build_hero_rankings(subparsers) -> None:
    parser = subparsers.add_parser("build-hero-rankings", help="build the all-ranks / 7-day ranking asset",
                                   description="Build the ranking asset from a captured response or a live fetch.")
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--input-json", type=Path,
                        help="raw API response, compact jq projection, or an array of paginated responses")
    source.add_argument("--fetch", action="store_true", help="fetch the all-ranks / 7-day Rone API slice")
    parser.add_argument("--api-base", help="documented Rone HTTPS host (default: the primary host)")
    parser.add_argument("--roster", type=Path, help="heroes.json roster (default: bundled app roster)")
    parser.add_argument("--output", type=Path, help="output JSON path (default: app assets/heroes/ranking.json)")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.build_hero_rankings", "run",
        input_json=args.input_json, fetch=args.fetch, api_base=args.api_base,
        roster=args.roster, output=args.output,
    ))


def _add_build_hero_enrichment(subparsers) -> None:
    parser = _producer(subparsers, "build-hero-enrichment", ENRICHMENT_STAGES, default_stage=None,
                       help_text="enrich hero sidecars from the Rone Heroes API",
                       description="Enrich the bundled hero sidecars (stats, skills, build, synergies, lore, academy).")
    parser.add_argument("--api-base", help="documented Rone HTTPS host (default: the primary host)")
    parser.add_argument("--assets-dir", type=Path, help="asset directory to read and write (default: bundled)")
    parser.add_argument("--roster", type=Path, help="heroes.json roster (default: <assets-dir>/catalog/heroes.json)")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.build_hero_enrichment", "run",
        stage=args.stage, fetch=args.fetch, input_dir=args.input_dir, api_base=args.api_base,
        assets_dir=args.assets_dir, roster=args.roster, dry_run=args.dry_run,
    ))


def _add_build_academy_assets(subparsers) -> None:
    parser = _producer(subparsers, "build-academy-assets", ACADEMY_STAGES, default_stage=None,
                       help_text="build the Academy reference datasets",
                       description="Build the Academy datasets (reference, equipment, build-path, heroes, audit).")
    parser.add_argument("--api-base", help="documented Rone HTTPS host (default: the primary host)")
    parser.add_argument("--assets-dir", type=Path, help="asset directory to read and write (default: bundled)")
    parser.add_argument("--roster", type=Path, help="heroes.json roster (default: <assets-dir>/catalog/heroes.json)")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.build_academy_assets", "run",
        stage=args.stage, fetch=args.fetch, input_dir=args.input_dir, api_base=args.api_base,
        assets_dir=args.assets_dir, roster=args.roster, dry_run=args.dry_run,
    ))


def _add_build_image_assets(subparsers) -> None:
    parser = _producer(subparsers, "build-image-assets", IMAGE_STAGES, default_stage="all",
                       help_text="build the bundled image datasets from API icon URLs",
                       description="Fetch icon art into bundled WebP files and write the build-only manifest.")
    parser.add_argument("--assets-dir", type=Path, help="bundled assets directory")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.build_image_assets", "run",
        stage=args.stage, fetch=args.fetch, input_dir=args.input_dir,
        assets_dir=args.assets_dir, dry_run=args.dry_run,
    ))


def _add_fetch_api_testdata(subparsers) -> None:
    parser = subparsers.add_parser("fetch-api-testdata", help="crawl the documented API surface into test/",
                                   description="Fetch the documented Rone Arena API surface into test/ for study.")
    parser.add_argument("--out", help="output root, relative to the repository root (default: test)")
    parser.add_argument("--heroes", type=_hero_ids, help="comma-separated hero ids (default: the study set)")
    parser.add_argument("--only", choices=("roster", "heroes", "academy"),
                        help="fetch a single section (default: all)")
    verbosity = parser.add_mutually_exclusive_group()
    verbosity.add_argument("-v", "--verbose", action="store_true",
                           help="debug logging: adds the absolute path of every file written")
    verbosity.add_argument("-q", "--quiet", action="store_true", help="warnings and errors only")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.fetch_api_testdata", "run",
        out=args.out, heroes=args.heroes, only=args.only, verbose=args.verbose, quiet=args.quiet,
    ))


def _add_sync_attribution(subparsers) -> None:
    parser = subparsers.add_parser("sync-attribution", help="rewrite the provider credit to the required sentence",
                                   description="Rewrite the provider credit baked into generated assets.")
    parser.add_argument("--assets-dir", type=Path, help="asset directory to scan (default: bundled assets)")
    parser.add_argument("--dry-run", action="store_true", help="report what would change without writing")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.datasets.sync_attribution", "run", assets_dir=args.assets_dir, dry_run=args.dry_run,
    ))


def _add_ci_summary(subparsers) -> None:
    parser = subparsers.add_parser("ci-summary", help="render the ci job's diagnostics as a job summary",
                                   description="Render the ci job's diagnostics as a GitHub Actions job summary.")
    parser.add_argument("--repo-root", type=Path, help="repository root (default: this checkout)")
    parser.add_argument("--output", type=Path,
                        help="write the markdown here instead of stdout (CI appends to $GITHUB_STEP_SUMMARY)")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.ci.ci_summary", "run", repo_root=args.repo_root, output=args.output,
    ))


def _add_review(subparsers) -> None:
    parser = subparsers.add_parser("review", help="run the local pre-PR review",
                                   description="Local scanner + Drafnir review workflow; never executes fetched "
                                               "skill scripts.",
                                   formatter_class=argparse.RawDescriptionHelpFormatter, allow_abbrev=False)
    parser.add_argument("--version", action="version", version="review 3")
    parser.add_argument("--base", help="explicit local base revision (required for reviews); never auto-fetched")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--list-checks", action="store_true", help="list check IDs without executing anything")
    mode.add_argument("--check-tools", action="store_true", help="check selected scanner versions and runtimes only")
    mode.add_argument("--add-source", metavar="URL", help="install Drafnir and register a pinned skill source")
    mode.add_argument("--list-skills", action="store_true", help="list skills from sources saved by Drafnir")
    mode.add_argument("--get-skill", metavar="NAME", help="install/use Drafnir to fetch a pinned external skill")
    mode.add_argument("--dry-run", action="store_true", help="plan checks without executing or fetching")
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument("--only", action="append", metavar="IDS",
                           help="comma-separated check IDs; repeatable (" + ", ".join(CHECK_IDS) + ")")
    selection.add_argument("--skip", action="append", metavar="IDS", help="explicitly skip checks; repeatable")
    parser.add_argument("--timeout", type=_seconds, default=300, help="per-check seconds (default 300)")
    parser.add_argument("--check-timeout", action="append", default=[], metavar="ID=SECONDS",
                        help="override timeout for a check or drafnir; duplicate IDs rejected")
    parser.add_argument("--fail-fast", action="store_true", help="stop after a failed/unavailable check")
    parser.add_argument("--offline", action="store_true",
                        help="forbid native tool downloads and Drafnir fetching; not an OS network sandbox")
    parser.add_argument("--format", choices=("text", "json"), default="text", help="console output format")
    parser.add_argument("--output-dir", help="report directory under ignored build/ (default build/review)")
    parser.add_argument("--fetch-skill", action="store_true",
                        help="install pinned Drafnir if needed, then fetch the selected pinned skill")
    parser.add_argument("--skill-source")
    parser.add_argument("--skill-ref")
    parser.add_argument("--skill-name")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.ci.review", "run",
        base=args.base, list_checks=args.list_checks, check_tools=args.check_tools,
        add_source=args.add_source, list_skills=args.list_skills, get_skill=args.get_skill,
        dry_run=args.dry_run, only=args.only, skip=args.skip, timeout=args.timeout,
        check_timeout=args.check_timeout, fail_fast=args.fail_fast, offline=args.offline,
        format=args.format, output_dir=args.output_dir, fetch_skill=args.fetch_skill,
        skill_source=args.skill_source, skill_ref=args.skill_ref, skill_name=args.skill_name,
    ))


def _add_publish_private_dataset(subparsers) -> None:
    parser = subparsers.add_parser("publish-private-dataset",
                                   help="stage, verify, commit and activate a generation",
                                   description="Publish one private dataset generation: validate, stage, verify, "
                                               "commit, activate.",
                                   formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", type=Path, help="asset tree to publish (default: app/src/main/assets)")
    parser.add_argument("--expected-file", type=Path, help="newline-separated expected paths")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--confirm-publish", action="store_true", help="upload, commit and activate")
    mode.add_argument("--dry-run", action="store_true", help="validate and print the plan only")
    mode.add_argument("--inspect", action="store_true",
                      help="read the active generation epoch, writing nothing (needs credentials)")
    parser.add_argument("--actor", default="publisher:unknown", help="audit label (not a secret)")
    parser.add_argument("--expected-epoch", type=int, help="refuse if the active epoch differs")
    parser.add_argument("--generation", help="fixed generation id (testing only)")
    parser.add_argument("--skip-semantic-validation", action="store_true")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.delivery.private_dataset_publish", "run",
        source=args.source, expected_file=args.expected_file, confirm=args.confirm_publish,
        dry_run=args.dry_run, inspect=args.inspect, actor=args.actor,
        expected_epoch=args.expected_epoch, generation=args.generation,
        skip_semantic_validation=args.skip_semantic_validation,
    ))


def _add_deploy_private_dataset(subparsers) -> None:
    parser = subparsers.add_parser("deploy-private-dataset", help="bundle, check or print the Edge Function body",
                                   description="Bundle the Edge Function, then check it, print it or show what to "
                                               "deploy.",
                                   formatter_class=argparse.RawDescriptionHelpFormatter)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--build", action="store_true", help="write the bundle and print its path")
    mode.add_argument("--check", action="store_true", help="compare the rebuild with what is deployed (default)")
    mode.add_argument("--print", dest="print_body", action="store_true", help="write the rebuild to stdout")
    mode.add_argument("--deploy", action="store_true", help="print the body to deploy plus a summary")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.delivery.deploy_private_dataset", "run",
        build=args.build, print_body=args.print_body, deploy=args.deploy,
    ))


def _add_sync_cdn_assets(subparsers) -> None:
    parser = subparsers.add_parser("sync-cdn-assets", help="mirror validated JSON into the public CDN checkout",
                                   description="Mirror validated JSON datasets into a checkout of the public CDN repo.")
    parser.add_argument("--source", type=Path, help="source Android assets directory (default: bundled assets)")
    parser.add_argument("--target-repo", type=Path, help="checked-out public CDN repository")
    parser.add_argument("--prefix", help="relative target directory inside --target-repo")
    parser.add_argument("--dry-run", action="store_true", help="compute and log planned changes without writing")
    parser.add_argument("--print-commit-message", action="store_true",
                        help="write the sanitized public commit message to stdout")
    parser.add_argument("--verbose", action="store_true", help="enable verbose per-file logging to stderr")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.delivery.sync_cdn_assets", "run",
        source=args.source, target_repo=args.target_repo, prefix=args.prefix, dry_run=args.dry_run,
        print_commit_message=args.print_commit_message, verbose=args.verbose,
    ))


def _add_mirror_release_assets(subparsers) -> None:
    parser = subparsers.add_parser("mirror-release-assets",
                                   help="historical APK mirror (no active workflow calls it)",
                                   description="Mirror the newest release APK and its notes into the public CDN repo.")
    parser.add_argument("--source", type=Path, required=True, help="directory holding the built .apk")
    parser.add_argument("--target-repo", type=Path, required=True, help="checked-out public CDN repository")
    parser.add_argument("--version", required=True, help="release version, e.g. v.2026.1207.42.1234567890")
    parser.add_argument("--prefix", help="relative target directory inside --target-repo")
    parser.add_argument("--commit", help="commit the APK was built from")
    parser.add_argument("--published-at", help="ISO-8601 UTC timestamp, recorded verbatim")
    parser.add_argument("--dry-run", action="store_true", help="report what would change without writing")
    parser.add_argument("--verbose", action="store_true", help="enable verbose per-file logging to stderr")
    parser.set_defaults(handler=lambda args: _call(
        "scripts.legacy.mirror_release_assets", "run",
        source=args.source, target_repo=args.target_repo, version=args.version, prefix=args.prefix,
        commit=args.commit, published_at=args.published_at, dry_run=args.dry_run, verbose=args.verbose,
    ))


def _add_hardening_lanes(subparsers) -> None:
    parser = subparsers.add_parser("hardening-lanes", help="list the hardening registry or verify a release APK",
                                   description="List the release-hardening lanes and verify a signed release APK.")
    commands = parser.add_subparsers(dest="command", required=True)
    listing = commands.add_parser("list", help="print the lane registry")
    listing.add_argument("--json", action="store_true", help="emit JSON instead of a table")
    listing.set_defaults(handler=lambda args: _call("scripts.security.hardening_lanes", "list_lanes",
                                                    as_json=args.json))
    verify = commands.add_parser("verify-apk", help="verify R8 renaming and the debuggable flag")
    verify.add_argument("apk", type=Path, help="signed release APK to inspect")
    verify.add_argument("--mapping", type=Path, help="R8 mapping file (app/build/outputs/mapping/release/mapping.txt)")
    verify.add_argument("--report", type=Path, help="write a JSON report")
    verify.add_argument("--require-signer-pin", action="store_true",
                        help="require a valid EXPECTED_CERT_SHA256 build input")
    verify.add_argument("--apkanalyzer", help="path to apkanalyzer (default: PATH or $ANDROID_HOME)")
    verify.set_defaults(handler=lambda args: _call(
        "scripts.security.hardening_lanes", "verify",
        apk=args.apk, mapping=args.mapping, report=args.report,
        require_signer_pin=args.require_signer_pin, apkanalyzer=args.apkanalyzer,
    ))


def _add_probes(subparsers) -> None:
    storage = subparsers.add_parser("probe-storage", help="live Supabase Storage probes (needs credentials)",
                                    description="Live Storage probes: object permissions, publisher staging, "
                                                "account access.")
    storage.add_argument("probe", choices=STORAGE_PROBES,
                         help="publisher: object permissions; staging: the real staging path; access: account access")
    storage.set_defaults(handler=lambda args: _call("scripts.probes.storage_probes", f"{args.probe}_probe"))

    delivery = subparsers.add_parser("probe-delivery", help="live delivery probes (needs credentials)",
                                     description="Live delivery probes: the deployed function's refusal shape, and the "
                                                 "authenticated sweep.")
    delivery.add_argument("probe", choices=DELIVERY_PROBES,
                          help="endpoint: the deployed function's refusal shape; live: the authenticated sweep")
    delivery.set_defaults(handler=lambda args: _call("scripts.probes.delivery_probes", f"{args.probe}_probe"))


BUILDERS = (
    _add_validate_assets,
    _add_build_hero_rankings,
    _add_build_hero_enrichment,
    _add_build_academy_assets,
    _add_build_image_assets,
    _add_fetch_api_testdata,
    _add_sync_attribution,
    _add_ci_summary,
    _add_review,
    _add_publish_private_dataset,
    _add_deploy_private_dataset,
    _add_sync_cdn_assets,
    _add_mirror_release_assets,
    _add_hardening_lanes,
    _add_probes,
)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python3 -m scripts",
        description=__doc__,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    parser.add_argument("--version", action="version", version="scripts 1")
    subparsers = parser.add_subparsers(dest="command", metavar="<command>")
    for builder in BUILDERS:
        builder(subparsers)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    arguments = parser.parse_args(argv)
    handler = getattr(arguments, "handler", None)
    if handler is None:
        parser.print_help(sys.stderr)
        return 2
    try:
        return handler(arguments)
    except ValueError as error:
        # A library's own precondition ("choose a source", "provide --target-repo") is a usage
        # error, not a crash: one line, exit 2, no traceback.
        print(f"error: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
