#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)

# Kein Wechsel ins Programmverzeichnis: Relative Dateiangaben gelten ab dem Verzeichnis des Aufrufers.
export ENOVA_HOME="$SCRIPT_DIR"

# Ohne Locale (Container, cron, systemd) liest Java Argumente als ASCII und zerstört Umlaute.
# Eine gesetzte Locale bleibt: Sie beschreibt, wie das Terminal die Argumente kodiert.
case "${LC_ALL:-${LC_CTYPE:-${LANG:-}}}" in
    ""|C|POSIX) export LC_ALL=C.UTF-8 ;;
esac

exec "$SCRIPT_DIR/app/bin/java" \
    -cp "$SCRIPT_DIR/app/app-libs/*" \
    de.muenchen.enovaeditor.cli.EnovaCli "$@"
