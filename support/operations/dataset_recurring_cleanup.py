"""Scheduled garbage collection for registered, retired private dataset generations.

The database atomically retires old non-retained committed generations and delays deletion by
another seven days. It never selects unregistered/orphan or staged prefixes. Deletion uses the
Storage API and is confirmed by an independent listing; incomplete work is retried next run.
"""
from __future__ import annotations

import json
import re
import sys
from datetime import datetime, timezone
from typing import NamedTuple

from support.operations.test_storage_cleanup import ID, list_objects, parse_json
from support.scripts.delivery.private_dataset_publish import Publisher, PublishError


class CleanupSummary(NamedTuple):
    completed: int
    removed: int
    waiting: int
    failures: list[tuple[str, str]]


def rpc(publisher: Publisher, name: str, payload: dict):
    status, body = publisher._send('POST', f'/rest/v1/rpc/{name}', json.dumps(payload).encode())
    if status != 200:
        raise PublishError(f'{name} failed with HTTP {status}')
    return parse_json(body)


def run_cleanup_batch(publisher: Publisher, now: datetime) -> CleanupSummary:
    candidates = rpc(publisher, 'dataset_gc_candidates', {})
    if not isinstance(candidates, list) or len(candidates) > 100:
        raise PublishError('Invalid candidate response')
    seen = set()
    for row in candidates:
        gen = row.get('generation') if isinstance(row, dict) else None
        if not isinstance(gen, str) or not ID.fullmatch(gen) or gen in seen:
            raise PublishError('Invalid or duplicate candidate generation')
        seen.add(gen)
    removed, waiting, completed = 0, 0, 0
    failures: list[tuple[str, str]] = []
    for row in candidates:
        gen = row['generation']
        try:
            state = rpc(publisher, 'dataset_gc_claim', {'candidate': gen})
            if state in ('skip', 'waiting'):
                waiting += state == 'waiting'
                continue
            if state != 'ready':
                raise PublishError('Unexpected claim result')
            names = list_objects(publisher, gen, now)
            if names:
                status, body = publisher._send(
                    'DELETE', '/storage/v1/object/default', json.dumps({'prefixes': names}).encode(), limit=1024 * 1024
                )
                result = parse_json(body)
                if status != 200 or not isinstance(result, list):
                    raise PublishError(f'Deletion was not confirmed for {gen}')
                confirmed = [x.get('name') for x in result if isinstance(x, dict)]
                if len(confirmed) != len(names) or set(confirmed) != set(names):
                    raise PublishError(f'Incomplete deletion for {gen}')
                removed += len(names)
            if list_objects(publisher, gen, datetime.now(timezone.utc)):
                raise PublishError(f'Objects remain in {gen}')
            if rpc(publisher, 'dataset_gc_complete', {'candidate': gen, 'deleted_count': len(names)}) is not True:
                raise PublishError(f'Completion refused for {gen}')
            completed += 1
            print(f'Completed retired prefix {gen}: {len(names)} objects', flush=True)
        except (PublishError, OSError) as error:
            failures.append((gen, str(error)))
            print(f'FAIL_PREFIX {gen}: {error}', file=sys.stderr, flush=True)
    return CleanupSummary(completed, removed, waiting, failures)


def run_cleanup(publisher: Publisher, now: datetime) -> tuple[int, int, int]:
    summary = run_cleanup_batch(publisher, now)
    if summary.failures:
        detail = '; '.join(f'{gen}: {msg}' for gen, msg in summary.failures)
        raise PublishError(f'{len(summary.failures)} prefix(es) failed: {detail}')
    return summary.completed, summary.removed, summary.waiting


def run() -> int:
    try:
        publisher = Publisher.from_env()
        if not re.fullmatch(r'sb_secret_[A-Za-z0-9_-]+', publisher.secret):
            raise PublishError('Missing service secret')
        summary = run_cleanup_batch(publisher, datetime.now(timezone.utc))
        print(
            f'GC_SUMMARY {summary.completed} prefixes completed, {summary.removed} objects removed, '
            f'{summary.waiting} awaiting grace, {len(summary.failures)} failed',
            flush=True,
        )
        return 1 if summary.failures else 0
    except (PublishError, OSError) as error:
        print(f'FAIL: {error}', file=sys.stderr, flush=True)
        return 1


if __name__ == '__main__':
    raise SystemExit(run())
