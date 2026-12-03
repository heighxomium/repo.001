# Spell tracker overlay sizing

## The problem

The guide is hosted in a `ComposeView` inside a `WindowManager` overlay, not in an Activity.
A card-only Compose test therefore does not exercise the Android window's size constraints: the
card can ask for 70% of the screen width while the host window is still sized for the compact
card. The tracker then either stays invisible or is clipped, and the `>` button looks like it
does nothing.

## What changed

* `RoamGuideWidget` takes the tracker state from the host (`spellsOpen` /
  `onSpellsOpenChange`). Without a host it keeps its own state, so previews and the unit tests
  behave as before.
* `FloatingGuide` hoists that state and tells the window host when the tracker opens:
  `JetOverlay.setTrackerWindowExpanded(open && spellsOpen)`.
* While the landscape guide and the tracker are open, the window is sized explicitly to the
  same screen-relative width as the card (70% of the screen, `landscapeWidgetWidthDp`). Closing
  the tracker, collapsing the guide or rotating back to portrait restores `WRAP_CONTENT`, so a
  transparent window never sits over the game and eats touches.
* The card keeps its left edge while it grows, so the tracker unfolds to the right. The window
  offset is clamped to the screen, and dragging an expanded tracker is clamped as well.
* The tracker stays composed while hidden, so lane selections and cooldowns survive the toggle.
  Its state now uses a Bundle-compatible saver (`listSaver`); the lane and spell data classes
  are not `Parcelable`, so the default saver would have failed when the overlay saved state.

## Layout and positioning rules (tested)

* Card width: 360 dp while the tracker is hidden, 70% of the screen (560 dp on an 800 dp screen)
  while it is open.
* All five lane cells (`overlay_spell_exp`, `_jg`, `_mid`, `_gold`, `_roam`) are visible when the
  tracker is open and share the header row with the timer.
* A cooldown started by tapping a cell survives closing and reopening the tracker.
* `resizedWindowOffset` keeps the left edge when there is room and clamps the window at both
  screen edges.

## Not covered by the automated tests

The tests drive the card composable and the pure offset helper; they do not create a real
`WindowManager` overlay. A device pass is still needed:

1. Grant the overlay permission, start the service and rotate to landscape.
2. Open the guide, tap `>`, and check that all five cells appear and that the expanded card
   covers about 70% of the screen width, unfolding to the right.
3. Check that taps outside the window still reach the game, both while the tracker is open and
   after it is closed.
4. Drag the expanded tracker to both screen edges: the window must stay on screen.
5. Rotate to portrait and back: the guide must collapse and the tracker must be closed.
6. Tap a cell to start a cooldown, close the tracker, reopen it: the cooldown must still run.
7. Long-press a cell: the spell picker must still open, listing its spells alphabetically (A→Z,
   ignoring case), in the card and in mini alike.
