#!/usr/bin/env bash
# Regression checks for Debug & Release APKs in CI:
# 1. Debug APK must use .debug applicationIdSuffix so it never collides with signed Release APKs.
# 2. Release APK must use com.psi.proofmewrong, pass apksigner verify, have minSdk >= 28,
#    and stay under 25 MB (minified/shrunk) so it installs on low-storage devices.
set -euo pipefail

AAPT="${AAPT:-$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/aapt 2>/dev/null | sort -V | tail -n1)}"
APKSIGNER="${APKSIGNER:-$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n1)}"

if [ -z "$AAPT" ] || [ -z "$APKSIGNER" ]; then
  echo "ERROR: aapt or apksigner not found" >&2
  exit 1
fi

if [ -n "${DEBUG_APK:-}" ] && [ -f "$DEBUG_APK" ]; then
  dbg_pkg=$("$AAPT" dump badging "$DEBUG_APK" | sed -n "s/.*package: name='\([^']*\)'.*/\1/p")
  echo "Debug APK package: $dbg_pkg"
  if [ "$dbg_pkg" != "com.psi.proofmewrong.debug" ]; then
    echo "ERROR: Debug APK must have package com.psi.proofmewrong.debug (got '$dbg_pkg')" >&2
    exit 1
  fi
fi

if [ -n "${RELEASE_APK:-}" ] && [ -f "$RELEASE_APK" ]; then
  rel_badging=$("$AAPT" dump badging "$RELEASE_APK")
  rel_pkg=$(echo "$rel_badging" | sed -n "s/.*package: name='\([^']*\)'.*/\1/p")
  rel_vcode=$(echo "$rel_badging" | sed -n "s/.*versionCode='\([^']*\)'.*/\1/p")
  rel_minsdk=$(echo "$rel_badging" | sed -n "s/.*sdkVersion:'\([^']*\)'.*/\1/p")
  rel_size=$(stat -c%s "$RELEASE_APK")

  echo "Release APK: pkg=$rel_pkg versionCode=$rel_vcode minSdk=$rel_minsdk size=${rel_size}B"

  if [ "$rel_pkg" != "com.psi.proofmewrong" ]; then
    echo "ERROR: Release APK must have package com.psi.proofmewrong (got '$rel_pkg')" >&2
    exit 1
  fi
  if [ -z "$rel_minsdk" ] || [ "$rel_minsdk" -lt 28 ]; then
    echo "ERROR: Release minSdk must be >= 28 (got '$rel_minsdk')" >&2
    exit 1
  fi
  if [ "$rel_size" -gt 26214400 ]; then
    echo "ERROR: Release APK too large (${rel_size}B > 25MB); ensure minifyEnabled/shrinkResources are active" >&2
    exit 1
  fi

  "$APKSIGNER" verify --verbose "$RELEASE_APK"
fi

echo "APK regression checks PASSED."
