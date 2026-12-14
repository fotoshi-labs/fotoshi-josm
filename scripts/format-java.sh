#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .cache
formatter=.cache/google-java-format.jar
if [ ! -f "$formatter" ]; then
  curl -fLsS https://repo.maven.apache.org/maven2/com/google/googlejavaformat/google-java-format/1.24.0/google-java-format-1.24.0-all-deps.jar -o "$formatter"
fi
if command -v sha256sum >/dev/null 2>&1; then hash_command=sha256sum; else hash_command='shasum -a 256'; fi
echo '812f805f58112460edf01bf202a8e61d0fd1f35c0d4fabd54220640776ec57a1  .cache/google-java-format.jar' | $hash_command -c -
while IFS= read -r file; do
  java -jar "$formatter" --replace "$file"
done < <(find src -name '*.java')
