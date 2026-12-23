# Build and distribution

See [README](../README.md) for installation. Build a named preview with:

```sh
FOTOSHI_PLUGIN_VERSION=0.1.0-preview.1 ./build.sh test
./scripts/package-tester.sh
```

`dist/fotoshi.jar` is the catalogue filename. `dist/fotoshi_official.jar` is an
identical compatibility asset for preview testers; install only one.

The tester ZIP contains the JAR, install instructions, licence notices, checksums
and corresponding source ZIP. It contains no screenshots, caches or dev notes.
Share the ZIP and its accompanying checksum. `package-source.sh` packages tracked current source plus new source files;
it excludes Git history, caches, build outputs and generated screenshots. Inspect
both archives before distribution. Do not distribute a JOSM host JAR.

Before a stable release, test installed-JAR behavior on Linux, Windows and macOS;
review translations and accessibility; test real galleries, loading failures,
OCR and Undo. Check the service contract against the intended API deployment.
Local compilation does not satisfy these acceptance checks.

Workflows are manual-only and package artifacts without publishing releases.
Plugin catalogue registration is a separate maintainer task; follow the
[JOSM plugin development guide](https://josm.openstreetmap.de/wiki/DevelopersGuide/DevelopingPlugins).
