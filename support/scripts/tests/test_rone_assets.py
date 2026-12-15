#!/usr/bin/env python3
"""Offline tests for the shared Rone asset helpers.

These cover the sidecar contract the producers share: strict field validation,
deterministic atomic writes, additive per-id overlays, and the `updated` bump
that lets the app accept a regenerated generation.
"""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

if str(Path(__file__).resolve().parents[3]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from support.scripts.datasets.rone_assets import (
    RoneError,
    atomic_write_json,
    bump_updated,
    envelope_record_data,
    envelope_records,
    fraction,
    iso_utc,
    load_sidecar,
    overlay_by_id,
    positive_int,
    record_ids,
    signed_fraction,
)


class ValidatorTests(unittest.TestCase):
    def test_positive_int_rejects_bools_zero_and_strings(self) -> None:
        self.assertEqual(positive_int(7, "id"), 7)
        for value in (True, 0, -1, "7", 7.0, None):
            with self.subTest(value=value), self.assertRaisesRegex(RoneError, "positive integer"):
                positive_int(value, "id")

    def test_fraction_rejects_percentages_bools_and_non_finite(self) -> None:
        self.assertEqual(fraction(0.5, "winRate"), 0.5)
        self.assertEqual(fraction(1, "winRate"), 1.0)
        for value in (50.6, -0.1, 1.2, True, "0.5", float("nan"), float("inf")):
            with self.subTest(value=value), self.assertRaises(RoneError):
                fraction(value, "winRate")

    def test_signed_fraction_allows_negative_deltas(self) -> None:
        self.assertEqual(signed_fraction(-0.164405, "delta"), -0.164405)
        with self.assertRaisesRegex(RoneError, "finite"):
            signed_fraction(float("nan"), "delta")
        with self.assertRaisesRegex(RoneError, "numeric fraction"):
            signed_fraction("-0.1", "delta")

    def test_iso_utc_requires_a_timezone(self) -> None:
        from datetime import datetime, timezone

        self.assertEqual(iso_utc(datetime(2026, 12, 5, 21, 5, 19, tzinfo=timezone.utc)), "2026-12-05T21:05:19Z")
        with self.assertRaisesRegex(RoneError, "timezone"):
            iso_utc(datetime(2026, 12, 5, 21, 5, 19))


class EnvelopeTests(unittest.TestCase):
    """The `{code, data, message, traceID}` wrapper every Rone endpoint shares."""

    def test_returns_only_object_records(self) -> None:
        payload = {"data": {"records": [{"data": {"id": 1}}, {"data": {"id": 2}}, "junk", None]}}

        self.assertEqual([{"data": {"id": 1}}, {"data": {"id": 2}}], envelope_records(payload, "/api/x"))

    def test_empty_records_is_valid(self) -> None:
        self.assertEqual([], envelope_records({"data": {"records": []}}, "/api/x"))

    def test_rejects_a_missing_or_non_object_data_block(self) -> None:
        for payload in ({}, {"data": []}, {"data": "records"}, {"data": None}):
            with self.assertRaises(RoneError):
                envelope_records(payload, "/api/heroes/1")

    def test_rejects_records_that_are_not_an_array(self) -> None:
        for payload in ({"data": {}}, {"data": {"records": {}}}, {"data": {"records": "x"}}):
            with self.assertRaises(RoneError):
                envelope_records(payload, "/api/heroes/1")

    def test_error_names_the_endpoint_so_a_failure_is_locatable(self) -> None:
        with self.assertRaises(RoneError) as caught:
            envelope_records({}, "/api/academy/equipment")

        self.assertIn("/api/academy/equipment", str(caught.exception))

    def test_record_data_returns_the_inner_object(self) -> None:
        self.assertEqual({"id": 7}, envelope_record_data({"data": {"id": 7}}, "records[0]"))

    def test_record_data_rejects_a_malformed_record(self) -> None:
        for record in ({"data": []}, {"data": None}, {}):
            with self.assertRaises(RoneError):
                envelope_record_data(record, "records[0]")

    def test_record_data_error_keeps_the_supplied_position(self) -> None:
        # The message must stay in the producers' original form so a CI log still
        # reads `<endpoint>: records[3].data must be an object`.
        with self.assertRaises(RoneError) as caught:
            envelope_record_data({}, "/api/academy/builds: records[3]")

        self.assertEqual(
            "/api/academy/builds: records[3].data must be an object",
            str(caught.exception),
        )


class AtomicWriteTests(unittest.TestCase):
    def test_writes_sorted_deterministic_json_with_a_trailing_newline(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "nested" / "out.json"
            atomic_write_json(path, {"b": 1, "a": {"d": 2, "c": 3}})
            text = path.read_text(encoding="utf-8")
            self.assertEqual(text, '{\n  "a": {\n    "c": 3,\n    "d": 2\n  },\n  "b": 1\n}\n')
            self.assertEqual([p.name for p in path.parent.iterdir()], ["out.json"])

    def test_a_failed_write_leaves_the_previous_file_untouched(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "out.json"
            atomic_write_json(path, {"keep": True})
            with self.assertRaises(RoneError):
                atomic_write_json(path, {"bad": float("nan")})
            self.assertEqual(json.loads(path.read_text(encoding="utf-8")), {"keep": True})
            self.assertEqual([p.name for p in path.parent.iterdir()], ["out.json"])


class SidecarTests(unittest.TestCase):
    def _sidecar(self, tmp: str, payload: object) -> Path:
        path = Path(tmp) / "sidecar.json"
        path.write_text(json.dumps(payload), encoding="utf-8")
        return path

    def test_load_sidecar_returns_document_and_records(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = self._sidecar(tmp, {"version": "2.2.23", "updated": "2026-11-23", "heroes": [{"id": 1}]})
            document, records = load_sidecar(path)
            self.assertEqual(document["version"], "2.2.23")
            self.assertEqual([record["id"] for record in records], [1])

    def test_load_sidecar_rejects_missing_or_malformed_containers(self) -> None:
        cases = (
            ({"version": "1", "heroes": []}, "non-empty 'heroes' array"),
            ({"version": "1", "items": [{"id": 1}]}, "non-empty 'heroes' array"),
            ({"version": "1", "heroes": [{"nope": 1}]}, "has no id"),
            ({"version": "1", "heroes": ["x"]}, "must be an object"),
        )
        for payload, message in cases:
            with self.subTest(payload=payload), tempfile.TemporaryDirectory() as tmp:
                path = self._sidecar(tmp, payload)
                with self.assertRaisesRegex(RoneError, message):
                    load_sidecar(path)

    def test_record_ids_rejects_duplicates(self) -> None:
        self.assertEqual(record_ids([{"id": 2}, {"id": 1}], "heroes"), (1, 2))
        with self.assertRaisesRegex(RoneError, "duplicate ids"):
            record_ids([{"id": 1}, {"id": 1}], "heroes")


class OverlayTests(unittest.TestCase):
    def test_overlay_is_additive_and_preserves_order_and_untouched_keys(self) -> None:
        records = [{"id": 1, "name": "Miya", "skills": []}, {"id": 2, "name": "Layla"}]
        merged, changed = overlay_by_id(
            records, {2: {"combos": [{"title": "LANING COMBOS"}]}}, what="skills.json"
        )
        self.assertEqual([record["id"] for record in merged], [1, 2])
        self.assertEqual(merged[0], {"id": 1, "name": "Miya", "skills": []})
        self.assertEqual(merged[1]["name"], "Layla")
        self.assertEqual(merged[1]["combos"], [{"title": "LANING COMBOS"}])
        self.assertEqual(changed, 1)
        self.assertEqual(records[1], {"id": 2, "name": "Layla"}, "the input records must not be mutated")

    def test_overlay_reports_zero_changes_when_the_update_matches(self) -> None:
        merged, changed = overlay_by_id([{"id": 1, "patchTrend": 0.1}], {1: {"patchTrend": 0.1}}, what="trends")
        self.assertEqual(merged, [{"id": 1, "patchTrend": 0.1}])
        self.assertEqual(changed, 0)

    def test_overlay_refuses_ids_the_sidecar_does_not_contain(self) -> None:
        with self.assertRaisesRegex(RoneError, "unknown hero ids"):
            overlay_by_id([{"id": 1}], {999: {"x": 1}}, what="skills.json")

    def test_bump_updated_only_moves_when_content_changed(self) -> None:
        document = {"version": "2.2.23", "updated": "2026-11-23", "heroes": []}
        self.assertEqual(bump_updated(document, "2026-12-05T21:05:19Z", 0), document)
        bumped = bump_updated(document, "2026-12-05T21:05:19Z", 3)
        self.assertEqual(bumped["updated"], "2026-12-05")
        self.assertEqual(document["updated"], "2026-11-23", "the input document must not be mutated")


if __name__ == "__main__":
    unittest.main()
