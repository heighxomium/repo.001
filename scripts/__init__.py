"""Operational Python packages for this repository.

Every entry point is a module under one of these groups, run as
``python3 -m scripts.<group>.<module>``. The groups are ``datasets`` (producers),
``delivery`` (private dataset publishing, deployment and the public mirror),
``validation``, ``security``, ``ci``, ``probes`` (live checks against deployed
services) and ``legacy`` (retained historical utilities). Unit tests live in
``scripts.tests`` and are discovered with
``python3 -m unittest discover -s scripts/tests``.
"""
