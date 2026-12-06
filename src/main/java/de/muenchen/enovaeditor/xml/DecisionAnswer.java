package de.muenchen.enovaeditor.xml;

/**
 * Eine Sachentscheidung, wie sie in die Antwort geschrieben wird.
 *
 * @param parcelScope Grundstücke, für die eine Teilentscheidung gilt, {@code null} wenn sie für alle gilt
 */
public record DecisionAnswer(String requestCode, String requestText, String decisionCode, String parcelScope) {

    public DecisionAnswer(String requestCode, String requestText, String decisionCode) {
        this(requestCode, requestText, decisionCode, null);
    }

    /**
     * Das Schema verweist von einer Sachentscheidung weder auf ihr Ersuchen noch auf ein Grundstück. Bei einer
     * Teilentscheidung nennt der Hinweis deshalb die Grundstücke, für die sie gilt.
     */
    public String requestHint() {
        String hint = "Antwort auf die Frage: " + requestText + " (" + requestCode + ")";

        if (parcelScope != null && !parcelScope.isBlank()) {
            hint += "; gilt für " + parcelScope;
        }

        return hint;
    }
}
