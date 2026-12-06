package de.muenchen.enovaeditor.core;

/** Wie Befunde der zusätzlichen Prüfungen wirken. */
public enum ValidationPolicy {

    /** Befunde sind Hinweise. Öffnen und Speichern gelingen trotzdem. So arbeitet die Oberfläche. */
    ADVISORY,

    /**
     * Eine Antwort wird nur gespeichert, wenn ihre Prüfung ohne Befund durchgelaufen ist.
     * Eine Antwort, die nicht geprüft werden konnte, wird ebenfalls nicht gespeichert.
     * Das Öffnen einer Nachricht bleibt auch mit Befunden möglich, damit sie angesehen werden kann.
     */
    BLOCKING
}
