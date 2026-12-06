#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)

# Kein Wechsel ins Programmverzeichnis: Relative Dateiangaben gelten ab dem Verzeichnis des Aufrufers.
export ENOVA_HOME="$SCRIPT_DIR"

exec "$SCRIPT_DIR/app/bin/java" \
    -cp "$SCRIPT_DIR/app/app-libs/*" \
    de.muenchen.enovaeditor.cli.EnovaCli "$@"
