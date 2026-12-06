package de.muenchen.enovaeditor.core;

/**
 * Die gewählte Sachentscheidung zu einem Ersuchen.
 *
 * @param requestCode  Code des Ersuchens
 * @param decisionCode Code der Sachentscheidung
 */
public record DecisionChoice(String requestCode, String decisionCode) {
}
