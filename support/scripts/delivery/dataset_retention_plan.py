"""Review a read-only dataset Storage inventory; NEVER deletes or authorizes deletion.

Export the `inventory` JSON value from support/supabase/queries/dataset_retention_inventory.sql
and run: DATASET_INVENTORY_JSON=inventory.json python3 -m support.scripts.delivery.dataset_retention_plan

A seven-day age is only a review threshold, not an in-flight lease. Orphans have no registration
row, and the database currently has no retirement timestamp, so even an old object can belong to
an active operation. Actual garbage collection needs server-side coordination and a fresh check.
"""
from __future__ import annotations

import json
import os
import re
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

GENERATION = re.compile(r'^g-[0-9a-f]{32}$')
REVIEW_AGE = timedelta(days=7)


def _timestamp(value: object) -> datetime:
    if not isinstance(value, str):
        raise ValueError('Missing timestamp')
    try:
        result = datetime.fromisoformat(value.replace('Z', '+00:00'))
    except ValueError:
        raise ValueError('Invalid timestamp') from None
    if result.tzinfo is None:
        raise ValueError('Timestamp must include a timezone')
    return result.astimezone(timezone.utc)


def plan(snapshot: dict) -> dict:
    captured = _timestamp(snapshot.get('captured_at'))
    pointers = snapshot.get('pointers')
    prefixes = snapshot.get('prefixes')
    if not isinstance(pointers, list) or len(pointers) != 1 or not isinstance(pointers[0], dict):
        raise ValueError('Exactly one active pointer is required')
    if not isinstance(prefixes, list):
        raise ValueError('Missing prefix inventory')
    pointer = pointers[0]
    if (not isinstance(pointer.get('generation_epoch'), int) or isinstance(pointer['generation_epoch'], bool)
            or pointer['generation_epoch'] < 1):
        raise ValueError('Invalid pointer epoch')
    retained = set()
    for key in ('generation', 'previous1', 'previous2'):
        value = pointer.get(key)
        if key == 'generation' or value is not None:
            if not isinstance(value, str) or not GENERATION.fullmatch(value):
                raise ValueError('Invalid retained generation')
            retained.add(value)
    seen = set()
    report = []
    for row in prefixes:
        if not isinstance(row, dict):
            raise ValueError('Invalid prefix row')
        gen, count, status = row.get('generation'), row.get('objects'), row.get('status')
        if not isinstance(gen, str) or not GENERATION.fullmatch(gen) or gen in seen:
            raise ValueError('Invalid or duplicate generation prefix')
        seen.add(gen)
        if not isinstance(count, int) or isinstance(count, bool) or count < 1:
            raise ValueError('Invalid object count')
        if status not in (None, 'staged', 'committed', 'retired', 'rejected'):
            raise ValueError('Unknown generation status')
        touched = _timestamp(row.get('newest_object_at'))
        if touched > captured:
            raise ValueError('Object is newer than inventory capture')
        if gen in retained:
            category = 'retained'
        elif captured - touched < REVIEW_AGE:
            category = 'recent'
        elif status is None:
            category = 'orphan_review'
        elif status == 'retired':
            category = 'retired_review'
        else:
            category = 'registered_review'
        report.append({'generation': gen, 'objects': count, 'status': status, 'category': category})
    return {'captured_at': captured.isoformat(), 'epoch': pointer['generation_epoch'],
            'review_age_days': REVIEW_AGE.days, 'deletion_authorized': False, 'prefixes': report}


def run() -> int:
    inventory = os.environ.get('DATASET_INVENTORY_JSON', '')
    if not inventory:
        print('DATASET_INVENTORY_JSON must name an exported inventory file', file=sys.stderr)
        return 2
    try:
        result = plan(json.loads(Path(inventory).read_text(encoding='utf-8')))
    except (OSError, ValueError, TypeError, AttributeError) as error:
        print(f'Invalid inventory: {error}', file=sys.stderr)
        return 2
    print(json.dumps(result, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
