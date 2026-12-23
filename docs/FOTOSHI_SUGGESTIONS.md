# Suggestion review

Fotoshi suggestions, Overture attributes and existing OSM/preset tags are separate
sources. Buttons are disabled when no supported rows are available. Suggestions
must match supported mapping versions and current gallery photo evidence;
unsupported, conflicting or stale rows are omitted rather than guessed.

Suggestions and Overture attributes show the key, editable suggested value and
read-only current OSM value in separate columns. Missing tags say **Not set**. Double-click a cell
(or press F2) to edit. Row actions sit on the right: plus for Add, circular arrow
for Replace, pages for Copy, clock for opening-hours formatting, and information
for evidence/current values. Hover for a tooltip. Already-added rows are grey
with a disabled checkmark. Use Shift+F10 on a selected row for keyboard actions.
Reference-only values have no Add action.

For existing OSM objects, review each value and its evidence before Add or Replace.
Exact matches are disabled. Replacements require confirmation. Contact aliases
are respected. Addresses remain copy-only; opening hours can be copied or opened
in the local formatter without changing OSM. Every accepted edit changes the local OSM data immediately and supports native
JOSM Undo (normally Ctrl+Z). **Close** only dismisses the review; it does not
apply more suggestions or upload. Accepted changes join other local edits for
review in JOSM’s normal Upload dialog.

For new Fotoshi or Overture places, **Add to map…** provides an editable source-tag
table. Actionable Fotoshi suggestions are additional unchecked rows. Inferred OCR
display names are not accepted as source names automatically.

The consumer supports specific reviewed-name contracts, not arbitrary name fields.
Name suggestions require the expected version, run identity and current photo
evidence. Brand suggestions remain unavailable without a supported identity
contract. API capability and evidence availability determine which actions appear.

`SuggestionsTest` covers contract filtering, script preservation, contact aliases
and opt-in creation rows. `SuggestionsGuiSmoke` and `scripts/suggestions-preview.sh`
use clearly labelled synthetic suggestions in an isolated profile. Fixture data is
not a claim about real businesses or live suggestion availability. The preview
disables the OSM API and does not upload edits.
