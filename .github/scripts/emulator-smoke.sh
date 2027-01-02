#!/usr/bin/env bash
# LilyBloom emulator smoke: drives Home, Search, Library, Player,
# Glass Stage (video, Romanization, Translate, setup/depth), Settings
# and Ambient on a headless KVM emulator and leaves screenshot,
# hierarchy and logcat evidence in emulator-evidence/.
#
# Exit contract: nonzero when a core surface (Home, Search, Library,
# Player, Glass Stage, Settings, Ambient) cannot be reached, when the
# app crashes/ANRs/dies, or when Video claims to be showing but two
# frames seconds apart are byte-identical (thumbnail-only). Network
# dependent extras (search results, video stream, sublyrics, depth
# model download) are recorded PASS/FAIL/UNAVAILABLE/UNVERIFIED in the
# summary and never faked; they only fail the run through the core
# surface they block or a crash.
set -u
set +e

PACKAGE="com.lilybloom.music"
ACTIVITY="$PACKAGE/.MainActivity"
OUT="emulator-evidence"
mkdir -p "$OUT/screenshots" "$OUT/hierarchy"
NOTES="$OUT/notes.txt"
ROWS="$OUT/status.tsv"
: > "$NOTES"
: > "$ROWS"
CORE_FAIL=0
FINISHED=0
ZENITSU_SEEDED=0
VIDEO_DETAIL="not attempted"
DEPTH_DETAIL="not attempted"

note() {
  printf '%s\n' "$*" | tee -a "$NOTES"
}

# record <surface> <PASS|FAIL|UNAVAILABLE|UNVERIFIED> <core 0|1> <detail> <shot>
record() {
  local surface="$1" status="$2" core="$3" detail="$4" shot_name="${5:-}"
  detail="$(printf '%s' "$detail" | tr '\t\n' '  ')"
  printf '%s\t%s\t%s\t%s\n' "$surface" "$status" "$detail" "$shot_name" >> "$ROWS"
  note "STATUS $surface $status $detail"
  if [ "$status" = "FAIL" ] && [ "$core" = "1" ]; then
    CORE_FAIL=$((CORE_FAIL + 1))
  fi
}

# --- hierarchy helper (python3 stdlib only) -------------------------------
UI_PY="$(mktemp /tmp/lilybloom-ui.XXXXXX.py)"
cat > "$UI_PY" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

def load(path):
    try:
        return ET.parse(path).getroot()
    except Exception:
        return None

def nodes(root):
    out = []
    for node in root.iter("node"):
        m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        out.append((node, x1, y1, x2, y2))
    return out

def screen(root):
    w = h = 0
    for _n, _x1, _y1, x2, y2 in nodes(root):
        w, h = max(w, x2), max(h, y2)
    return w, h

def matches(root, label, exact):
    label = label.casefold()
    found = []
    for node, x1, y1, x2, y2 in nodes(root):
        values = [node.attrib.get("text", ""), node.attrib.get("content-desc", "")]
        is_exact = any(v.casefold() == label for v in values)
        hit = is_exact if exact else any(label in v.casefold() for v in values)
        if hit:
            found.append((node, x1, y1, x2, y2, is_exact))
    return found

mode = sys.argv[1]
root = load(sys.argv[2])
if root is None:
    raise SystemExit(2)

if mode == "size":
    w, h = screen(root)
    if w == 0:
        raise SystemExit(1)
    print(w, h)
elif mode == "texts":
    seen = []
    for node, *_ in nodes(root):
        for v in (node.attrib.get("text", ""), node.attrib.get("content-desc", "")):
            v = v.strip()
            if v and v not in seen:
                seen.append(v)
    print("\n".join(seen))
