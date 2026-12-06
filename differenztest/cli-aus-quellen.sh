#!/bin/sh
# Startet die Münchner CLI direkt aus diesem Repository, ohne Distribution.
# Beim ersten Aufruf wird gebaut (./mvnw package) und der Klassenpfad zwischengespeichert.
# Mit ENOVA_REPO=/pfad/zum/klon lässt sich ein anderer Stand (z. B. feature/portal-gaps) bauen.
# Beispiel: python3 -m enova_diff muenchen --cli ./cli-aus-quellen.sh
set -eu

REPO=${ENOVA_REPO:-$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)}
CP_FILE="$REPO/target/differenztest-classpath.txt"

if [ ! -f "$CP_FILE" ] || [ ! -d "$REPO/target/classes/de/muenchen/enovaeditor/cli" ]; then
    (cd "$REPO" && ./mvnw -q -B -DskipTests package \
        && ./mvnw -q -B dependency:build-classpath -Dmdep.outputFile="$CP_FILE") >&2
fi

export ENOVA_HOME="$REPO"
exec java -cp "$REPO/target/classes:$(cat "$CP_FILE")" de.muenchen.enovaeditor.cli.EnovaCli "$@"
