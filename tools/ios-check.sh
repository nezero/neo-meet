#!/usr/bin/env bash
# Checks out One Meet on a Mac, builds the spectators' iOS app and runs its tests, all from the command line:
#   1. Kotlin tests on the iOS simulator (:live, :spectator)
#   2. the app built for the simulator (iosApp/, generated with XcodeGen; unsigned)
#   3. the app run in the simulator: once on the start screen, once following a test meet, light and dark,
#      with screenshots, failing if the app stops
#
# Usage:
#   tools/ios-check.sh                 inside a checkout: updates it (git pull) and checks it
#   ios-check.sh [folder]              anywhere else: clones into [folder] (default ~/one-meet) first
# Options:
#   --full        also run ./gradlew check (every test; needs the Android SDK, see CLAUDE.md)
#   --no-pull     check the code as it is, without updating it
#   --keep        leave the simulator and the test meet's server running afterwards, to try the app by hand
#   IOS_SIMULATOR=<UDID> tools/ios-check.sh   use that simulator (xcrun simctl list devices) instead of the first iPhone
#
# Needs: Xcode (the full app, opened once to accept its licence) and a JDK 17+. Homebrew is used to install
# XcodeGen if it's missing. Results go to <checkout>/build/ios-check/.
set -euo pipefail
# Never stop without saying where (a failing command inside a pipe or $(…) would otherwise end the script silently).
trap 'printf "\n\033[31mFAILED at line %s: %s\033[0m\n" "$LINENO" "$BASH_COMMAND"' ERR
# Prints the first line of its input. Unlike `| head -1` it reads everything, so the command before it never
# gets SIGPIPE, which pipefail turns into a silent exit (java -version writes its lines one by one).
first_line() { awk 'NR == 1'; }

REPO_URL="git@github.com:nezero/neo-meet.git"
BUNDLE_ID="dev.onemeet.live"
FULL=false PULL=true KEEP=false TARGET=""
for arg in "$@"; do
  case "$arg" in
    --full) FULL=true ;;
    --no-pull) PULL=false ;;
    --keep) KEEP=true ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    -*) echo "Unknown option $arg (try --help)"; exit 2 ;;
    *) TARGET="$arg" ;;
  esac
done

step() { printf '\n\033[1m== %s\033[0m\n' "$*"; }
fail() { printf '\n\033[31mFAILED: %s\033[0m\n' "$*"; exit 1; }

# --- Tools --------------------------------------------------------------------------------------------
step "Checking the tools"
[[ "$(uname)" == "Darwin" ]] || fail "this script is for macOS"
XCODE_DIR=$(xcode-select -p 2>/dev/null || true)
[[ "$XCODE_DIR" == *Xcode*.app* ]] || fail "Xcode isn't selected (found '${XCODE_DIR:-nothing}'). Install Xcode, then: sudo xcode-select -s /Applications/Xcode.app"
xcodebuild -version | first_line
if [[ -z "${JAVA_HOME:-}" ]]; then
  JAVA_HOME=$(/usr/libexec/java_home -v 17+ 2>/dev/null || true)
  [[ -n "$JAVA_HOME" ]] || fail "no JDK 17 or later. Install one, e.g.: brew install --cask temurin@21"
  export JAVA_HOME
fi
"$JAVA_HOME/bin/java" -version 2>&1 | first_line
if ! command -v xcodegen >/dev/null; then
  command -v brew >/dev/null || fail "XcodeGen is missing and so is Homebrew (https://brew.sh). Install either, then: brew install xcodegen"
  echo "Installing XcodeGen…"
  brew install xcodegen
fi
echo "XcodeGen $(xcodegen --version 2>/dev/null | tail -1)"

# --- The code -----------------------------------------------------------------------------------------
step "Getting the code"
HERE="$(cd "$(dirname "$0")/.." 2>/dev/null && pwd || true)"
if [[ -z "$TARGET" && -f "$HERE/settings.gradle.kts" && -d "$HERE/iosApp" ]]; then
  REPO="$HERE"
else
  REPO="${TARGET:-$HOME/one-meet}"
  if [[ ! -d "$REPO/.git" ]]; then
    git clone "$REPO_URL" "$REPO"
    PULL=false
  fi
fi
cd "$REPO"
if $PULL; then
  if [[ -n "$(git status --porcelain)" ]]; then
    echo "Local changes in $REPO: not pulling (checking the code as it is)."
  else
    git pull --ff-only
  fi
fi
echo "$REPO at $(git log --oneline -1)"
OUT="$REPO/build/ios-check"
rm -rf "$OUT"
mkdir -p "$OUT/screenshots"

# --- Tests --------------------------------------------------------------------------------------------
if $FULL; then
  step "Every test (./gradlew check)"
  ./gradlew check || fail "./gradlew check (reports under */build/reports/tests)"
fi

