#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
cd "$SCRIPT_DIR"

export ENOVA_HOME="$SCRIPT_DIR"

exec "$SCRIPT_DIR/app/bin/java" \
    -cp "$SCRIPT_DIR/app/app-libs/*" \
    de.muenchen.enovaeditor.Launcher
