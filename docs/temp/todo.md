# Todo

Action items carried forward from the [#148 change canvas](revert-to-148-canvas-2026-12-04.md). Keep this list focused on work that is still open; durable documentation belongs in [`../main/`](../main/).

## In progress

- [ ] Test the `#148` build and the `61416f4` build on-device, capture the crash details/logcat, and determine which side of the change set introduced the startup crash. This evidence gates Phase 4.

## Blocked on device evidence

- [ ] Decide whether to proceed with Phase 4 source changes after the device comparison.

## Follow-up checks

- [ ] Recheck crash-review finding 3: verify that hero items 3004 and 4004 are present/handled as expected.
- [ ] Check every hero build ID against the restored `#148` `heroes.json` (the earlier check used the pre-revert file).
- [ ] Identify the boot-start checklist entry referenced by behavior spec §10.1.
- [ ] Review the refused-start snackbar left over from checkpoint 1 and decide whether it should be implemented.
- [ ] Review the synchronous `GameData.load` in `WidgetOverlayService.onCreate` against behavior spec §13, row 8; preserve the documented load order unless a safe alternative is established.
- [ ] If checkpoint 2 is reapplied, split `Models.kt` so it stays within the repository's 800-line limit.

## Done

- [x] Record the reverted change set, exception, and verification status in the [change canvas](revert-to-148-canvas-2026-12-04.md).
