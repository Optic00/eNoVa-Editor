package de.muenchen.enovaeditor.xml;

/**
 * Eine Sachentscheidung, wie sie in die Antwort geschrieben wird.
 *
 * @param requestIndex Position des Ersuchens in der Nachricht ab 1, {@code null} bei Zuordnung über den Code
 * @param requestNote  Hinweis des Ersuchens aus der Nachricht, {@code null} wenn keiner vorhanden ist
 */
public record DecisionAnswer(
        String requestCode,
        String requestText,
        String decisionCode,
        Integer requestIndex,
        String requestNote
) {

    public DecisionAnswer(String requestCode, String requestText, String decisionCode) {
        this(requestCode, requestText, decisionCode, null, null);
    }

    /**
     * Das Schema verweist von einer Sachentscheidung nicht auf ihr Ersuchen. Bei Zuordnung über die Position
     * nennt der Hinweis deshalb die Position und den Hinweis des Ersuchens, damit gleiche Fragen unterscheidbar bleiben.
     */
    public String requestHint() {
        String hint = "Antwort auf die Frage: " + requestText + " (" + requestCode + ")";

        if (requestIndex != null) {
            hint += ", Ersuchen " + requestIndex;
        }

        if (requestNote != null && !requestNote.isBlank()) {
            hint += ": " + requestNote.strip();
        }

        return hint;
    }
}
