#!/usr/bin/env bash
set -u

PACKAGE="com.lilybloom.music"
ACTIVITY="$PACKAGE/.MainActivity"
OUT="emulator-evidence"
mkdir -p "$OUT/screenshots" "$OUT/hierarchy"
SUMMARY="$OUT/summary.txt"
: > "$SUMMARY"

note() {
  printf '%s\n' "$*" | tee -a "$SUMMARY"
}

finish() {
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  adb shell dumpsys activity activities > "$OUT/activity.txt" 2>/dev/null || true
  adb shell dumpsys package "$PACKAGE" > "$OUT/package.txt" 2>/dev/null || true
  if grep -E "FATAL EXCEPTION|Process: $PACKAGE.*has died|ANR in $PACKAGE" "$OUT/logcat.txt" >/dev/null 2>&1; then
    note "FAIL fatal logcat entry found"
    grep -E -C 8 "FATAL EXCEPTION|Process: $PACKAGE.*has died|ANR in $PACKAGE" \
      "$OUT/logcat.txt" > "$OUT/fatal.txt" || true
    return 1
  fi
  if ! adb shell pidof "$PACKAGE" >/dev/null 2>&1; then
    note "FAIL app process is not running at finish"
    return 1
  fi
  note "PASS app process alive and no fatal logcat entry"
  return 0
}
trap 'status=$?; finish; finish_status=$?; if [ "$status" -eq 0 ]; then exit "$finish_status"; else exit "$status"; fi' EXIT

shot() {
  local name="$1"
  sleep "${2:-2}"
  adb exec-out screencap -p > "$OUT/screenshots/$name.png" 2>/dev/null || true
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || true
  adb pull /sdcard/window_dump.xml "$OUT/hierarchy/$name.xml" >/dev/null 2>&1 || true
  note "SHOT $name"
}

tap_label() {
  local label="$1"
  local exact="${2:-0}"
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml "$OUT/hierarchy/current.xml" >/dev/null 2>&1 || return 1
  local point
  point="$(python3 - "$OUT/hierarchy/current.xml" "$label" "$exact" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

path, label, exact = sys.argv[1], sys.argv[2].casefold(), sys.argv[3] == "1"
try:
    root = ET.parse(path).getroot()
except Exception:
    raise SystemExit(1)
matches = []
for node in root.iter("node"):
    values = [node.attrib.get("text", ""), node.attrib.get("content-desc", "")]
    hit = any(v.casefold() == label for v in values) if exact else any(label in v.casefold() for v in values)
    if not hit:
        continue
    bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
    if not bounds:
        continue
    x1, y1, x2, y2 = map(int, bounds.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    clickable = node.attrib.get("clickable") == "true"
    matches.append((0 if clickable else 1, (y2 - y1) * (x2 - x1), (x1 + x2) // 2, (y1 + y2) // 2))
if not matches:
    raise SystemExit(1)
matches.sort()
print(matches[0][2], matches[0][3])
PY
)" || return 1
  note "TAP $label at $point"
  adb shell input tap $point
  sleep 2
}

tap_bottom() {
  local fraction="$1"
  local size width height x y
  size="$(adb shell wm size | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)"
  width="${size%% *}"; height="${size##* }"
  x="$(python3 -c "print(int($width * $fraction))")"
  y="$(python3 -c "print(int($height * 0.945))")"
  note "TAP bottom fraction $fraction at $x $y"
  adb shell input tap "$x" "$y"
  sleep 3
}

APK="$(find app/build/outputs/apk/prod/debug -name '*x86_64*.apk' | head -1)"
if [ -z "$APK" ]; then
  APK="$(find app/build/outputs/apk/prod/debug -name '*universal*.apk' | head -1)"
fi
if [ -z "$APK" ]; then
  note "FAIL x86_64 or universal debug APK not found"
  exit 1
fi
note "APK $APK"
adb wait-for-device
adb shell getprop ro.build.version.sdk | tee "$OUT/api.txt"
adb shell getprop ro.product.cpu.abi | tee "$OUT/abi.txt"
adb install -r -g "$APK" | tee "$OUT/install.txt"
adb shell pm grant "$PACKAGE" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell pm grant "$PACKAGE" android.permission.READ_MEDIA_AUDIO >/dev/null 2>&1 || true
adb shell pm grant "$PACKAGE" android.permission.RECORD_AUDIO >/dev/null 2>&1 || true
adb logcat -c || true
adb shell am start -W -n "$ACTIVITY" | tee "$OUT/launch.txt"
sleep 8
shot 01-home 1

# Onboarding and permission sheets vary by first-run state. Dismiss only
# explicit safe labels, then keep evidence of the resulting Home surface.
for label in "Continue" "Get started" "Skip" "Not now" "Allow" "Done"; do
  if tap_label "$label" 1; then
    shot "01-home-after-$label" 1
  fi
done
shot 02-home-ready 1

if tap_label "Search" 1; then
  shot 03-search 1
else
  tap_bottom 0.50
  shot 03-search-fallback 1
fi

# Search a stable Japanese track. Network failure is recorded, not hidden;
# later surfaces still get screenshots and logcat evidence.
tap_label "Artists, Songs, Lyrics and More" 0 || tap_label "Search" 0 || true
adb shell input text "Koiiro%20Mosawo"
adb shell input keyevent 66
sleep 10
shot 04-search-results 1
if tap_label "Koiiro" 0; then
  sleep 12
  shot 05-player 1
else
  note "WARN search result Koiiro not tappable; player evidence is current surface"
  shot 05-player-unavailable 1
fi

# Expand mini player when present, then long-press artwork for Glass Stage.
adb shell input swipe 540 2100 540 900 450
sleep 3
shot 06-player-expanded 1
adb shell input swipe 540 760 540 760 900
sleep 3
shot 07-player-mode-menu 1
if tap_label "Glass Stage" 0; then
  sleep 5
  shot 08-glass-stage 1
  if tap_label "Video" 1; then
    sleep 15
    shot 09-glass-stage-video 1
    shot 10-glass-stage-video-later 5
  else
    note "WARN Video control not found in Glass Stage"
  fi
  if tap_label "Romanization" 0; then
    sleep 8
    shot 11-glass-stage-romanization 1
  else
    note "WARN Romanization control not found"
  fi
  if tap_label "Translate" 0; then
    sleep 8
    shot 12-glass-stage-translate 1
  else
    note "WARN Translate control not found"
  fi
  adb shell input keyevent 4
  sleep 3
else
  note "WARN Glass Stage entry not found from player"
fi

adb shell input keyevent 4
sleep 2
if tap_label "Library" 1; then
  shot 13-library 1
else
  tap_bottom 0.82
  shot 13-library-fallback 1
fi

if tap_label "Home" 1; then
  shot 14-home-return 1
else
  tap_bottom 0.18
  shot 14-home-return-fallback 1
fi

# Settings is reached through the profile/settings affordance when exposed;
# hierarchy evidence makes a missed route visible instead of silent.
if tap_label "Settings" 1; then
  shot 15-settings 1
  tap_label "Appearance" 0 || true
  shot 16-settings-appearance 1
  if tap_label "Ambient" 0; then
    shot 17-ambient-settings 1
    tap_label "Customize" 0 || tap_label "Preview" 0 || true
    shot 18-ambient-customize 1
  else
    note "WARN Ambient settings entry not found"
  fi
else
  note "WARN Settings entry not found on Home"
  shot 15-settings-unavailable 1
fi

note "DONE emulator smoke route"
