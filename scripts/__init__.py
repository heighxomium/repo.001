"""Operational Python packages for this repository.

The modules here are libraries: import them, call a function, get an exit code. The single entry
point is ``python3 -m scripts <command>`` (see ``scripts/__main__.py``), which owns every flag and
imports a module only when its command runs. The groups are ``datasets`` (producers), ``delivery``
(private dataset publishing, deployment and the public mirror), ``validation``, ``security``, ``ci``,
``probes`` (live checks against deployed services) and ``legacy`` (retained historical utilities).
Unit tests live in ``scripts.tests`` and are discovered with
``python3 -m unittest discover -s scripts/tests``.
"""
