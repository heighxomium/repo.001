"""Offline reconciliation must use exact API gift IDs and fail closed."""
import unittest
from copy import deepcopy

from support.scripts.datasets.reconcile_talent_recommendations import reconcile


class ReconcileTalentsTests(unittest.TestCase):
    def setUp(self):
        self.skills = {'heroes': [{'id': 1, 'recommendedEmblem': {'emblem': 'old', 'talents': ['Inspiration']}}]}
        self.reference = {'talents': [
            {'giftId': 611, 'name': 'Inspire', 'tier': 1},
            {'giftId': 1221, 'name': 'Weapons Master', 'tier': 2},
            {'giftId': 631, 'name': 'Lethal Ignition', 'tier': 3},
        ]}
        self.academy = {'heroes': [{'id': 1, 'builds': [
            {'emblemName': 'Mage', 'talentIds': [611, 1221, 631]},
        ]}]}

    def test_whole_lineup_comes_from_the_same_measured_build(self):
        original = deepcopy(self.skills)
        result, ids = reconcile(self.skills, self.academy, self.reference)
        self.assertEqual(ids, [1])
        self.assertEqual(self.skills, original)
        self.assertEqual(result['heroes'][0]['recommendedEmblem'], {
            'emblem': 'Mage', 'talents': ['Inspire', 'Weapons Master', 'Lethal Ignition']})
        self.assertEqual(reconcile(result, self.academy, self.reference)[1], [])

    def test_unknown_gift_does_not_guess_an_alias(self):
        self.academy['heroes'][0]['builds'][0]['talentIds'][0] = 999
        with self.assertRaises(ValueError):
            reconcile(self.skills, self.academy, self.reference)

    def test_wrong_tiers_and_duplicate_gifts_are_rejected(self):
        self.academy['heroes'][0]['builds'][0]['talentIds'] = [1221, 611, 631]
        with self.assertRaises(ValueError):
            reconcile(self.skills, self.academy, self.reference)
        self.reference['talents'].append(dict(self.reference['talents'][0]))
        with self.assertRaises(ValueError):
            reconcile(self.skills, self.academy, self.reference)
