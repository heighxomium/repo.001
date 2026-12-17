"""Offline tests for the grouped delivery probes: endpoint classification and the live sweep.

Both subcommands are judged by what a real run would report, so the refusals (a 200, a missing
`no-store`, an unapproved account, an inactive generation) have to come out as failures here.
"""

from __future__ import annotations

import contextlib
import hashlib
import io
import json
import os
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from support.scripts.probes import delivery_probe_live as probe_live
from support.scripts.probes import delivery_probes as probe


def _answer(status: int, cache: str = "no-store, private", body: bytes = b"{}") -> probe.Answer:
    return probe.Answer(status=status, cache_control=cache, body=body)


class ClassificationTests(unittest.TestCase):
    def test_a_refusal_with_no_store_passes(self) -> None:
        for status in (401, 403, 404, 405):
            with self.subTest(status=status):
                self.assertEqual(probe.check("case", _answer(status), allowed=(401, 403, 404, 405)), [])

    def test_a_missing_no_store_fails_even_when_the_status_is_right(self) -> None:
        problems = probe.check("case", _answer(401, cache="public, max-age=60"), allowed=(401,))
        self.assertEqual(len(problems), 1)
        self.assertIn("no-store", problems[0])

    def test_an_empty_cache_control_fails(self) -> None:
        self.assertTrue(probe.check("case", _answer(401, cache=""), allowed=(401,)))

    def test_a_success_is_not_accepted_where_a_refusal_is_required(self) -> None:
        problems = probe.check("case", _answer(200), allowed=(401,))
        self.assertEqual(len(problems), 1)
        self.assertIn("HTTP 200", problems[0])

    def test_no_store_is_matched_case_insensitively(self) -> None:
        self.assertEqual(probe.check("case", _answer(401, cache="NO-STORE"), allowed=(401,)), [])

    def test_nearing_cache_directives_do_not_count_as_no_store(self) -> None:
        # A proxy directive that merely mentions the substring must not satisfy the check.
        self.assertTrue(probe.check("case", _answer(401, cache="no-store-not") , allowed=(401,)))
        # ... except that the contract header is exactly "no-store, private", which does pass.
        self.assertEqual(probe.check("case", _answer(401, cache="no-store, private"), allowed=(401,)), [])


class BodyClassificationTests(unittest.TestCase):
    def test_the_body_is_classified_never_echoed(self) -> None:
        secret = b'{"error":"access_revoked","detail":"user 1409ff03 secret value"}'
        # The classified form names the discriminator keys only: no value from the body leaks.
        self.assertEqual(_answer(403, body=secret).classified(), "json{error}")
        self.assertNotIn("1409ff03", _answer(403, body=secret).classified())

    def test_non_json_and_json_shapes_are_described_safely(self) -> None:
        self.assertEqual(_answer(500, body=b"<html>oops</html>").classified(), "non-json")
        self.assertEqual(_answer(200, body=b"[]").classified(), "json[]")
        self.assertEqual(_answer(200, body=b'{"a":1}').classified(), "json{}")

    def test_is_refusal_covers_client_errors_only(self) -> None:
        self.assertTrue(all(probe.is_refusal(status) for status in (400, 401, 403, 404, 429)))
        self.assertFalse(any(probe.is_refusal(status) for status in (200, 201, 204, 500, 503)))


class CredentialShapeTests(unittest.TestCase):
    def test_only_a_publishable_key_is_accepted(self) -> None:
        self.assertTrue(probe.PUBLISHABLE_PATTERN.fullmatch("sb_publishable_SEwCGgolyYpFoS_jZmzsQw_mS2SH53K"))
        self.assertTrue(probe.PUBLISHABLE_PATTERN.fullmatch("sb_anon_abcdefgh12345"))
        # A service key must never be accepted: it would make the probe exercise the wrong path.
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch("sb_secret_abcdefgh12345"))
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch(""))
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch("eyJhbGciOiJIUzI1NiJ9.e30.x"))


