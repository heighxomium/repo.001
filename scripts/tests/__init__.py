"""Test suite for the scripts/ producers, validators and CLIs.

Run from the repo root:

    python3 -m unittest discover -s scripts/tests -p 'test_*.py'

The modules import the producers as `scripts.<module>`; each file bootstraps the repo
root onto `sys.path` before that import, so the suite also runs with
`python3 -m unittest scripts.tests.test_x` and from any working directory.
"""
