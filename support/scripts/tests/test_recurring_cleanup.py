import json
import unittest
from datetime import datetime, timezone

from support.operations.dataset_recurring_cleanup import run_cleanup, run_cleanup_batch
from support.scripts.delivery.private_dataset_publish import PublishError

GEN = 'g-' + 'a' * 32
GEN2 = 'g-' + 'b' * 32
NOW = datetime(2026, 12, 15, tzinfo=timezone.utc)


class Fake:
    def __init__(self):
        self.candidates = [{'generation': GEN}]
        self.claim = 'ready'
        self.objects = {'manifest.json': '2026-12-12T00:00:00Z'}
        self.calls = []
        self.complete = True
        self.complete_payloads = []
        self.delete_response = None

    def _send(self, method, path, body=None, **kwargs):
        self.calls.append((method, path))
        if path.endswith('dataset_gc_candidates'):
            return 200, json.dumps(self.candidates).encode()
        if path.endswith('dataset_gc_claim'):
            return 200, json.dumps(self.claim).encode()
        if path.endswith('dataset_gc_complete'):
            self.complete_payloads.append(json.loads(body))
            return 200, json.dumps(self.complete).encode()
        if path == '/storage/v1/object/list/default':
            assert json.loads(body)['prefix'] == f'datasets/{GEN}'
            return 200, json.dumps([{'name': n, 'id': n, 'updated_at': t} for n, t in self.objects.items()]).encode()
        if method == 'DELETE':
            names = json.loads(body)['prefixes']
            if self.delete_response is not None:
                return 200, json.dumps(self.delete_response).encode()
            self.objects = {}
            return 200, json.dumps([{'name': n} for n in names]).encode()
        raise AssertionError(path)


class RecurringCleanupTest(unittest.TestCase):
    def test_claim_then_delete_confirm_and_complete(self):
        f = Fake()
        self.assertEqual(run_cleanup(f, NOW), (1, 1, 0))
        self.assertEqual([path.rsplit('/', 1)[-1] for _, path in f.calls], [
            'dataset_gc_candidates', 'dataset_gc_claim', 'default', 'default', 'default', 'dataset_gc_complete'])
        self.assertEqual(f.complete_payloads, [{'candidate': GEN, 'deleted_count': 1}])

    def test_wait_skip_and_invalid_claim_never_delete(self):
        for claim in ('waiting', 'skip', 'wrong'):
            with self.subTest(claim=claim):
                f = Fake()
                f.claim = claim
                if claim == 'wrong':
                    with self.assertRaises(PublishError):
                        run_cleanup(f, NOW)
                else:
                    run_cleanup(f, NOW)
                self.assertFalse(any(m == 'DELETE' for m, _ in f.calls))
                self.assertFalse(any(p.endswith('dataset_gc_complete') for _, p in f.calls))

    def test_invalid_candidates_fail_closed(self):
        for candidates in ([{'generation': '../bad'}], [{'generation': GEN}, {'generation': GEN}], [{}], 'invalid'):
            f = Fake()
            f.candidates = candidates
            with self.subTest(candidates=candidates), self.assertRaises(PublishError):
                run_cleanup(f, NOW)

    def test_incomplete_deletion_is_not_marked_complete(self):
        f = Fake()
        f.delete_response = []
        with self.assertRaises(PublishError):
            run_cleanup(f, NOW)
        self.assertFalse(any(p.endswith('dataset_gc_complete') for _, p in f.calls))

    def test_recent_object_stops_cleanup(self):
        f = Fake()
        f.objects['manifest.json'] = '2026-12-15T00:00:00Z'
        with self.assertRaises(PublishError):
            run_cleanup(f, NOW)
        self.assertFalse(any(m == 'DELETE' for m, _ in f.calls))

    def test_empty_prefix_may_be_completed_for_retry(self):
        f = Fake()
        f.objects = {}
        self.assertEqual(run_cleanup(f, NOW), (1, 0, 0))
        self.assertFalse(any(m == 'DELETE' for m, _ in f.calls))
        self.assertEqual(f.complete_payloads, [{'candidate': GEN, 'deleted_count': 0}])

    def test_partial_failure_continues_to_unrelated_candidates(self):
        objects_by_gen = {
            GEN: {'manifest.json': '2026-12-15T00:00:00Z'},
            GEN2: {'manifest.json': '2026-12-12T00:00:00Z'},
        }
        completed = []

        class MultiFake:
            def _send(self, method, path, body=None, **kwargs):
                if path.endswith('dataset_gc_candidates'):
                    return 200, json.dumps([{'generation': GEN}, {'generation': GEN2}]).encode()
                if path.endswith('dataset_gc_claim'):
                    return 200, json.dumps('ready').encode()
                if path == '/storage/v1/object/list/default':
                    prefix = json.loads(body)['prefix'].removeprefix('datasets/')
                    rows = [{'name': n, 'id': n, 'updated_at': t} for n, t in objects_by_gen[prefix].items()]
                    return 200, json.dumps(rows).encode()
                if method == 'DELETE':
                    names = json.loads(body)['prefixes']
                    objects_by_gen[GEN2] = {}
                    return 200, json.dumps([{'name': n} for n in names]).encode()
                if path.endswith('dataset_gc_complete'):
                    completed.append(json.loads(body))
                    return 200, json.dumps(True).encode()
                raise AssertionError(path)

        summary = run_cleanup_batch(MultiFake(), NOW)
        self.assertEqual((summary.completed, summary.removed, summary.waiting), (1, 1, 0))
        self.assertEqual(len(summary.failures), 1)
        self.assertEqual(summary.failures[0][0], GEN)
        self.assertEqual(completed, [{'candidate': GEN2, 'deleted_count': 1}])
        with self.assertRaisesRegex(PublishError, GEN):
            run_cleanup(MultiFake(), NOW)


if __name__ == '__main__':
    unittest.main()
