"""Rollback to the retained predecessor plus the JSON row decoder the transport
used while this file still held the whole publisher."""

from __future__ import annotations

import json
import sys
from typing import TYPE_CHECKING

from .dataset_publish_core import PublishError

if TYPE_CHECKING:
    from .private_dataset_publish import Publisher

def rollback(publisher: Publisher, actor: str) -> int:
    """Put the active generation's predecessor back (contract §7.4).

    A publish that activates a generation but fails its post-activation delivery sweep leaves the
    new generation serving. This is the defined way back: the retained predecessor is re-activated
    through the same CAS-guarded RPC, which records the event as `rollback` and keeps the epoch
    monotonic, so a pointer that moved underneath the operator is refused instead of overwritten.
    """
    try:
        pointer = publisher.active_pointer()
    except PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    previous = pointer.get("previous1")
    epoch = pointer.get("generation_epoch")
    if not isinstance(previous, str) or not previous:
        print(
            "FAIL: the active generation has no retained predecessor, so there is nothing to "
            "roll back to. Publish a known-good generation instead.",
            file=sys.stderr,
        )
        return 1
    if not isinstance(epoch, int) or epoch < 1:
        print("FAIL: the active pointer reported no usable epoch.", file=sys.stderr)
        return 1
    try:
        result = publisher.activate(previous, actor, epoch)
    except PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    summary = {
        "action": "rollback",
        "generation": result.get("generation", previous),
        "replaced": pointer.get("generation"),
        "epoch": result.get("generation_epoch", epoch + 1),
    }
    print("PUBLISH_SUMMARY " + json.dumps(summary, sort_keys=True))
    print(json.dumps(summary, indent=2))
    return 0


def _json(body: bytes) -> object:
    try:
        return json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return None