step "Starting a simulator"
SERVER_PID=""
DEVICE=""
cleanup() {
  if ! $KEEP; then
    [[ -n "$SERVER_PID" ]] && kill "$SERVER_PID" 2>/dev/null || true
    pkill -f DemoServerKt 2>/dev/null || true
    [[ -n "$DEVICE" ]] && xcrun simctl shutdown "$DEVICE" 2>/dev/null || true
  fi
}
trap cleanup EXIT
# A newly installed simulator runtime has no dyld shared cache until it's built; without it test binaries die
# with "Library not loaded: /usr/lib/libSystem.B.dylib … no dyld cache". Booting a device builds it, and so
# does this command (quick when the cache is already there).
xcrun simctl runtime dyld_shared_cache update --all 2>&1 | tail -3 || echo "(couldn't update the simulators' dyld caches; booting should build them)"
# IOS_SIMULATOR=<UDID> picks one; otherwise the first iPhone listed (simctl lists the oldest runtime first,
# which is the likeliest to be fully set up). The tests and the app both run on it.
DEVICE="${IOS_SIMULATOR:-}"
[[ -n "$DEVICE" ]] || DEVICE=$(xcrun simctl list devices available | grep -E '^[[:space:]]+iPhone' | grep -oE '[0-9A-F]{8}-([0-9A-F]{4}-){3}[0-9A-F]{12}' | first_line || true)
[[ -n "$DEVICE" ]] || fail "no iPhone simulator. Add one in Xcode → Settings → Components (an iOS platform)"
xcrun simctl list devices available | grep "$DEVICE" | sed 's/^ */Simulator: /'
xcrun simctl boot "$DEVICE" 2>/dev/null || true # already booted is fine
xcrun simctl bootstatus "$DEVICE" -b > /dev/null

step "Kotlin tests on the iOS simulator"
./gradlew :live:iosSimulatorArm64Test :spectator:iosSimulatorArm64Test -PiosSimulator="$DEVICE" || fail "iOS simulator tests (reports: live/build/reports/tests, spectator/build/reports/tests)"

# --- The app ------------------------------------------------------------------------------------------
step "Building the app for the simulator"
(cd iosApp && xcodegen generate --quiet)
xcodebuild -project iosApp/LiveResults.xcodeproj -scheme LiveResults -configuration Debug \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath iosApp/build \
  CODE_SIGNING_ALLOWED=NO build > "$OUT/xcodebuild.log" 2>&1 \
  || { grep -m 30 -E "error:|BUILD FAILED" "$OUT/xcodebuild.log" || true; fail "xcodebuild (whole log: $OUT/xcodebuild.log)"; }
APP="iosApp/build/Build/Products/Debug-iphonesimulator/LiveResults.app"
echo "Built $APP"

# --- Running it ---------------------------------------------------------------------------------------
step "Starting a results server with a test meet"
rm -f "$OUT/meet-link.txt"
./gradlew :spectator:demoServer -Pport=8090 -PlinkFile="$OUT/meet-link.txt" > "$OUT/demo-server.log" 2>&1 &
SERVER_PID=$!
for _ in $(seq 1 150); do [[ -s "$OUT/meet-link.txt" ]] && break; kill -0 "$SERVER_PID" 2>/dev/null || break; sleep 2; done
[[ -s "$OUT/meet-link.txt" ]] || { tail -20 "$OUT/demo-server.log" || true; fail "the test server didn't start"; }
LINK=$(cat "$OUT/meet-link.txt")
echo "Test meet: $LINK"

step "Running the app in the simulator"
# The Simulator window is only for watching: simctl runs the app without it. Found by bundle id, because where
# Simulator.app lives depends on the Xcode version.
open -b com.apple.iphonesimulator --args -CurrentDeviceUDID "$DEVICE" 2>/dev/null \
  || echo "(no Simulator app found to watch with; the app still runs, and the screenshots still work)"
xcrun simctl ui "$DEVICE" appearance light
xcrun simctl uninstall "$DEVICE" "$BUNDLE_ID" 2>/dev/null || true # a fresh start: no recent meets
xcrun simctl install "$DEVICE" "$APP"

# Simulator apps are processes on the Mac, so `kill -0 <pid>` says whether the app is still running.
still_running() { kill -0 "$(echo "$1" | awk '{print $NF}')" 2>/dev/null || fail "the app stopped (crashed?). Its log: Console.app, or xcrun simctl spawn $DEVICE log show --last 5m --predicate 'process == \"LiveResults\"'"; }
shot() { xcrun simctl io "$DEVICE" screenshot "$OUT/screenshots/$1.png" > /dev/null; echo "Screenshot: $OUT/screenshots/$1.png"; }

RUN=$(xcrun simctl launch "$DEVICE" "$BUNDLE_ID")
sleep 8
shot find-meet
still_running "$RUN"
xcrun simctl terminate "$DEVICE" "$BUNDLE_ID"

RUN=$(xcrun simctl launch "$DEVICE" "$BUNDLE_ID" -meet "$LINK")
sleep 8
shot meet
xcrun simctl ui "$DEVICE" appearance dark
sleep 3
shot meet-dark
still_running "$RUN"
xcrun simctl ui "$DEVICE" appearance light

step "All passed"
echo "Look at the screenshots: open \"$OUT/screenshots\""
if $KEEP; then
  echo "The simulator and the test meet keep running. Type $LINK into the app to follow it again."
  echo "Stop the server with: pkill -f DemoServerKt"
fi
