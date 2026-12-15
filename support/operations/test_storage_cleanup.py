"""One-off test Storage cleanup; never use as unattended garbage collection.

Only explicitly listed generation prefixes may be removed. A 24-hour quiet window,
retired-or-absent database state and the active + two predecessor exclusions are checked
immediately before each deletion. Unregistered publishers have no lease; an abnormally long
paused publisher can still race this temporary test operation. The caller must ensure no
publisher is running. This script does not change the active pointer or generation rows.
"""
from __future__ import annotations

import json
import os
import re
import sys
from datetime import datetime, timedelta, timezone

from support.scripts.delivery import private_dataset_contract as contract
from support.scripts.delivery.private_dataset_publish import Publisher, PublishError

ID = re.compile(r'g-[0-9a-f]{32}\Z')
LIMIT = 513
QUIET = timedelta(hours=24)


def parse_json(body: bytes):
    try:
        return json.loads(body)
    except (ValueError, UnicodeError):
        raise PublishError('Unexpected JSON response') from None


def validate_name(name: str, generation: str) -> None:
    prefix = f'datasets/{generation}/'
    if not isinstance(name, str) or not name.startswith(prefix):
        raise PublishError('Unexpected object outside generation')
    remainder = name[len(prefix):]
    if remainder == 'manifest.json':
        return
    if not remainder.startswith('files/'):
        raise PublishError('Unexpected object in generation')
    try:
        contract.validate_path(remainder[len('files/'):])
    except contract.ContractError:
        raise PublishError('Unsafe object name') from None


def candidate_state(publisher: Publisher, generation: str, pointer: dict) -> None:
    current = publisher.active_pointer()
    if current != pointer:
        raise PublishError('Active pointer changed; stop and inspect before retrying')
    if generation in (current.get('generation'), current.get('previous1'), current.get('previous2')):
        raise PublishError('Refusing to remove a retained generation')
    status, body = publisher._send(
        'GET', f'/rest/v1/dataset_generations?select=generation,status&generation=eq.{generation}'
    )
    rows = parse_json(body)
    if status != 200 or not isinstance(rows, list) or len(rows) > 1:
        raise PublishError('Could not establish generation state')
    if rows and (not isinstance(rows[0], dict) or rows[0].get('generation') != generation
                 or rows[0].get('status') != 'retired'):
        raise PublishError('Generation is not retired or absent')


def list_objects(publisher: Publisher, generation: str, now: datetime) -> list[str]:
    root = f'datasets/{generation}'
    pending = [root]
    visited = set()
    result = []
    while pending:
        prefix = pending.pop()
        if prefix in visited or len(visited) > LIMIT:
            raise PublishError('Unexpected folder tree')
        visited.add(prefix)
        payload = json.dumps(
            {'prefix': prefix, 'limit': 1000, 'offset': 0, 'sortBy': {'column': 'name', 'order': 'asc'}}
        ).encode()
        status, body = publisher._send('POST', '/storage/v1/object/list/default', payload, limit=1024 * 1024)
        rows = parse_json(body)
        if status != 200 or not isinstance(rows, list) or len(rows) >= 1000:
            raise PublishError('Could not obtain a complete Storage listing')
        for row in rows:
            if not isinstance(row, dict) or not isinstance(row.get('name'), str):
                raise PublishError('Malformed Storage listing')
            segment = row['name']
            if not segment or '/' in segment or segment in ('.', '..'):
                raise PublishError('Unsafe Storage path component')
            name = prefix + '/' + segment
            if row.get('id') is None:
                if len(pending) + len(visited) > LIMIT:
                    raise PublishError('Too many folders')
                pending.append(name)
                continue
            validate_name(name, generation)
            try:
                touched = datetime.fromisoformat(row['updated_at'].replace('Z', '+00:00'))
                if touched.tzinfo is None or touched > now - QUIET:
                    raise ValueError('too recent')
            except (ValueError, KeyError, AttributeError, TypeError):
                raise PublishError('Object timestamp missing or within 24-hour quiet window') from None
            result.append(name)
            if len(result) > LIMIT:
                raise PublishError('Generation exceeds object limit')
    if len(set(result)) != len(result):
        raise PublishError('Duplicate Storage objects')
    return sorted(result)


def cleanup(publisher: Publisher, targets: list[str], now: datetime) -> tuple[int, int]:
    if (not targets or len(targets) > 20 or len(set(targets)) != len(targets)
            or not all(ID.fullmatch(x) for x in targets)):
        raise PublishError('Invalid explicit generation list')
    pointer = publisher.active_pointer()
    if not isinstance(pointer, dict) or {'generation', 'previous1', 'previous2', 'generation_epoch'} - set(pointer):
        raise PublishError('No valid active pointer')
    epoch = pointer['generation_epoch']
    if not isinstance(epoch, int) or isinstance(epoch, bool) or epoch < 1:
        raise PublishError('No valid active pointer epoch')
    for key in ('generation', 'previous1', 'previous2'):
        value = pointer[key]
        if (key == 'generation' or value is not None) and (not isinstance(value, str) or not ID.fullmatch(value)):
            raise PublishError('No valid active pointer generation')
    # First inspect ALL targets before deleting anything. Repeat checks for each generation below.
    for generation in targets:
        candidate_state(publisher, generation, pointer)
        list_objects(publisher, generation, now)
    removed = 0
    for generation in targets:
        candidate_state(publisher, generation, pointer)
        objects = list_objects(publisher, generation, now)
        if not objects:
            print(f'Already empty: {generation}', flush=True)
            continue
        candidate_state(publisher, generation, pointer)
        status, body = publisher._send(
            'DELETE', '/storage/v1/object/default', json.dumps({'prefixes': objects}).encode(), limit=1024 * 1024
        )
        response = parse_json(body)
        if status != 200 or not isinstance(response, list):
            raise PublishError(f'Deletion for {generation} was not confirmed; inspect before retrying')
        confirmed = [item.get('name') for item in response if isinstance(item, dict)]
        if len(confirmed) != len(objects) or set(confirmed) != set(objects):
            raise PublishError(f'Incomplete deletion response for {generation}; inspect before retrying')
        if list_objects(publisher, generation, datetime.now(timezone.utc)):
            raise PublishError(f'Objects remain in {generation}; inspect before retrying')
        removed += len(objects)
        print(f'Cleaned {generation}: {len(objects)} objects', flush=True)
    return len(targets), removed


def run() -> int:
    if os.environ.get('TEST_CLEANUP_CONFIRM') != 'delete-listed-test-prefixes':
        print('Refusing without TEST_CLEANUP_CONFIRM', file=sys.stderr)
        return 2
    targets = os.environ.get('TEST_CLEANUP_GENERATIONS', '').split(',')
    try:
        publisher = Publisher.from_env()
        if not publisher.secret or not re.fullmatch(r'sb_secret_[A-Za-z0-9_-]+', publisher.secret):
            raise PublishError('Missing service secret')
        count, objects = cleanup(publisher, targets, datetime.now(timezone.utc))
        print(f'CLEANUP_SUMMARY {count} prefixes checked, {objects} objects removed', flush=True)
    except (PublishError, OSError) as error:
        print(f'FAIL: {error}', file=sys.stderr, flush=True)
        return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(run())
