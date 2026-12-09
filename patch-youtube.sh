#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
if [[ $# -ne 3 ]]; then
  echo "Usage: ./patch-youtube.sh MORPHE_PATCHES.mpp INPUT.apk|.apkm|.xapk OUTPUT.apk" >&2
  exit 2
fi
if [[ -e "$3" ]]; then
  echo "Output already exists: $3. Choose a new output path." >&2
  exit 2
fi
# Morphe's Hold gesture handles the same long press, so it is left out.
java -Xmx2g -jar deps/morphe-desktop-2.5.0-all.jar patch \
  --patches "$1" --disable 'Hold gesture' \
  --patches patches/build/libs/youtube-hold-lock-1.0.1.mpp \
  --unsigned --out "$3" "$2"
