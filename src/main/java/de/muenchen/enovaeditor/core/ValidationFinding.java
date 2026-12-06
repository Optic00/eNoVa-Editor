package de.muenchen.enovaeditor.core;

/**
 * Ein einzelner Befund einer Prüfung.
 *
 * @param message Beschreibung des Befunds
 * @param line    Zeile in der Nachricht, {@code null} wenn unbekannt
 * @param column  Spalte in der Nachricht, {@code null} wenn unbekannt
 */
public record ValidationFinding(String message, Integer line, Integer column) {

    public ValidationFinding(String message) {
        this(message, null, null);
    }
}
