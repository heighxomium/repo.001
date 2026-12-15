"""Support tooling: the Python producers/validators, the Supabase backend sources and the
API fixtures this repository keeps beside the app rather than inside it.

A package (not a bare directory) so that every entry point is a module path —
`python3 -m support.scripts.validation.validate_assets` — and so a test can import
`support.scripts.security.pin_signer` without touching `sys.path` by hand.
"""
