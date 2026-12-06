package de.muenchen.enovaeditor.xml;

/**
 * Eine Sachentscheidung, wie sie in die Antwort geschrieben wird.
 *
 * @param requestIndex Position des Ersuchens in der Nachricht ab 1, {@code null} bei Zuordnung über den Code
 * @param requestNote  Hinweis des Ersuchens aus der Nachricht, {@code null} wenn keiner vorhanden ist
 * @param parcelScope  Grundstücke, für die eine Teilentscheidung gilt, {@code null} wenn sie für alle gilt
 */
public record DecisionAnswer(
        String requestCode,
        String requestText,
        String decisionCode,
        Integer requestIndex,
        String requestNote,
        String parcelScope
) {

    public DecisionAnswer(String requestCode, String requestText, String decisionCode) {
        this(requestCode, requestText, decisionCode, null, null, null);
    }

    /**
     * Das Schema verweist von einer Sachentscheidung weder auf ihr Ersuchen noch auf ein Grundstück. Bei Zuordnung
     * über die Position nennt der Hinweis deshalb die Position und den Hinweis des Ersuchens, damit gleiche Fragen
     * unterscheidbar bleiben; bei einer Teilentscheidung nennt er die Grundstücke, für die sie gilt.
     */
    public String requestHint() {
        String hint = "Antwort auf die Frage: " + requestText + " (" + requestCode + ")";

        if (requestIndex != null) {
            hint += ", Ersuchen " + requestIndex;
        }

        if (requestNote != null && !requestNote.isBlank()) {
            hint += ": " + requestNote.strip();
        }

        if (parcelScope != null && !parcelScope.isBlank()) {
            hint += "; gilt für " + parcelScope;
        }

        return hint;
    }
}
