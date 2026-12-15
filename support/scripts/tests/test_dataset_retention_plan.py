import unittest
from copy import deepcopy

from support.scripts.delivery.dataset_retention_plan import plan


def gen(char):
    return 'g-' + char * 32


class RetentionPlanTests(unittest.TestCase):
    def setUp(self):
        self.inventory = {
            'captured_at': '2026-12-15T00:00:00+00:00',
            'pointers': [{'generation': gen('a'), 'previous1': gen('b'),
                          'previous2': gen('c'), 'generation_epoch': 9}],
            'prefixes': [
                {'generation': gen('a'), 'objects': 75, 'status': 'retired',
                 'newest_object_at': '2026-11-01T00:00:00Z'},
                {'generation': gen('d'), 'objects': 75, 'status': 'retired',
                 'newest_object_at': '2026-11-01T00:00:00Z'},
                {'generation': gen('e'), 'objects': 3, 'status': None, 'newest_object_at': '2026-11-01T00:00:00Z'},
                {'generation': gen('f'), 'objects': 3, 'status': None, 'newest_object_at': '2026-12-14T00:00:00Z'},
            ],
        }

    def test_never_authorizes_deletion_even_for_old_prefixes(self):
        result = plan(self.inventory)
        self.assertFalse(result['deletion_authorized'])
        self.assertEqual([x['category'] for x in result['prefixes']],
                         ['retained', 'retired_review', 'orphan_review', 'recent'])

    def test_missing_pointer_invalid_time_and_duplicates_fail_closed(self):
        for mutation in ('pointer', 'date', 'duplicate', 'generation'):
            data = deepcopy(self.inventory)
            if mutation == 'pointer':
                data['pointers'] = []
            elif mutation == 'date':
                data['prefixes'][0]['newest_object_at'] = '2026-12-16T00:00:00Z'
            elif mutation == 'duplicate':
                data['prefixes'].append(data['prefixes'][0])
            else:
                data['prefixes'][0]['generation'] = '../outside'
            with self.subTest(mutation=mutation), self.assertRaises(ValueError):
                plan(data)
