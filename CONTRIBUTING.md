# Contributing

Use Java 21 or newer. Run `./build.sh test` before submitting a change.
Use `./scripts/format-java.sh` for Java formatting; its formatter is checksum-pinned.
Keep changes focused and explain user-visible behavior, validation and limitations.

Use JOSM's native commands for edits and preserve Undo. Require explicit review
before changing OSM tags. Keep service metadata as plain text and retain bounded,
allowlisted network requests. Do not add credentials or redistribute original photos.

For UI changes, run `./scripts/gui-smoke.sh` in a graphical session (or under
Xvfb on Linux). It uses an isolated profile but downloads public OSM/photo data.
Save generated screenshots in `.cache/`, not in the repository or tester packages.
`FOTOSHI_GUI_MAIN=InstallSmoke` checks native plugin loading. Unit tests and
Linux GUI checks do not establish Windows/macOS or native-speaker acceptance.

Translations live in `po/`; see [localization](docs/LOCALIZATION.md).
Builds and tests run locally by default. Repository workflows are manual-only;
do not dispatch them without maintainer approval.
