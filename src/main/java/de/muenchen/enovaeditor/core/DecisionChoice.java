package de.muenchen.enovaeditor.core;

/**
 * Die gewählte Sachentscheidung zu einem Ersuchen.
 *
 * @param requestCode  Code des Ersuchens; mit {@code requestIndex} nur zur Kontrolle
 * @param decisionCode Code der Sachentscheidung
 * @param requestIndex Position des Ersuchens in der Nachricht, ab 1; {@code null}: das Ersuchen wird über
 *                     seinen Code bestimmt und darf in der Antwort nur einmal vorkommen
 */
public record DecisionChoice(String requestCode, String decisionCode, Integer requestIndex) {

    /** Eine Entscheidung, die über den Code des Ersuchens zugeordnet wird. */
    public DecisionChoice(String requestCode, String decisionCode) {
        this(requestCode, decisionCode, null);
    }

    /**
     * Eine Entscheidung zu dem Ersuchen an der angegebenen Position der Nachricht.
     * So lassen sich auch Ersuchen mit gleichem Code getrennt beantworten.
     */
    public static DecisionChoice forRequestAt(int requestIndex, String requestCode, String decisionCode) {
        return new DecisionChoice(requestCode, decisionCode, requestIndex);
    }
}
