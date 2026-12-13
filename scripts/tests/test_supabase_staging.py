"""Offline verification of the synthetic staging probe's success and rollback paths.

The probe's own work is orchestration: stage, then remove exactly what it created and confirm the
removal. These tests replace the storage layer with recorders, so they assert that orchestration --
including the failure paths, which are the ones a live run cannot easily exercise.
"""
import unittest
from unittest.mock import patch

from scripts.probes import test_supabase_staging as probe


class SyntheticStagingTests(unittest.TestCase):
    generation = "g-" + "a" * 32

    def _stage(self, created):
        """A stand-in for staging.stage that records the objects it 'uploaded'."""

        def fake_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            return type(self).generation, {
                "files": [{"path": path} for path in expected]
            }

        return fake_stage

    def test_success_path_removes_exactly_what_the_attempt_created(self):
        created = [
            f"datasets/{self.generation}/files/sample/one.json",
            f"datasets/{self.generation}/files/sample/two.json",
            f"datasets/{self.generation}/manifest.json",
        ]
        discarded = {}

        def fake_discard(generation, names, secret):
            discarded["generation"] = generation
            discarded["names"] = list(names)
            return []  # every removal confirmed

        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", side_effect=fake_discard):
            self.assertEqual(probe.main(), 0)

        self.assertEqual(discarded["generation"], self.generation)
        # Only the recorded objects are passed on, and everything that was created is included.
        self.assertEqual(discarded["names"], created)

    def test_a_clean_stage_can_still_fail_on_cleanup(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]
        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", return_value=[created[0]]):
            self.assertEqual(probe.main(), 1)

    def test_cleanup_that_cannot_run_is_a_failure(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]

        def boom(generation, names, secret):
            raise probe.staging.StagingError("Bulk delete returned HTTP 403.")

        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", side_effect=boom):
            self.assertEqual(probe.main(), 1)

    def test_a_failed_stage_rolls_back_what_it_wrote(self):
        created = [
            f"datasets/{self.generation}/files/sample/one.json",
            f"datasets/{self.generation}/files/sample/two.json",
        ]
        rolled_back = {}

        def failing_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            raise probe.staging.StagingError("Upload of the file object returned HTTP 500.")

        def fake_discard(generation, names, secret):
            rolled_back["names"] = list(names)
            return []

        with patch.object(probe.staging, "stage", side_effect=failing_stage), \
                patch.object(probe.staging, "discard", side_effect=fake_discard):
            # The stage failed, so the probe exits non-zero -- but it must not leave orphans.
            self.assertEqual(probe.main(), 1)
        self.assertEqual(rolled_back["names"], created)

    def test_a_failed_stage_that_cannot_roll_back_says_so(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]

        def failing_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            raise probe.staging.StagingError("Upload of the manifest object returned HTTP 500.")

        def boom(generation, names, secret):
            raise probe.staging.StagingError("Bulk delete returned HTTP 403.")

        with patch.object(probe.staging, "stage", side_effect=failing_stage), \
                patch.object(probe.staging, "discard", side_effect=boom):
            self.assertEqual(probe.main(), 1)


if __name__ == "__main__":
    unittest.main()
