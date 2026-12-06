package de.muenchen.enovaeditor.core;

/**
 * Ein betroffenes Grundstück der Nachricht (eine Beschreibung des betroffenen Rechts).
 *
 * @param number      Position in der Nachricht, ab 1; damit wird eine Teilentscheidung dem Grundstück zugeordnet
 * @param description Beschreibung in einer Zeile aus Anschrift und Flurstücken
 */
public record Parcel(int number, String description) {

    /** So steht das Grundstück im Hinweis einer Teilentscheidung. */
    public String label() {
        return "Grundstück " + number + ": " + description;
    }
}
