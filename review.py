"""Run the repository's local scanner + agent-skill pre-PR review workflow."""

from scripts.ci.review import main

if __name__ == "__main__":
    raise SystemExit(main())
