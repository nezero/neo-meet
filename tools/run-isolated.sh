#!/bin/bash
# Runs the built app (./gradlew :composeApp:createDistributable) on exactly the bundled Java modules,
# with a throwaway home so the real preferences, recent meets and backups are never touched.
#   tools/run-isolated.sh <scratch dir> [meet.neomeet]
set -euo pipefail
SCRATCH=$(realpath "$1"); shift
ROOT=$(cd "$(dirname "$0")/.." && pwd)
LIB=$ROOT/composeApp/build/compose/binaries/main/app/NeoMeet/lib
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
MODULES=$(grep MODULES "$LIB/runtime/release" | cut -d'"' -f2 | tr ' ' ',')
mkdir -p "$SCRATCH/home"
export HOME=$SCRATCH/home XDG_DATA_HOME=$SCRATCH/home/.local/share
exec "$JAVA" --limit-modules "$MODULES" -Duser.home="$HOME" -Djava.util.prefs.userRoot="$HOME/prefs" \
  -Dcompose.application.resources.dir="$LIB/app/resources" -Dcompose.application.configure.swing.globals=true \
  -Dskiko.library.path="$LIB/app" -cp "$LIB/app/*" dev.neomeet.app.MainKt "$@"
