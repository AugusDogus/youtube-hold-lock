#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
mkdir -p deps
dependency=deps/morphe-desktop-2.6.3-all.jar
if [[ ! -f "$dependency" ]]; then
  curl --fail --location --retry 3 \
    https://github.com/MorpheApp/morphe-desktop/releases/download/v2.6.3/morphe-desktop-2.6.3-all.jar \
    --output "$dependency"
fi
echo '21f8c7a3f92a809d1d0f1927e6cd132eb3c0b5cc044341f55a3892ae90254628  deps/morphe-desktop-2.6.3-all.jar' | sha256sum --check
