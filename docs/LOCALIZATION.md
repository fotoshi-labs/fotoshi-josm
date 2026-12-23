# Localization

The plugin follows JOSM’s language preference; no separate language selector is
needed. It ships plugin messages in Brazilian Portuguese (`pt_BR`),
Spanish (`es`), French (`fr`), German (`de`), Italian (`it`), Korean (`ko`) and
Japanese (`ja`), alongside the English source. This includes the viewer,
legend, tooltips, loading/error messages, attribution and gallery counts.
These are initial translations; native-speaker copy review remains welcome.
Place names, IDs, taxonomy values, licence codes and upstream API error details
remain source data.

Set the language in JOSM Preferences → Display → Language and restart JOSM.
The installed plugin uses the same locale. English remains the fallback for
unsupported languages and future untranslated messages.

## Maintain translations

1. Run `scripts/extract-translations.sh` after editing Java UI strings. This
   refreshes `po/fotoshi.pot` and the readable [English list](TRANSLATION_STRINGS.md).
2. Merge template changes into the seven `po/*.po` catalogues with `msgmerge`.
   Review changed/fuzzy messages. Preserve `{0}`, `{1}`, doubled apostrophes
   (`''`, Java MessageFormat), brands, IDs, licence codes and URLs.
3. Run `scripts/compile-translations.sh`. It requires gettext and Perl
   `Term::ReadKey`, validates the catalogues with `msgfmt`, and uses the
   checksum-pinned official JOSM `i18n.pl` compiler. Commit the paired
   `src/main/resources/data/en.lang` and all seven locale files together.
4. `build.sh test` packages the resources and verifies actual JOSM lookups for
   all seven locales, Unicode, gallery plurals, attribution placeholders and
   the English fallback. Ordinary builds do not require gettext or Perl.
5. Review rendered UI using `FOTOSHI_GUI_LANGUAGE=de FOTOSHI_GUI_MAIN=InstallSmoke
   scripts/gui-smoke.sh` in a graphical session; repeat for other locales.
   Check long controls, glyphs, and gallery/error states. The full live-photo
   smoke uses English locators and should retain its default language.

Korean and Japanese use one grammatical plural form; gallery ranges retain
both endpoints. French/Brazilian Portuguese use their respective plural rules.
JOSM also needs suitable system fonts to render Korean and Japanese glyphs.

The legend identifies the photographed **place’s source**, independently of
its photographer and licence: orange circles for OpenStreetMap, orange
diamonds for Fotoshi contributors, and blue squares for Overture Maps.

Reference: https://josm.openstreetmap.de/wiki/DevelopersGuide/DevelopingPlugins#Translatingaplugin
