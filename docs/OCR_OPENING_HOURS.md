# Format OCR opening hours

The Fotoshi OCR result is editable. **Format Opening Hours** is available even
without a selection: it formats the entire text. When text is selected, it
formats only that selection and preserves all surrounding text, including any
exception text outside it. A whitespace-only selection is rejected rather than
falling back to the whole document. Empty text also gives an unchanged-text
error. The button is temporarily disabled while formatting is running. The
formatted result remains selected for copying.
Always compare it with the photo and its surrounding conditions before use.
Nothing applies an `opening_hours` tag or uploads an edit.

**Undo** restores the preceding formatting snapshot and the exact selection,
including backwards selections. Up to 20 formatting changes can be undone.
Any manual text edit clears formatting history, so it cannot overwrite later
corrections. Changing the selection cancels pending formatting. Retrying OCR,
changing crop/photo or closing the result clears history and cancels work.
Errors appear inline without changing text or selection. Parsing runs on a
bounded background worker; stale results cannot replace edited/new OCR text.

## Scope

The adapter consumes the entire selection and accepts a deliberately limited
weekly-schedule grammar, not arbitrary natural-language OCR.

| Selection | Result |
| --- | --- |
| `Monday-Friday 9am-5pm` | `Mo-Fr 09:00-17:00` |
| `Mo-Fr 09:00-12:00,13:00-18:00` | Both ranges retained |
| `Segunda a Sexta 09h00-18h00` | `Mo-Fr 09:00-18:00` |
| `terça-feira 09h00-17h30` | `Tu 09:00-17:30` |
| `Montag-Freitag 9.00-17.00` | `Mo-Fr 09:00-17:00` |
| `Fr 20:00-02:00` | Overnight range retained |
| `24/7` | Retained |
| `Mon-Fri 9-5pm` or `Mo-Fr 9-17` | Rejected: missing explicit AM/PM or minutes |
| `Mo 25:00-26:00` | Rejected: invalid time |
| `Mo-Fr 09:00-17:00; PH off` | Rejected intact: holiday rules need manual review |
| `May-Sep Mo-Fr 09:00-17:00` | Rejected intact: seasonal rules need manual review |
| `Mo 09:00-12:00; Mo 13:00-18:00` | Rejected intact: repeated weekday rules |

Supported aliases are English, Portuguese and German weekday names, plus OSM
weekday codes. Explicit ranges may use `-`, en/em dashes, `to`, Portuguese
`a`/`às`, or German `bis`. Hours require minutes (`:`, `h` or `.` separators)
or AM/PM on **both** endpoints. The adapter does not infer missing AM/PM,
repair OCR character mistakes, infer weekdays or translate arbitrary wording.
Newlines/semicolons separate disjoint day rules; commas separate split hours.
Repeated days (even disjoint hours in separate rules), duplicate days and
intersecting time spans, including overnight spillover, are rejected rather
than merged or reordered. Put split hours in one comma-separated rule.
Comments, holidays, seasons, dates, fallback/additive rules, sunrise/
sunset and open-ended ranges are outside this first version. Some are valid
OSM syntax; rejection means **unsupported here**, not globally invalid.
Limits: 4,096 selected characters, 20 rules, 12 time spans per rule.

## Parser and attribution

Uses Simon Poole’s **OpeningHoursParser 0.29.0**, provided by JOSM 19678.
No extra parser JAR, parser source or runtime dependency is bundled.

The verified API is `new OpeningHoursParser(Reader).rules(false, false)` and
`Util.rulesToOpeningHoursString(rules)`. Conservative guards run first, and
serialization must exactly match the independently checked weekday/time
representation. The output is parsed again with `rules(true, false)` (strict
syntax, allowing overnight ranges), with identical rules and serialization.
Rule-merging helpers are never called.

Upstream documents near-OSM corrections such as German abbreviations,
explicit AM/PM and `h`/`.` separators; it is not a natural-language interpreter.
MIT licence and Simon Poole attribution are in [third-party notices](../THIRD_PARTY_NOTICES.md)
and [the full MIT notice](../licenses/OpeningHoursParser-MIT.txt), also packaged
in the plugin JAR. Fotoshi’s adapter/UI remain GPL-2.0-or-later.

Sources: [API/corrections](https://github.com/simonpoole/OpeningHoursParser#usage),
[MIT notice](https://github.com/simonpoole/OpeningHoursParser/blob/master/LICENCE.txt),
[Maven releases](https://repo.maven.apache.org/maven2/ch/poole/OpeningHoursParser/maven-metadata.xml),
[JOSM dependency](https://github.com/JOSM/josm/blob/master/ivy.xml).

## Local checks

`./build.sh test` covers parser cases, exact selection/Undo, manual edit guards
and asynchronous reset. `./scripts/ocr-preview.sh` opens an isolated offline
result dialog using fixture text, without a paid OCR call or OSM upload.

## Barber Zone sign regression

The reported Brunnen sign uses an explicit day heading followed by time rows.
The adapter now joins those rows and preserves an explicit closed weekday as
`off`. It accepts the exact standalone heading `Öffnungszeiten`, `Opening Hours`
or `Horário(s) de funcionamento` only at the beginning; these labels carry no
schedule condition. All other nonblank text still has to match supported rules.
Explicit `closed`, `geschlossen`, `fechado`/`fechada` and `off` are supported
only as the full body of a weekday rule. Conflicting/repeated day rules still
fail. A price list, holiday exception or seasonal qualifier is not removed.