GENERATION = "g-" + "a" * 32
HEROES = b'{"heroes":[]}'
ITEMS = b'{"items":[]}'
ENTRIES = [
    {"path": "catalog/heroes.json", "size": len(HEROES), "sha256": hashlib.sha256(HEROES).hexdigest()},
    {"path": "catalog/items.json", "size": len(ITEMS), "sha256": hashlib.sha256(ITEMS).hexdigest()},
]
MANIFEST = {"schema_version": 1, "generation": GENERATION, "files": ENTRIES}


def canonical(document):
    return json.dumps(document, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode()


class FakeService:
    """A stand-in for the deployed function plus Auth, keyed by request path."""

    def __init__(self, manifest=None, files=None, access=None, token="token-ok", refusals=None):
        self.manifest = canonical(manifest or MANIFEST)
        self.files = files if files is not None else {
            f"/file/{GENERATION}/catalog/heroes.json": HEROES,
            f"/file/{GENERATION}/catalog/items.json": ITEMS,
        }
        self.access = access if access is not None else {
            "schema_version": 1, "generation": GENERATION, "epoch": 1,
        }
        self.token = token
        self.refusals = refusals or {}
        self.calls = []
        self.token_requests = []
        self.user_requests = []

    def open(self, request, timeout):
        url = request.full_url
        headers = {key.lower(): value for key, value in request.header_items()}
        path = url.split("/functions/v1/dataset-delivery", 1)[-1] if "/dataset-delivery" in url else url
        self.calls.append((path, headers.get("authorization")))

        if url.endswith("/auth/v1/user"):
            # The same question the function asks of Auth; by default this session is good.
            self.user_requests.append(headers.get("authorization"))
            return Response(200, json.dumps({"id": "1409ff03-14fe-4be5-be44-ed71febe95ec"}).encode())
        if "/auth/v1/token" in url:
            self.token_requests.append((request.get_method(), request.data))
            return Response(200, json.dumps({"access_token": self.token}).encode())

        if not headers.get("authorization"):
            return Response(401, b"", cache_control="no-store")
        if path in self.refusals:
            return Response(self.refusals[path], b"", cache_control="no-store")
        if path == "/access":
            return Response(200, json.dumps(self.access).encode(), cache_control="no-store")
        if path == "/manifest":
            return Response(200, self.manifest, cache_control="no-store")
        if path in self.files:
            return Response(200, self.files[path], cache_control="no-store",
                            extra={"X-Dataset-Generation": GENERATION})
        return Response(404, b"", cache_control="no-store")


class Response:
    def __init__(self, status, body, cache_control="no-store", extra=None):
        self.status = status
        self._body = body
        self.headers = {"Cache-Control": cache_control}
        self.headers.update(extra or {})

    def read(self, limit):
        return self._body[:limit]

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False


class Opener:
    def __init__(self, service):
        self.service = service

    def open(self, request, timeout):
        return self.service.open(request, timeout)


class LiveSweepTests(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.source = Path(self.temp.name)
        (self.source / "catalog").mkdir()
        (self.source / "catalog" / "heroes.json").write_bytes(HEROES)
        (self.source / "catalog" / "items.json").write_bytes(ITEMS)
        self.config = probe.Config(
            origin="https://project.supabase.co",
            function_key="sb_publishable_test",
            approved_email="approved@example.test",
            approved_password="secret",
            unapproved_email="",
            unapproved_password="",
            source=self.source,
            generation=GENERATION,
        )

    def _run(self, service, config=None):
        with patch.object(probe_live, "build_opener", return_value=Opener(service)):
            probe.run_live(config or self.config, "token-ok")

    def test_a_faithful_deployment_passes(self):
        service = FakeService()
        self._run(service)
        # Each listed file was fetched with the caller's own session, never a service key.
        fetched = {path for path, authorization in service.calls
                   if path.startswith(f"/file/{GENERATION}/catalog/") and authorization == "Bearer token-ok"}
        self.assertEqual(fetched, {f"/file/{GENERATION}/catalog/heroes.json",
                                   f"/file/{GENERATION}/catalog/items.json"})
        self.assertNotIn("apikey", {authorization for _, authorization in service.calls})

    def test_signing_in_posts_the_credentials(self):
        # A GET to the token endpoint carries no body, so sign-in would fail at the real service
        # while every offline assertion about paths still passed.
        service = FakeService()
        with patch.object(probe_live, "build_opener", return_value=Opener(service)):
            probe.sign_in(self.config, "approved@example.test", "secret", "Approved user")
        self.assertEqual(len(service.token_requests), 1)
        method, body = service.token_requests[0]
        self.assertEqual(method, "POST")
        self.assertEqual(json.loads(body), {"email": "approved@example.test", "password": "secret"})

    def test_a_generation_that_is_not_the_published_one_fails(self):
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(FakeService(access={"schema_version": 1, "generation": "g-" + "b" * 32, "epoch": 2}))
        self.assertIn("not the one this run published", str(caught.exception))

    def test_an_unseeded_deployment_fails_rather_than_passing_vacuously(self):
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(FakeService(access={"schema_version": 1, "deployment": "unseeded"}))
        self.assertIn("did not report a live generation", str(caught.exception))

    def test_a_file_whose_bytes_differ_from_the_manifest_fails(self):
        service = FakeService(files={
            f"/file/{GENERATION}/catalog/heroes.json": b'{"heroes":{}}',
            f"/file/{GENERATION}/catalog/items.json": ITEMS,
        })
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(service)
        self.assertIn("do not match the manifest digest", str(caught.exception))

    def test_a_served_file_that_differs_from_the_checked_in_copy_fails(self):
        # Digest and size agree with the manifest, but the checked-in file is what gets reviewed.
        altered = b'{"heroes":[0]}'
        service = FakeService(
            manifest={"schema_version": 1, "generation": GENERATION, "files": [
                {"path": "catalog/heroes.json", "size": len(altered), "sha256": hashlib.sha256(altered).hexdigest()},
                ENTRIES[1],
            ]},
            files={f"/file/{GENERATION}/catalog/heroes.json": altered,
                   f"/file/{GENERATION}/catalog/items.json": ITEMS},
        )
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(service)
        self.assertIn("byte-identical", str(caught.exception))

    def test_a_reformatted_manifest_is_accepted(self):
        # The endpoint re-serialises the manifest, so indentation and key order carry no meaning.
        # What matters is that the content is a valid manifest for the active generation.
        service = FakeService()
        service.manifest = json.dumps(MANIFEST, indent=2).encode()
        self._run(service)

    def test_a_cacheable_answer_fails(self):
        class Cacheable(FakeService):
            def open(self, request, timeout):
                response = super().open(request, timeout)
                response.headers["Cache-Control"] = "public, max-age=600"
                return response

        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(Cacheable())
        self.assertIn("cacheable", str(caught.exception))

    def test_an_inactive_generation_must_be_refused(self):
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(FakeService(refusals={f"/file/{'g-' + '0' * 32}/heroes/build.json": 200}))
        self.assertIn("inactive generation", str(caught.exception))

    def test_an_unsigned_request_must_be_refused(self):
        class Permissive(FakeService):
            def open(self, request, timeout):
                if not request.get_header("Authorization"):
                    return Response(200, b"{}")
                return super().open(request, timeout)

        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(Permissive())
        self.assertIn("unsigned request", str(caught.exception))

    def test_an_unapproved_account_must_be_refused(self):
        config = probe.Config(**{**self.config.__dict__, "unapproved_email": "other@example.test",
                                "unapproved_password": "secret"})
        with self.assertRaises(probe.LiveTestFailure) as caught:
            self._run(FakeService(), config=config)
        # The fake answers /access for anyone holding a token; the sweep must notice.
        self.assertIn("unapproved account", str(caught.exception))

    def test_missing_configuration_is_reported_not_guessed(self):
        with patch.dict(os.environ, {}, clear=True), self.assertRaises(probe.LiveTestFailure) as caught:
            probe.Config.from_env()
        self.assertIn("SUPABASE_PUBLISHABLE_KEY", str(caught.exception))

    def test_the_shared_test_password_configures_both_accounts(self):
        environment = {
            "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
            "TEST_APPROVED_EMAIL": "approved@example.test",
            "TEST_UNAPPROVED_EMAIL": "other@example.test",
            "TEST_PASSWORD": "shared-secret",
        }
        with patch.dict(os.environ, environment, clear=True):
            config = probe.Config.from_env()
        self.assertTrue(config.accounts)
        self.assertTrue(config.unapproved)
        self.assertEqual(config.approved_password, "shared-secret")

    def test_a_per_account_password_wins_over_the_shared_one(self):
        environment = {
            "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
            "TEST_APPROVED_EMAIL": "approved@example.test",
            "TEST_APPROVED_PASSWORD": "specific",
            "TEST_PASSWORD": "shared-secret",
        }
        with patch.dict(os.environ, environment, clear=True):
            self.assertEqual(probe.Config.from_env().approved_password, "specific")

    def test_the_origin_defaults_like_the_publisher_but_the_key_never_does(self):
        with patch.dict(os.environ, {"SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test"}, clear=True):
            self.assertEqual(probe.Config.from_env().origin, probe.DEFAULT_ORIGIN)
        with patch.dict(os.environ, {"SUPABASE_URL": ""}, clear=True), \
                self.assertRaises(probe.LiveTestFailure):
            probe.Config.from_env()

    def test_a_missing_account_skips_by_default_and_fails_when_required(self):
        """P2.09: the publish workflow must not accept "no account" as a green sweep."""
        with patch.dict(os.environ, {"SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test"}, clear=True):
            self.assertEqual(probe.live_probe(), 0)
        with patch.dict(os.environ, {"SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
                                     "LIVE_SWEEP_STRICT": "1"}, clear=True), \
                contextlib.redirect_stderr(io.StringIO()) as err:
            self.assertEqual(probe.live_probe(), 1)
        self.assertIn("requires the authenticated delivery sweep", err.getvalue())

    def test_a_strict_sweep_refuses_to_skip_the_unapproved_denial(self):
        environment = {
            "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
            "TEST_APPROVED_EMAIL": "approved@example.test",
            "TEST_PASSWORD": "secret",
            "LIVE_SWEEP_STRICT": "1",
        }
        with patch.dict(os.environ, environment, clear=True), \
                patch.object(probe, "sign_in", side_effect=AssertionError("no network expected")), \
                contextlib.redirect_stderr(io.StringIO()) as err:
            self.assertEqual(probe.live_probe(), 1)
        self.assertIn("unapproved-account denial check", err.getvalue())

    def test_the_refusal_line_names_only_checks_that_ran(self):
        """A PASS here used to cover the unapproved denial even when it was never tested."""
        service = FakeService()
        with patch.object(probe_live, "build_opener", return_value=Opener(service)), \
                contextlib.redirect_stdout(io.StringIO()) as out:
            probe.run_live(self.config, "token-ok")
        text = out.getvalue()
        self.assertIn("PASS refusals: an inactive generation and unsigned callers were denied", text)
        self.assertIn("SKIP refusals: no unapproved test account is configured", text)
        self.assertNotIn("PASS refusals: the unapproved account was denied", text)

    def test_a_plain_http_origin_is_refused(self):
        with patch.dict(os.environ, {"SUPABASE_URL": "http://project.supabase.co",
                                     "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test"}), \
                self.assertRaises(probe.LiveTestFailure) as caught:
            probe.Config.from_env()
        self.assertIn("HTTPS project origin", str(caught.exception))

    def test_without_credentials_the_sweep_skips_instead_of_claiming_a_pass(self):
        with patch.dict(os.environ, {"SUPABASE_URL": "https://project.supabase.co",
                                     "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test"}, clear=True):
            import io
            buffer = io.StringIO()
            with patch("sys.stdout", buffer):
                self.assertEqual(probe.live_probe(), 0)
        self.assertIn("SKIP account checks", buffer.getvalue())


def _refusing(service, document):
    """Answer 503 with `document` for the refusal paths, then defer to the fake."""
    original = service.open

    def open(request, timeout):
        frames = original(request, timeout)
        if frames.status == 503:
            return Response(503, json.dumps(document).encode())
        return frames

    return open


class HeaderRobustnessTests(unittest.TestCase):
    """Header names are case-insensitive; a plain dict lookup is a coin flip, not a check."""

    def _config(self):
        return probe.Config(
            origin="https://project.supabase.co", function_key="sb_publishable_test",
            approved_email="approved@example.test", approved_password="secret",
            unapproved_email="", unapproved_password="",
            source=Path("support/scripts/testdata/private-dataset/fixtures"), generation=GENERATION,
        )

    def _source_with(self, files):
        """A tree whose files are exactly the bytes the fake serves, so byte identity holds."""
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        for name, payload in files.items():
            # Keys look like /file/<generation>/<path>.
            relative = name.split(f"/file/{GENERATION}/", 1)[1]
            target = root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(payload)
        return root

    def test_a_re_cased_header_is_found(self):
        self.assertEqual(probe.header({"x-dataset-generation": "g-abc"}, "X-Dataset-Generation"), "g-abc")
        self.assertEqual(probe.header({"CACHE-CONTROL": "no-store, private"}, "Cache-Control"), "no-store, private")

    def test_a_missing_header_is_none(self):
        self.assertIsNone(probe.header({"etag": "x"}, "X-Dataset-Generation"))

    def test_a_re_cased_generation_header_still_passes(self):
        # A CDN may re-case header names; that must not be reported as a different generation.
        class ReCased(FakeService):
            def open(self, request, timeout):
                response = super().open(request, timeout)
                if "x-dataset-generation" in response.headers:
                    response.headers["x-dataset-generation"] = response.headers.pop("X-Dataset-Generation")
                return response

        service = ReCased()
        source = self._source_with(service.files)
        with patch.object(probe_live, "build_opener", return_value=Opener(service)):
            probe.run_live(probe.Config(**{**self._config().__dict__, "source": source}), "token-ok")

    def test_an_absent_header_names_the_headers_that_did_arrive(self):
        class NoGenerationHeader(FakeService):
            def open(self, request, timeout):
                response = super().open(request, timeout)
                response.headers.pop("X-Dataset-Generation", None)
                return response

        config = probe.Config(
            origin="https://project.supabase.co", function_key="sb_publishable_test",
            approved_email="approved@example.test", approved_password="secret",
            unapproved_email="", unapproved_password="",
            source=Path("support/scripts/testdata/private-dataset/fixtures"), generation=GENERATION,
        )
        with patch.object(probe_live, "build_opener", return_value=Opener(NoGenerationHeader())), \
                self.assertRaises(probe.LiveTestFailure) as caught:
            probe.run_live(config, "token-ok")
        self.assertIn("did not report its generation", str(caught.exception))
        # It names what did arrive, so an absent header is distinguishable from a re-cased one.
        self.assertIn("response headers:", str(caught.exception))


class StatusDescriptionTests(unittest.TestCase):
    """A 503 must say which check failed; that is the whole point of the reason code."""

    def test_a_reason_is_surfaced(self):
        body = json.dumps({"status": "unavailable", "reason": "approval"}).encode()
        self.assertEqual(probe.describe(503, body), "HTTP 503 (unavailable: approval)")

    def test_an_upstream_status_is_included_when_present(self):
        body = json.dumps({"status": "unavailable", "reason": "verification", "upstream": 500}).encode()
        self.assertEqual(probe.describe(503, body), "HTTP 503 (unavailable: verification, auth answered 500)")

    def test_a_plain_error_has_no_parenthetical(self):
        self.assertEqual(probe.describe(401, b'{"status":"unauthorized"}'), "HTTP 401 (unauthorized)")

    def test_a_non_json_body_still_reports_the_status(self):
        self.assertEqual(probe.describe(502, b"<html>"), "HTTP 502")

    def test_the_failure_message_carries_the_reason(self):
        config = probe.Config(
            origin="https://project.supabase.co", function_key="sb_publishable_test",
            approved_email="approved@example.test", approved_password="secret",
            unapproved_email="", unapproved_password="",
            source=Path("support/scripts/testdata/private-dataset/fixtures"), generation=GENERATION,
        )
        # The function's own 503 for an approval-stage failure, exactly as deployed.
        service = FakeService(refusals={"/access": 503})
        service.open = _refusing(service, {"status": "unavailable", "reason": "approval"})
        with patch.object(probe_live, "build_opener", return_value=Opener(service)), \
                self.assertRaises(probe.LiveTestFailure) as caught:
            probe.run_live(config, "token-ok")
        self.assertIn("unavailable: approval", str(caught.exception))


class VerificationHintTests(unittest.TestCase):
    """`verification` is ambiguous from outside; the sweep must say which credential failed."""

    def _config(self):
        return probe.Config(
            origin="https://project.supabase.co", function_key="sb_publishable_test",
            approved_email="approved@example.test", approved_password="secret",
            unapproved_email="", unapproved_password="",
            source=Path("support/scripts/testdata/private-dataset/fixtures"), generation=GENERATION,
        )

    def test_a_valid_session_points_at_the_functions_own_credential(self):
        service = FakeService(refusals={"/access": 503})
        service.open = _refusing(service, {"status": "unavailable", "reason": "verification"})
        # Auth accepts /auth/v1/user with this token, so only the function's credential is bad.
        with patch.object(probe_live, "build_opener", return_value=Opener(service)), \
                self.assertRaises(probe.LiveTestFailure) as caught:
            probe.run_live(self._config(), "token-ok")
        self.assertIn("unavailable: verification", str(caught.exception))
        self.assertIn("function's own Supabase credential", str(caught.exception))

    def test_an_invalid_session_points_at_the_sign_in(self):
        class RejectingUser(FakeService):
            def open(self, request, timeout):
                if request.full_url.endswith("/auth/v1/user"):
                    return Response(401, b'{"message":"bad token"}')
                return super().open(request, timeout)

        service = RejectingUser(refusals={"/access": 503})
        service.open = _refusing(service, {"status": "unavailable", "reason": "verification"})
        with patch.object(probe_live, "build_opener", return_value=Opener(service)), \
                self.assertRaises(probe.LiveTestFailure) as caught:
            probe.run_live(self._config(), "token-ok")
        self.assertIn("sign-in did not produce a usable token", str(caught.exception))


class ManifestRuleTests(unittest.TestCase):
    """The sweep re-implements the manifest rules, so they are checked against the contract's."""

    def test_the_sweep_does_not_require_the_canonical_byte_form(self):
        # Deliberately not asserted: byte identity. The stored digest covers the canonical bytes,
        # but the endpoint serves a re-encoding, and the app verifies content. Asserting bytes
        # here failed a correct deployment (run 48986698865).
        self.assertFalse(hasattr(probe, "canonical"))

    def test_the_contract_validator_agrees_with_the_sweep(self):
        from support.scripts.delivery import private_dataset_contract as contract

        contract.validate_manifest(MANIFEST, expected_generation=GENERATION)
        self.assertEqual(probe.validate_manifest(MANIFEST, GENERATION), contract.validate_manifest(MANIFEST))

    def test_the_sweep_rejects_what_the_contract_rejects(self):
        from support.scripts.delivery import private_dataset_contract as contract

        for broken in (
            {**MANIFEST, "generation": "g-" + "c" * 32},
            {**MANIFEST, "files": list(reversed(ENTRIES))},
            {**MANIFEST, "files": [ENTRIES[0], ENTRIES[0]]},
            {**MANIFEST, "files": [{**ENTRIES[0], "size": 0}]},
            {**MANIFEST, "files": [{**ENTRIES[0], "path": "../escape.json"}]},
            {**MANIFEST, "schema_version": 2},
            {**MANIFEST, "extra": True},
        ):
            with self.assertRaises(contract.ContractError):
                contract.validate_manifest(broken, expected_generation=GENERATION)
            with self.assertRaises(probe.LiveTestFailure):
                probe.validate_manifest(broken, GENERATION)

if __name__ == "__main__":
    unittest.main()