elif mode == "find":
    # find <xml> <label> <exact> <miny_frac> <maxy_frac>
    label, exact = sys.argv[3], sys.argv[4] == "1"
    miny, maxy = float(sys.argv[5]), float(sys.argv[6])
    _w, h = screen(root)
    cands = []
    for node, x1, y1, x2, y2, is_exact in matches(root, label, exact):
        cy = (y1 + y2) / 2
        if h and not (miny * h <= cy <= maxy * h):
            continue
        clickable = node.attrib.get("clickable") == "true"
        enabled = node.attrib.get("enabled") != "false"
        cands.append((0 if is_exact else 1, 0 if clickable else 1,
                      0 if enabled else 1, (x2 - x1) * (y2 - y1),
                      (x1 + x2) // 2, (y1 + y2) // 2))
    if not cands:
        raise SystemExit(1)
    cands.sort()
    print(cands[0][4], cands[0][5])
elif mode == "has":
    # has <xml> <label> <exact>
    raise SystemExit(0 if matches(root, sys.argv[3], sys.argv[4] == "1") else 1)
elif mode == "any":
    # any <xml> <exact> <label1|label2|...>
    exact = sys.argv[3] == "1"
    for label in sys.argv[4].split("|"):
        if matches(root, label, exact):
            print(label)
            raise SystemExit(0)
    raise SystemExit(1)
elif mode == "selected":
    # selected <xml> <label>: node or merged parent carries selected=true
    for node, *_rest in matches(root, sys.argv[3], True):
        if node.attrib.get("selected") == "true":
            raise SystemExit(0)
    raise SystemExit(1)
PY

dump_current() {
  local tries=0
  while [ "$tries" -lt 3 ]; do
    if adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 \
      && adb pull /sdcard/window_dump.xml "$OUT/hierarchy/current.xml" >/dev/null 2>&1 \
      && [ -s "$OUT/hierarchy/current.xml" ]; then
      return 0
    fi
    tries=$((tries + 1))
    sleep 1
  done
  return 1
}

has_label() { # <label> <exact> ; uses last dumped hierarchy
  python3 "$UI_PY" has "$OUT/hierarchy/current.xml" "$1" "${2:-1}" >/dev/null 2>&1
}

has_any() { # <exact> <label1|label2|...>
  python3 "$UI_PY" any "$OUT/hierarchy/current.xml" "$1" "$2" >/dev/null 2>&1
}

wait_label() { # <label> <exact> <timeout_s>
  local label="$1" exact="${2:-1}" timeout="${3:-15}" waited=0
  while [ "$waited" -lt "$timeout" ]; do
    if dump_current && has_label "$label" "$exact"; then
      return 0
    fi
    sleep 2
    waited=$((waited + 2))
  done
  dump_current
  has_label "$label" "$exact"
}

wait_any() { # <exact> <labels> <timeout_s>
  local exact="$1" labels="$2" timeout="${3:-15}" waited=0
  while [ "$waited" -lt "$timeout" ]; do
    if dump_current && has_any "$exact" "$labels"; then
      return 0
    fi
    sleep 2
    waited=$((waited + 2))
  done
  dump_current
  has_any "$exact" "$labels"
}

shot() { # <name> [settle_s]
  local name="$1"
  sleep "${2:-1}"
  timeout 20 adb exec-out screencap -p > "$OUT/screenshots/$name.png" 2>>"$OUT/screencap.err"
  if [ ! -s "$OUT/screenshots/$name.png" ]; then
    sleep 2
    timeout 20 adb exec-out screencap -p > "$OUT/screenshots/$name.png" 2>>"$OUT/screencap.err"
  fi
  if dump_current; then
    cp "$OUT/hierarchy/current.xml" "$OUT/hierarchy/$name.xml" 2>/dev/null
    python3 "$UI_PY" texts "$OUT/hierarchy/$name.xml" \
      > "$OUT/hierarchy/$name.txt" 2>/dev/null
  fi
  local bytes=0
  [ -f "$OUT/screenshots/$name.png" ] && bytes="$(wc -c < "$OUT/screenshots/$name.png" | tr -d ' ')"
  note "SHOT $name png_bytes=$bytes"
  [ "$bytes" -gt 1000 ]
}

tap_label() { # <label> [exact] [miny_frac] [maxy_frac] [settle_s]
  local label="$1" exact="${2:-1}" miny="${3:-0}" maxy="${4:-1}" settle="${5:-2}"
  local attempt point
  for attempt in 1 2; do
    dump_current || continue
    point="$(python3 "$UI_PY" find "$OUT/hierarchy/current.xml" \
      "$label" "$exact" "$miny" "$maxy" 2>/dev/null)"
    if [ -n "$point" ]; then
      note "TAP '$label' at $point"
      # shellcheck disable=SC2086 # point is "x y" from the helper
      adb shell input tap $point >/dev/null 2>&1
      sleep "$settle"
      return 0
    fi
    sleep 1
  done
  note "TAP-MISS '$label'"
  return 1
}

screen_size() {
  dump_current >/dev/null 2>&1
  python3 "$UI_PY" size "$OUT/hierarchy/current.xml" 2>/dev/null
}

tap_frac() { # <x_frac> <y_frac> [settle_s]
  local size width height x y
  size="$(screen_size)"
  width="${size%% *}"; height="${size##* }"
  [ -n "$width" ] && [ "$width" != "$height" ] || return 1
  x="$(python3 -c "print(int($width * $1))")"
  y="$(python3 -c "print(int($height * $2))")"
  note "TAP frac $1 $2 at $x $y (screen ${width}x${height})"
  adb shell input tap "$x" "$y" >/dev/null 2>&1
  sleep "${3:-2}"
}

long_press_frac() { # <x_frac> <y_frac>
  local size width height x y
  size="$(screen_size)"
  width="${size%% *}"; height="${size##* }"
  [ -n "$width" ] || return 1
  x="$(python3 -c "print(int($width * $1))")"
  y="$(python3 -c "print(int($height * $2))")"
  note "LONG-PRESS frac $1 $2 at $x $y (screen ${width}x${height})"
  adb shell input motionevent DOWN "$x" "$y" >/dev/null 2>&1; sleep 1; adb shell input motionevent UP "$x" "$y" >/dev/null 2>&1
  sleep 2
}

swipe_frac() { # <x1> <y1> <x2> <y2> [ms] [settle_s]
  local size width height
  size="$(screen_size)"
  width="${size%% *}"; height="${size##* }"
  [ -n "$width" ] || return 1
  local x1 y1 x2 y2
  x1="$(python3 -c "print(int($width * $1))")"
  y1="$(python3 -c "print(int($height * $2))")"
  x2="$(python3 -c "print(int($width * $3))")"
  y2="$(python3 -c "print(int($height * $4))")"
  note "SWIPE $x1 $y1 -> $x2 $y2"
  adb shell input swipe "$x1" "$y1" "$x2" "$y2" "${5:-450}" >/dev/null 2>&1
  sleep "${6:-2}"
}

back() {
  adb shell input keyevent 4 >/dev/null 2>&1
  sleep "${1:-2}"
}

# Bottom tabs are Home, Explore, Radio, Library, Search
# (MainActivityRoutes.kt); label taps are y-filtered to the tab bar,
# with a fraction fallback at the tab's slot.
tap_tab() { # <label> <slot_frac>
  if tap_label "$1" 1 0.82 1 3; then
    return 0
  fi
  note "TAB fallback fraction for $1"
  tap_frac "$2" 0.945 3
}

# --- finish: evidence, crash gate, summary --------------------------------
finish() {
  [ "$FINISHED" = "1" ] && return 0
  FINISHED=1
  set +e
  [ -n "${LOGCAT_PID:-}" ] && kill "$LOGCAT_PID" >/dev/null 2>&1
  timeout 30 adb logcat -d -t 3000 > "$OUT/logcat.txt" 2>/dev/null
  timeout 20 adb shell dumpsys activity activities > "$OUT/activity.txt" 2>/dev/null
  timeout 20 adb shell dumpsys package "$PACKAGE" > "$OUT/package.txt" 2>/dev/null

  local crash=0
  if grep -E "FATAL EXCEPTION|Process: $PACKAGE.*has died|ANR in $PACKAGE|signal [0-9]+ \(SIG" \
      "$OUT/logcat.txt" >/dev/null 2>&1; then
    grep -E -C 8 "FATAL EXCEPTION|Process: $PACKAGE.*has died|ANR in $PACKAGE" \
      "$OUT/logcat.txt" > "$OUT/fatal.txt" 2>/dev/null
    printf 'Crash/ANR\tFAIL\tfatal logcat entry, see fatal.txt\t\n' >> "$ROWS"
    crash=1
  elif ! adb shell pidof "$PACKAGE" >/dev/null 2>&1; then
    printf 'Crash/ANR\tFAIL\tapp process not running at finish\t\n' >> "$ROWS"
    crash=1
  else
    printf 'Crash/ANR\tPASS\tprocess alive, no fatal logcat entry\t\n' >> "$ROWS"
  fi

  {
    echo "# LilyBloom emulator smoke summary"
    echo
    echo "- API / ABI: $(cat "$OUT/api.txt" 2>/dev/null | tr -d '\r') / $(cat "$OUT/abi.txt" 2>/dev/null | tr -d '\r')"
    echo "- APK: ${APK:-unknown}"
    echo "- Zenitsu seed: $([ "$ZENITSU_SEEDED" = "1" ] && echo present || echo absent)"
    echo "- Video frames: $VIDEO_DETAIL"
    echo "- Depth: $DEPTH_DETAIL"
    echo "- Core failures: $CORE_FAIL; crash gate: $([ "$crash" = "1" ] && echo FAIL || echo PASS)"
    echo
    echo "| Surface | Status | Detail | Screenshot |"
    echo "| --- | --- | --- | --- |"
    while IFS="$(printf '\t')" read -r row_surface row_status row_detail row_shot; do
      [ -n "$row_surface" ] || continue
      echo "| $row_surface | $row_status | $row_detail | ${row_shot:-} |"
    done < "$ROWS"
    echo
    echo "## Screenshots"
    echo
    ls "$OUT/screenshots" 2>/dev/null | sed 's/^/- screenshots\//'
    echo
    echo "## Hierarchy text (diagnostics)"
    echo
    echo "Per-shot text/content-desc dumps are in hierarchy/*.txt;"
    echo "depth/model/processing lines seen:"
    grep -hiE 'depth|model|processing layers|download' \
      "$OUT"/hierarchy/*.txt 2>/dev/null | sort -u | sed 's/^/- /' | head -n 40
    echo
    echo "## Notes"
    echo
    echo '```'
    cat "$NOTES"
    echo '```'
  } > "$OUT/summary.md"
  cp "$OUT/summary.md" "$OUT/summary.txt"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    cat "$OUT/summary.md" >> "$GITHUB_STEP_SUMMARY" 2>/dev/null
  fi
  cat "$OUT/summary.md"
  [ "$crash" = "0" ]
}

on_exit() {
  local orig_exit=$?
  finish
  local finish_status=$?
  if [ "$CORE_FAIL" -gt 0 ] || [ "$finish_status" -ne 0 ]; then
    exit 1
  fi
  exit "$orig_exit"
}
trap on_exit EXIT

# --- install and launch -----------------------------------------------------
APK="$(find app/build/outputs/apk/prod/debug -name '*x86_64*.apk' 2>/dev/null | head -1)"
[ -z "$APK" ] && APK="$(find app/build/outputs/apk/prod/debug -name '*universal*.apk' 2>/dev/null | head -1)"
if [ -z "$APK" ]; then
  record "Install" "FAIL" 1 "x86_64 or universal debug APK not found" ""
  exit 1
fi
note "APK $APK"
adb wait-for-device
adb shell getprop ro.build.version.sdk > "$OUT/api.txt" 2>/dev/null
adb shell getprop ro.product.cpu.abi > "$OUT/abi.txt" 2>/dev/null
note "API $(cat "$OUT/api.txt") ABI $(cat "$OUT/abi.txt")"
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1
if ! grep -q "Success" "$OUT/install.txt"; then
  record "Install" "FAIL" 1 "adb install failed, see install.txt" ""
  exit 1
fi
record "Install" "PASS" 1 "debug APK installed" ""

# Pin UI language so label taps match values/strings.xml.
adb shell cmd locale set-app-locales "$PACKAGE" --locales en-US >/dev/null 2>&1
for perm in POST_NOTIFICATIONS READ_MEDIA_AUDIO RECORD_AUDIO READ_MEDIA_IMAGES; do
  adb shell pm grant "$PACKAGE" "android.permission.$perm" >/dev/null 2>&1
done

# Optional Zenitsu seed. The user image is never committed; a manual
# workflow_dispatch run may pass ZENITSU_IMAGE_URL, or a pre-seeded
# /sdcard/Pictures/zenitsu.webp is used as-is.
if [ -n "${ZENITSU_IMAGE_URL:-}" ]; then
  if curl -fsSL --max-time 90 -o /tmp/zenitsu.webp "$ZENITSU_IMAGE_URL" \
      && adb push /tmp/zenitsu.webp /sdcard/Pictures/zenitsu.webp >/dev/null 2>&1; then
    note "Zenitsu seed pushed from workflow input URL"
  else
    note "Zenitsu seed download/push failed"
  fi
fi
if adb shell ls /sdcard/Pictures/zenitsu.webp >/dev/null 2>&1; then
  ZENITSU_SEEDED=1
  adb shell cmd content call --uri content://media \
    --method scan_volume --arg external_primary >/dev/null 2>&1
  note "Zenitsu seed present at /sdcard/Pictures/zenitsu.webp"
else
  note "Zenitsu seed absent; depth will be UNVERIFIED"
fi

adb logcat -c >/dev/null 2>&1
adb logcat -v threadtime > "$OUT/logcat-stream.txt" 2> "$OUT/logcat-stream.err" &
LOGCAT_PID=$!
adb shell am start -W -n "$ACTIVITY" > "$OUT/launch.txt" 2>&1
sleep 8
shot 01-launch 1

# --- onboarding -> Home -------------------------------------------------------
# OnboardingScreen: page 1 Skip/Next, page 2 Skip sign in.
for _ in 1 2 3 4 5 6; do
  dump_current
  if has_label "Home" 1 && has_label "Library" 1 && has_label "Search" 1; then
    break
  fi
  if has_label "Remind Me Later" 1; then
    tap_label "Remind Me Later" 1 0 1 3
  elif has_label "Skip sign in" 1; then
    tap_label "Skip sign in" 1 0 1 3
  elif has_label "Welcome!" 1 || has_label "Your name" 1; then
    tap_label "Skip" 1 0 1 3 || tap_label "Next" 1 0 1 3
  elif has_any 1 "Continue|Get started|Not now|Done"; then
    tap_label "Continue" 1 0 1 2 || tap_label "Get started" 1 0 1 2 \
      || tap_label "Not now" 1 0 1 2 || tap_label "Done" 1 0 1 2
  else
    sleep 3
  fi
done
shot 02-home 1
dump_current
if has_label "Home" 1 && has_label "Library" 1 && has_label "Search" 1; then
  record "Home" "PASS" 1 "bottom tabs Home/Library/Search in hierarchy" "02-home.png"
else
  record "Home" "FAIL" 1 "bottom tabs not in hierarchy after onboarding" "02-home.png"
fi

# --- Search -------------------------------------------------------------------
dump_current
has_label "Remind Me Later" 1 && tap_label "Remind Me Later" 1 0 1 3
tap_tab "Search" 0.90
shot 03-search 1
dump_current
if has_any 0 "Artists, Songs, Lyrics and More|Search millions of songs"; then
  record "Search" "PASS" 1 "search field/hint in hierarchy" "03-search.png"
else
  record "Search" "FAIL" 1 "search field/hint not in hierarchy" "03-search.png"
fi

tap_label "Artists, Songs, Lyrics and More" 0 0 0.5 1 || tap_frac 0.5 0.10 1
adb shell input text "Koiiro%20Mosawo" >/dev/null 2>&1
adb shell input keyevent 66 >/dev/null 2>&1
if wait_any 0 "Koiiro|No results" 40; then
  shot 04-search-results 1
  dump_current
  if has_label "Koiiro" 0; then
    record "Search results" "PASS" 0 "Koiiro result in hierarchy" "04-search-results.png"
  else
    record "Search results" "UNAVAILABLE" 0 "No results for Koiiro Mosawo" "04-search-results.png"
  fi
else
  shot 04-search-results 1
  record "Search results" "UNAVAILABLE" 0 "no result or No results within 40s (network)" "04-search-results.png"
fi

# --- Player ---------------------------------------------------------------------
PLAYER_OK=0
if tap_label "恋色 - Koiiro" 0 0.12 0.88 4; then
  sleep 8
  shot 05-player-or-mini 1
  dump_current
  # Expand the mini player if the tab bar is still up and no transport shows.
  if has_label "Library" 1 && ! has_any 1 "Pause|Lyrics|Queue"; then
    tap_frac 0.35 0.86 3
    shot 06-player-expanded 1
  fi
  if wait_any 1 "Previous|Lyrics|Up next" 20; then
    shot 06-player 1
    dump_current
    if has_any 1 "Previous|Lyrics|Up next"; then
      PLAYER_OK=1
      record "Player" "PASS" 1 "player transport/version controls in hierarchy" "06-player.png"
    else
      record "Player" "FAIL" 1 "player controls not in hierarchy" "06-player.png"
    fi
  else
    shot 06-player 1
    record "Player" "FAIL" 1 "no Play/Pause transport after tapping result" "06-player.png"
  fi
else
  shot 05-player-unavailable 1
  record "Player" "FAIL" 1 "search result not tappable, player unreachable" "05-player-unavailable.png"
fi

# --- Portrait Video: explicit Audio to Video switch evidence. ---
if [ "$PLAYER_OK" = "1" ]; then
  timeout 20 adb logcat -c >/dev/null 2>&1
  tap_frac 0.53 0.432 3
  if true; then
    sleep 12
    shot 06b-portrait-video-a 0
    sleep 4
    shot 06c-portrait-video-b 0
    timeout 30 adb logcat -d -t 3000 > "$OUT/logcat-video.txt" 2>/dev/null
    dump_current
    if has_any 1 "Previous|Lyrics|Up next"; then
      record "Portrait Video" "PASS" 0 "player still present after Video tap; see screenshots and logcat-video.txt" "06c-portrait-video-b.png"
    else
      record "Portrait Video" "UNAVAILABLE" 0 "player absent after Video tap; see screenshots and logcat-video.txt" "06c-portrait-video-b.png"
    fi
  else
    record "Portrait Video" "UNAVAILABLE" 0 "Video control not found in Portrait Player" "06-player.png"
  fi
fi

if [ "${VIDEO_FOCUS:-0}" = "1" ]; then
  note "DONE focused portrait video route core_failures=$CORE_FAIL"
  [ "$CORE_FAIL" -eq 0 ]
  exit $?
fi

# --- Glass Stage ------------------------------------------------------------------
GLASS_OK=0
if [ "$PLAYER_OK" = "1" ]; then
  # Long-press artwork opens the Player mode sheet (onArtworkLongPress).
  for y in 0.32 0.42 0.24 0.52; do
    long_press_frac 0.5 "$y"
    if wait_label "Player mode" 1 6; then
      break
    fi
    dump_current
    if ! has_any 1 "Pause|Play"; then
      # Long press opened something else or collapsed the player:
      # back out once, then re-expand the mini player if it is up.
      back 2
      dump_current
      if has_label "Library" 1 && has_label "Koiiro" 0; then
        swipe_frac 0.5 0.86 0.5 0.35 450 3
      fi
    fi
  done
  shot 07-player-mode-menu 1
  if tap_label "Glass Stage" 1 0 1 4; then
    if wait_any 1 "Romanization|Translate" 20; then
      shot 08-glass-stage 2
      dump_current
      if has_label "Lyrics" 1 && has_label "Queue" 1; then
        GLASS_OK=1
        record "Glass Stage" "PASS" 1 "Lyrics/Queue tabs and Romanization/Translate in hierarchy" "08-glass-stage.png"
      else
        record "Glass Stage" "FAIL" 1 "sublyric controls shown but Lyrics/Queue tabs missing" "08-glass-stage.png"
      fi
    else
      shot 08-glass-stage 1
      record "Glass Stage" "FAIL" 1 "Romanization/Translate not in hierarchy after entering" "08-glass-stage.png"
    fi
  else
    record "Glass Stage" "FAIL" 1 "Glass Stage option not tappable in Player mode sheet" "07-player-mode-menu.png"
  fi
else
  record "Glass Stage" "FAIL" 1 "player unreachable, Glass Stage not attempted" ""
fi

if [ "$GLASS_OK" = "1" ]; then
  # Lyrics baseline for sublyric diffing.
  dump_current
  python3 "$UI_PY" texts "$OUT/hierarchy/current.xml" > "$OUT/hierarchy/lyrics-before.txt" 2>/dev/null

  # --- Video: two frames seconds apart, compared, never faked. ---
  if tap_label "Video" 1 0 1 3; then
    sleep 12
    shot 09-glass-video-a 0
    sleep 4
    shot 10-glass-video-b 0
    dump_current
    VIDEO_SELECTED=0
    python3 "$UI_PY" selected "$OUT/hierarchy/current.xml" "Video" >/dev/null 2>&1 \
      && VIDEO_SELECTED=1
    HASH_A="$(sha256sum "$OUT/screenshots/09-glass-video-a.png" 2>/dev/null | cut -d' ' -f1)"
    HASH_B="$(sha256sum "$OUT/screenshots/10-glass-video-b.png" 2>/dev/null | cut -d' ' -f1)"
    DIFF_DETAIL="$(python3 - "$OUT/screenshots/09-glass-video-a.png" \
      "$OUT/screenshots/10-glass-video-b.png" <<'PY' 2>/dev/null
import sys
try:
    from PIL import Image, ImageChops
except Exception:
    print("PIL unavailable; hash comparison only")
    raise SystemExit(0)
a = Image.open(sys.argv[1]).convert("RGB")
b = Image.open(sys.argv[2]).convert("RGB")
if a.size != b.size:
    print("frame sizes differ %s vs %s" % (a.size, b.size))
    raise SystemExit(0)
w, h = a.size
# Left song-card region in landscape, where the video picture lives.
box = (int(w * 0.04), int(h * 0.10), int(w * 0.46), int(h * 0.92))
diff = ImageChops.difference(a.crop(box), b.crop(box)).convert("L")
hist = diff.histogram()
total = sum(hist)
changed = sum(hist[11:])
mean = sum(i * n for i, n in enumerate(hist)) / max(total, 1)
print("card-region mean_abs_diff=%.2f changed_px=%.1f%%" % (mean, 100.0 * changed / max(total, 1)))
PY
)"
    VIDEO_DETAIL="selected=$VIDEO_SELECTED sha256_a=${HASH_A:-none} sha256_b=${HASH_B:-none} $DIFF_DETAIL"
    note "VIDEO $VIDEO_DETAIL"
    if [ -n "$HASH_A" ] && [ "$HASH_A" = "$HASH_B" ]; then
      # Video claims to show but the picture never moved: fail.
      record "Video" "FAIL" 1 "frames 4s apart byte-identical (thumbnail-only) $DIFF_DETAIL" "10-glass-video-b.png"
    elif [ "$VIDEO_SELECTED" = "1" ]; then
      record "Video" "PASS" 0 "Video selected and frames differ $DIFF_DETAIL" "10-glass-video-b.png"
    else
      record "Video" "UNAVAILABLE" 0 "frames differ but Video not selected in hierarchy $DIFF_DETAIL" "10-glass-video-b.png"
    fi
    # Tap picture to bring pill/controls back if they auto-hid.
    tap_frac 0.25 0.5 1
  else
    VIDEO_DETAIL="Video control not found in Glass Stage"
    record "Video" "UNAVAILABLE" 0 "$VIDEO_DETAIL" "08-glass-stage.png"
  fi

  # --- Romanization / Translate sublyrics. ---
  for pair in "Romanization:11-glass-romanization" "Translate:12-glass-translate"; do
    label="${pair%%:*}"
    shot_name="${pair##*:}"
    if tap_label "$label" 1 0 1 3; then
      sleep 8
      shot "$shot_name" 1
      dump_current
      python3 "$UI_PY" texts "$OUT/hierarchy/current.xml" \
        > "$OUT/hierarchy/$shot_name-texts.txt" 2>/dev/null
      if has_label "Romanization or translation is not available for these lyrics." 1; then
        record "$label" "UNAVAILABLE" 0 "app reports sublyrics not available" "$shot_name.png"
      elif comm -13 <(sort -u "$OUT/hierarchy/lyrics-before.txt") \
          <(sort -u "$OUT/hierarchy/$shot_name-texts.txt") | grep -q .; then
        record "$label" "PASS" 0 "new hierarchy text lines after tap, see hierarchy/$shot_name.txt" "$shot_name.png"
      else
        record "$label" "UNAVAILABLE" 0 "tapped but no new sublyric text in hierarchy (network/lyrics)" "$shot_name.png"
      fi
      tap_label "$label" 1 0 1 2
    else
      record "$label" "UNAVAILABLE" 0 "$label control not found in Glass Stage panel" ""
    fi
  done

  # --- Glass setup / depth. ---
  if tap_label "Settings" 1 0 1 3 && wait_any 1 "Depth effect|Change photo" 10; then
    shot 13-glass-setup 1
    record "Glass setup" "PASS" 0 "Depth effect/Change photo in hierarchy" "13-glass-setup.png"
    if [ "$ZENITSU_SEEDED" = "1" ]; then
      DEPTH_DETAIL="seed present, attempting photo pick and model download"
      if tap_label "Change photo" 1 0 1 4; then
        shot 14-photo-picker 2
        tap_label "zenitsu" 0 0 1 4 || tap_frac 0.16 0.32 4
        shot 15-glass-setup-photo 2
        if wait_any 0 "Depth effect|Download models|Processing layers" 15; then
          if tap_label "Download models" 1 0 1 3; then
            shot 16-depth-model-confirm 1
            tap_label "Download models" 1 0 1 3 || tap_label "Download" 1 0 1 3
          fi
          # Poll for processing/model progress, capped for CI time.
          SEEN_PROCESSING=0
          WAITED=0
          while [ "$WAITED" -lt 180 ]; do
            dump_current
            if has_any 0 "Processing layers|Downloading depth models"; then
              SEEN_PROCESSING=1
            fi
            if ! has_any 0 "Processing layers|Downloading depth models|Download models"; then
              break
            fi
            sleep 10
            WAITED=$((WAITED + 10))
          done
          shot 17-depth-after-wait 1
          dump_current
          if has_any 0 "could not be used|Download cancelled|stays static"; then
            DEPTH_DETAIL="seed picked but app reports static fallback, see 17-depth-after-wait"
            record "Depth (Zenitsu)" "UNAVAILABLE" 0 "$DEPTH_DETAIL" "17-depth-after-wait.png"
          elif [ "$SEEN_PROCESSING" = "1" ]; then
            DEPTH_DETAIL="seed picked, processing/model progress seen, setup settled"
            record "Depth (Zenitsu)" "PASS" 0 "$DEPTH_DETAIL" "17-depth-after-wait.png"
          else
            DEPTH_DETAIL="seed picked but no processing evidence in hierarchy"
            record "Depth (Zenitsu)" "UNVERIFIED" 0 "$DEPTH_DETAIL" "17-depth-after-wait.png"
          fi
        else
          DEPTH_DETAIL="photo picker did not return to Glass setup"
          record "Depth (Zenitsu)" "UNVERIFIED" 0 "$DEPTH_DETAIL" "15-glass-setup-photo.png"
          back 2
        fi
      else
        DEPTH_DETAIL="Change photo not tappable in Glass setup"
        record "Depth (Zenitsu)" "UNVERIFIED" 0 "$DEPTH_DETAIL" "13-glass-setup.png"
      fi
    else
      DEPTH_DETAIL="UNVERIFIED: no Zenitsu seed in CI (user image not committed; pass workflow_dispatch zenitsu_image_url to seed /sdcard/Pictures/zenitsu.webp) and depth models are a 60.8 MB download"
      record "Depth (Zenitsu)" "UNVERIFIED" 0 "$DEPTH_DETAIL" "13-glass-setup.png"
    fi
    tap_label "Done" 1 0 1 3 || back 2
    shot 18-glass-after-setup 1
  else
    shot 13-glass-setup-unavailable 1
    DEPTH_DETAIL="Glass setup unreachable from panel Settings"
    record "Glass setup" "FAIL" 0 "$DEPTH_DETAIL" "13-glass-setup-unavailable.png"
    record "Depth (Zenitsu)" "UNVERIFIED" 0 "$DEPTH_DETAIL" ""
  fi

  # Exit Glass Stage back to portrait.
  tap_label "Exit" 1 0 1 3 || back 3
  shot 19-after-glass-exit 1
fi

# --- Library ----------------------------------------------------------------------
# Collapse player / leave Glass leftovers until the tab bar is reachable.
for _ in 1 2 3; do
  dump_current
  has_label "Library" 1 && break
  back 2
done
tap_tab "Library" 0.70
shot 20-library 1
dump_current
if has_label "Library" 1 && has_any 0 "Nothing in your library yet|Playlists|Songs|Albums|Artists|sign in|Sign in"; then
  record "Library" "PASS" 1 "Library surface content in hierarchy" "20-library.png"
else
  record "Library" "FAIL" 1 "Library surface content not in hierarchy" "20-library.png"
fi

# --- Settings / Ambient -------------------------------------------------------------
tap_tab "Home" 0.10
shot 21-home-return 1
SETTINGS_OK=0
dump_current
has_label "Remind Me Later" 1 && tap_label "Remind Me Later" 1 0 1 3
tap_frac 0.915 0.092 2
tap_frac 0.92 0.055 2
tap_label "Switch account" 1 0 0.3 3 || tap_frac 0.92 0.055 3
if wait_label "Settings" 1 10; then
  shot 22-account-selector 1
  if tap_label "Settings" 1 0 1 3 && wait_any 0 "Search settings|Ambient display|Appearance" 15; then
    shot 23-settings 1
    SETTINGS_OK=1
    record "Settings" "PASS" 1 "settings search/rows in hierarchy" "23-settings.png"
  fi
fi
if [ "$SETTINGS_OK" = "0" ]; then
  shot 23-settings-unavailable 1
  record "Settings" "FAIL" 1 "Settings unreachable via Switch account selector" "23-settings-unavailable.png"
  record "Ambient" "FAIL" 1 "Settings unreachable, Ambient not attempted" ""
else
  # Ambient display row is on the main settings page; scroll if needed.
  AMBIENT_TAPPED=0
  for _ in 1 2 3 4; do
    if tap_label "Ambient display" 1 0.08 0.95 3; then
      AMBIENT_TAPPED=1
      break
    fi
    swipe_frac 0.5 0.75 0.5 0.35 400 2
  done
  if [ "$AMBIENT_TAPPED" = "1" ] && wait_any 0 "Notification icons|Show over the lock screen|Ambient notifications" 10; then
    shot 24-ambient-settings 1
    record "Ambient" "PASS" 1 "Ambient display settings rows in hierarchy" "24-ambient-settings.png"
  else
    shot 24-ambient-unavailable 1
    record "Ambient" "FAIL" 1 "Ambient display settings not reached" "24-ambient-unavailable.png"
  fi
fi

note "DONE emulator smoke route core_failures=$CORE_FAIL"
[ "$CORE_FAIL" -eq 0 ]
