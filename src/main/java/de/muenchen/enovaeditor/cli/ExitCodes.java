package de.muenchen.enovaeditor.cli;

/** Rückgabewerte der Kommandozeile. */
public final class ExitCodes {

    /** Der Befehl wurde vollständig ausgeführt. */
    public static final int OK = 0;

    /** Der Befehl ist gescheitert, es wurde nichts gespeichert. */
    public static final int FAILED = 1;

    /** Der Aufruf ist fehlerhaft, zum Beispiel fehlt eine Angabe. */
    public static final int USAGE = 2;

    /** Nur ein Teil wurde gespeichert: die Antwort ohne HTML-Ansicht oder eine unvollständige Aufteilung. */
    public static final int PARTIAL = 3;

    /** Ein unerwarteter Fehler ist aufgetreten. */
    public static final int UNEXPECTED = 4;

    private ExitCodes() {
    }
}
