#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
mkdir -p deps
dependency=deps/morphe-desktop-2.5.0-all.jar
if [[ ! -f "$dependency" ]]; then
  curl --fail --location --retry 3 \
    https://github.com/MorpheApp/morphe-desktop/releases/download/v2.5.0/morphe-desktop-2.5.0-all.jar \
    --output "$dependency"
fi
echo 'd64bb96a1a1e831225783787e1fedf5df6e3a61a9022c86d1a542432c97046be  deps/morphe-desktop-2.5.0-all.jar' | sha256sum --check
