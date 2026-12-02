#!/usr/bin/env bash
set -euo pipefail
adapter=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}
android="$sdk/platforms/android-37.0/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes" "$work/dex"
javac --release 8 -cp "$android" -d "$work/classes" "$adapter/ArmbatInputAdapter.java"
jar cf "$work/adapter.jar" -C "$work/classes" .
"$sdk/build-tools/36.0.0/d8" --min-api 24 --lib "$android" --output "$work/dex" "$work/adapter.jar"
install -m 644 "$work/dex/classes.dex" "$adapter/../payload/assets/pv7-armbat-input.dex"
