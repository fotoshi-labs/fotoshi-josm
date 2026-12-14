#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
"""Render the generated English gettext template as a readable review list."""
import ast
import html
from pathlib import Path

root = Path(__file__).resolve().parent.parent
messages = []
for entry in (root / "po/fotoshi.pot").read_text(encoding="utf-8").split("\n\n"):
    values = {"msgid": "", "msgid_plural": ""}
    active = None
    for line in entry.splitlines():
        if line.startswith("msgid ") or line.startswith("msgid_plural "):
            active, literal = line.split(" ", 1)
            values[active] = ast.literal_eval(literal)
        elif line.startswith('"') and active:
            values[active] += ast.literal_eval(line)
        else:
            active = None
    if values["msgid"]:
        messages.append(values)

def cell(value):
    return html.escape(value, quote=False).replace("|", "\\|").replace("\n", "<br>")

lines = [
    "# English interface strings", "",
    "Generated from [po/fotoshi.pot](../po/fotoshi.pot). Edit English copy in Java source, then run `./scripts/extract-translations.sh`; do not edit this list by hand.", "",
    f"{len(messages)} messages. English is the source language; no translated plugin catalogues ship yet. This list prepares translation without enabling another UI language.", "",
    "Preserve `{0}`, `{1}`, etc., plural variants, and doubled apostrophes (`''`, required by MessageFormat). Keep brands and licence codes unchanged. See [localization](LOCALIZATION.md) for the later PO review/compilation workflow.", "",
    "| English source | Plural form |", "| --- | --- |",
]
lines.extend(f"| {cell(message['msgid'])} | {cell(message['msgid_plural'])} |" for message in messages)
(root / "docs/TRANSLATION_STRINGS.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
print(f"Listed {len(messages)} English messages in docs/TRANSLATION_STRINGS.md")
