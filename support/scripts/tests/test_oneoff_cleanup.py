import json
import unittest
from datetime import datetime, timezone

from support.operations.test_storage_cleanup import candidate_state, cleanup, list_objects
from support.scripts.delivery.private_dataset_publish import PublishError

GEN = 'g-' + 'a' * 32
ACTIVE = 'g-' + 'b' * 32
NOW = datetime(2026, 12, 15, tzinfo=timezone.utc)


class Fake:
    def __init__(self):
        self.pointer = {'generation': ACTIVE, 'previous1': None, 'previous2': None, 'generation_epoch': 9}
        self.objects = {'manifest.json': '2026-12-12T00:00:00Z'}
        self.state = 'retired'
        self.deletes = 0

    def active_pointer(self):
        return dict(self.pointer)

    def _send(self, method, path, body=None, **kwargs):
        if path.startswith('/rest/'):
            rows = [] if self.state is None else [{'generation': GEN, 'status': self.state}]
            return 200, json.dumps(rows).encode()
        if path == '/storage/v1/object/list/default':
            prefix = json.loads(body)['prefix']
            assert prefix == f'datasets/{GEN}'
            return 200, json.dumps([{'name': k, 'id': k, 'updated_at': v} for k, v in self.objects.items()]).encode()
        if method == 'DELETE':
            self.deletes += 1
            names = json.loads(body)['prefixes']
            self.objects = {}
            return 200, json.dumps([{'name': name} for name in names]).encode()
        raise AssertionError(path)


class CleanupTest(unittest.TestCase):
    def test_removes_only_confirmed_old_nonretained_objects(self):
        fake = Fake()
        self.assertEqual(cleanup(fake, [GEN], NOW), (1, 1))
        self.assertEqual(fake.deletes, 1)

    def test_protects_active_previous_and_unretired(self):
        for field in ('generation', 'previous1', 'previous2'):
            fake = Fake()
            fake.pointer[field] = GEN
            with self.subTest(field=field), self.assertRaises(PublishError):
                cleanup(fake, [GEN], NOW)
            self.assertEqual(fake.deletes, 0)
        fake = Fake()
        fake.state = 'committed'
        with self.assertRaises(PublishError):
            cleanup(fake, [GEN], NOW)
        self.assertEqual(fake.deletes, 0)

    def test_recent_and_invalid_targets_fail_before_any_delete(self):
        fake = Fake()
        fake.objects['manifest.json'] = '2026-12-14T18:00:00Z'
        with self.assertRaises(PublishError):
            cleanup(fake, [GEN], NOW)
        with self.assertRaises(PublishError):
            cleanup(fake, ['../../bad'], NOW)
        self.assertEqual(fake.deletes, 0)

    def test_pointer_change_stops_the_operation(self):
        fake = Fake()
        original = fake.active_pointer()
        fake.pointer['generation_epoch'] += 1
        with self.assertRaises(PublishError):
            candidate_state(fake, GEN, original)

    def test_invalid_object_path_is_rejected(self):
        fake = Fake()
        fake.objects = {'wrong.txt': '2026-12-12T00:00:00Z'}
        with self.assertRaises(PublishError):
            list_objects(fake, GEN, NOW)
