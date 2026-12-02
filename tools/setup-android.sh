#!/usr/bin/env bash
# Installs a self-contained Android toolchain on drive L: only.
# C: must stay untouched, so the SDK, Gradle distribution and Gradle home
# (the big caches) all live under /l/tools.
#
# Sources: dl.google.com is unreachable/404 here, so the Tencent mirror of
# Google's repository is used for SDK packages and Aliyun for Maven artifacts.
set -euo pipefail

ROOT=/l/tools
SDK=$ROOT/android-sdk
MIRROR=https://mirrors.cloud.tencent.com/AndroidSDK

CMDLINE=commandlinetools-win-11076708_latest.zip
PLATFORM=platform-35_r02.zip
BUILDTOOLS=build-tools_r35_windows.zip
PLATFORMTOOLS=platform-tools-latest-windows.zip
GRADLE=gradle-8.9-bin.zip

mkdir -p "$ROOT/_dl" "$SDK"

fetch() {
  local name=$1 url=$2
  if [ -s "$ROOT/_dl/$name" ]; then
    echo "  cached  $name"
    return
  fi
  echo "  fetch   $name"
  curl -fL --retry 3 --retry-delay 2 -o "$ROOT/_dl/$name.part" "$url"
  mv "$ROOT/_dl/$name.part" "$ROOT/_dl/$name"
}

# Unpacks an archive whose single top-level folder is named after the API
# level (android-35, android-15, ...) into the exact path AGP expects.
unpack_into() {
  local zip=$1 dest=$2 tmp=$ROOT/_unpack
  rm -rf "$tmp"; mkdir -p "$tmp" "$dest"
  unzip -q "$ROOT/_dl/$zip" -d "$tmp"
  local entries=()
  while IFS= read -r line; do entries+=("$line"); done < <(ls -A "$tmp")
  if [ "${#entries[@]}" -eq 1 ] && [ -d "$tmp/${entries[0]}" ]; then
    cp -r "$tmp/${entries[0]}/." "$dest"/
  else
    cp -r "$tmp/." "$dest"/
  fi
  rm -rf "$tmp"
}

echo "== 1/5 download (mirror: $MIRROR) =="
fetch "$CMDLINE"      "$MIRROR/$CMDLINE"
fetch "$PLATFORM"     "$MIRROR/$PLATFORM"
fetch "$BUILDTOOLS"   "$MIRROR/$BUILDTOOLS"
fetch "$PLATFORMTOOLS" "$MIRROR/$PLATFORMTOOLS"
fetch "$GRADLE"       "https://services.gradle.org/distributions/$GRADLE"

echo "== 2/5 unpack =="
unpack_into "$CMDLINE"      "$SDK/cmdline-tools/latest"
unpack_into "$PLATFORM"     "$SDK/platforms/android-35"
unpack_into "$BUILDTOOLS"   "$SDK/build-tools/35.0.0"
unpack_into "$PLATFORMTOOLS" "$SDK/platform-tools"

echo "== 3/5 gradle =="
if [ ! -x "$ROOT/gradle-8.9/bin/gradle" ]; then
  rm -rf "$ROOT/gradle-8.9" "$ROOT/_gradle_tmp"
  mkdir -p "$ROOT/_gradle_tmp"
  unzip -q "$ROOT/_dl/$GRADLE" -d "$ROOT/_gradle_tmp"
  mv "$ROOT/_gradle_tmp/gradle-8.9" "$ROOT/gradle-8.9"
  rm -rf "$ROOT/_gradle_tmp"
fi

echo "== 4/5 sdk licenses =="
mkdir -p "$SDK/licenses"
cat > "$SDK/licenses/android-sdk-license" <<'EOF'
8933bad161af4178b1185d1a37fbf41ea5269c55
d56f5187479451eabf01fb78af6dfcb131a6481e
24333f8a63b6825ea9c5514f83c2829b004d1fee
EOF

echo "== 5/5 verify =="
fail=0
check() { if [ -e "$1" ]; then echo "  ok   $1"; else echo "  MISSING  $1"; fail=1; fi; }
check "$SDK/platforms/android-35/android.jar"
check "$SDK/platforms/android-35/source.properties"
check "$SDK/build-tools/35.0.0/aapt2.exe"
check "$SDK/build-tools/35.0.0/source.properties"
check "$SDK/platform-tools/adb.exe"
check "$SDK/cmdline-tools/latest/bin/sdkmanager.bat"
check "$ROOT/gradle-8.9/bin/gradle"
echo
cat "$SDK/platforms/android-35/source.properties" 2>/dev/null | head -4
cat "$SDK/build-tools/35.0.0/source.properties" 2>/dev/null | head -4
du -sh "$SDK" "$ROOT/gradle-8.9" 2>/dev/null
[ "$fail" -eq 0 ] && echo "TOOLCHAIN READY" || { echo "TOOLCHAIN INCOMPLETE"; exit 1; }
