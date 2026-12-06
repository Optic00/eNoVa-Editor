package de.muenchen.enovaeditor.core;

/**
 * Ein einzelner Befund einer Prüfung.
 *
 * @param message Beschreibung des Befunds
 * @param line    Zeile in der Nachricht, {@code null} wenn unbekannt
 * @param column  Spalte in der Nachricht, {@code null} wenn unbekannt
 * @param code    fester Code der Befundart für Programme, die Befunde auswerten, {@code null} wenn keiner vergeben ist
 */
public record ValidationFinding(String message, Integer line, Integer column, String code) {

    public ValidationFinding(String message, Integer line, Integer column) {
        this(message, line, column, null);
    }

    public ValidationFinding(String message) {
        this(message, null, null, null);
    }

    /** Ein Befund mit festem Code, ohne Position in der Nachricht. */
    public static ValidationFinding coded(String code, String message) {
        return new ValidationFinding(message, null, null, code);
    }
}
