#!/usr/bin/env bash
# Fails if R8 stripped the constructor of any class Android or a library creates by reflection from the
# manifest (activities, services, receivers, providers, startup initializers, ML Kit/Firebase registrars).
# Unit tests run unshrunk code, so they can't catch this; Glint 1.0.0-1.0.2 crashed on the camera because of it.
# Usage: tools/check_release_apk.sh <apk> <merged AndroidManifest.xml>
set -euo pipefail
APK="$1"; MANIFEST="$2"
AA="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}/cmdline-tools/latest/bin/apkanalyzer"
DEX=$(mktemp)
"$AA" dex packages --defined-only "$APK" > "$DEX"
fail=0
{
  grep -oE 'android:name="[A-Za-z0-9_.$]+"' "$MANIFEST" | cut -d'"' -f2
  grep -oE 'android:value="[A-Za-z0-9_.$]+"' "$MANIFEST" | cut -d'"' -f2
  grep -oE 'components:[A-Za-z0-9_.$]+' "$MANIFEST" | cut -d: -f2
} | sort -u | while read -r c; do
  # Only concrete classes defined in the APK (skips permissions, interfaces, framework classes).
  grep -qE "^C .*	${c//$/\\$}\$" "$DEX" || continue
  grep -qE "^M .*	${c//$/\\$} (public |abstract )*<init>\(" "$DEX" && continue
  # Interfaces have no constructor and are fine.
  case "$c" in com.google.firebase.components.ComponentRegistrar) continue;; esac
  echo "::error::R8 removed the constructor of $c (created by reflection). Add a -keep rule with { <init>(); }."
  echo 1 > "$DEX.fail"
done
[ -f "$DEX.fail" ] && { rm -f "$DEX" "$DEX.fail"; exit 1; }
rm -f "$DEX"; echo "OK: every reflectively-created class kept its constructor."
