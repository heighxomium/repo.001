"""Operational Python packages for this repository.

Every module here is a script with one job, and the job is a step in a pipeline: the dataset
refresh (``release.yml`` → ``assets``) and the app pipeline (``ci`` → ``build`` → ``release``)
run them in order, one process each. ``python3 -m support.scripts.datasets.build_hero_rankings`` is how
a step invokes it; the module's ``run()`` is how a test invokes it. There is no command line
above them — no subcommand table, no flag parser — so a step and a test cannot disagree about
what a script does.

A script reads what its environment tells it (credentials, ``PROBE``, ``PUBLISH_MODE``) and
otherwise owns its own defaults. Run one bare to do its whole job; import it to compose a
different order. The groups are ``datasets`` (producers), ``delivery`` (private dataset
publishing, deployment and the public mirror), ``validation``, ``security``, ``ci``, ``probes``
(live checks against deployed services) and ``legacy`` (retained historical utilities).

Unit tests live in ``scripts.tests``: ``python3 -m unittest discover -s scripts/tests``.
"""
