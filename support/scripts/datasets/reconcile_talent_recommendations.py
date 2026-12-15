"""Replace unresolved curated talent sets with a complete recorded Academy build.

Reads the checked-in API-derived snapshots; never calls the upstream API and never guesses an
alias. Only heroes with at least one unresolved recommendation are touched. Their first build in
the recorded primary-lane order supplies the *whole* emblem/talent set, joined by giftId; a
missing or ambiguous mapping fails closed. Run after reviewing the input snapshot dates:

    RECONCILE_APPLY=1 RECONCILE_UPDATED=YYYY-MM-DD python3 -m support.scripts.datasets.reconcile_talent_recommendations
"""
from __future__ import annotations

import copy
import json
import os
import sys
from datetime import date
from pathlib import Path

from .rone_assets import atomic_write_json

ASSETS = Path(__file__).resolve().parents[3] / 'app/src/main/assets'


def reconcile(skills: dict, academy: dict, reference: dict) -> tuple[dict, list[int]]:
    result = copy.deepcopy(skills)
    talents = reference['talents']
    names = {x['name'].strip().casefold() for x in talents}
    by_gift = {}
    for talent in talents:
        gift = talent.get('giftId')
        if not isinstance(gift, int) or isinstance(gift, bool) or gift <= 0 or gift in by_gift:
            raise ValueError('Missing or ambiguous Academy talent giftId')
        by_gift[gift] = talent
    heroes = {x['id']: x for x in academy['heroes']}
    if len(heroes) != len(academy['heroes']):
        raise ValueError('Duplicate Academy hero id')
    changed = []
    for hero in result['heroes']:
        emblem = hero.get('recommendedEmblem')
        if not isinstance(emblem, dict) or not isinstance(emblem.get('talents'), list):
            continue
        if all(isinstance(n, str) and n.strip().casefold() in names for n in emblem['talents']):
            continue
        builds = heroes.get(hero['id'], {}).get('builds', [])
        if not builds or not isinstance(builds[0], dict):
            raise ValueError(f"Hero {hero['id']} has no measured primary-lane build")
        build = builds[0]
        gift_ids = build.get('talentIds')
        role = build.get('emblemName')
        if not isinstance(gift_ids, list) or len(gift_ids) != 3 or not isinstance(role, str) or not role.strip():
            raise ValueError(f"Hero {hero['id']} has an incomplete measured build")
        resolved = [by_gift.get(gift) for gift in gift_ids]
        if any(x is None for x in resolved) or [x.get('tier') for x in resolved] != [1, 2, 3]:
            raise ValueError(f"Hero {hero['id']} has an unresolved or invalid talent lineup")
        hero['recommendedEmblem'] = {**emblem, 'emblem': role, 'talents': [x['name'] for x in resolved]}
        changed.append(hero['id'])
    return result, changed


def run() -> int:
    apply = os.environ.get('RECONCILE_APPLY', '0')
    updated = os.environ.get('RECONCILE_UPDATED', '')
    if apply not in ('0', '1'):
        print('RECONCILE_APPLY must be 0 or 1', file=sys.stderr)
        return 2
    if apply == '1':
        try:
            if len(updated) != 10 or date.fromisoformat(updated).isoformat() != updated:
                raise ValueError('Invalid date')
        except ValueError:
            print('RECONCILE_UPDATED must be YYYY-MM-DD', file=sys.stderr)
            return 2
    def load(path: str) -> dict:
        return json.loads((ASSETS / path).read_text(encoding='utf-8'))
    try:
        result, changed = reconcile(
            load('heroes/skills.json'), load('heroes/academy.json'), load('academy/reference.json')
        )
        if apply == '1' and changed:
            result['updated'] = updated
            atomic_write_json(ASSETS / 'heroes/skills.json', result)
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f'Reconciliation failed: {error}', file=sys.stderr)
        return 1
    print(f"{'Updated' if apply == '1' else 'Would update'} {len(changed)} heroes: {changed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
