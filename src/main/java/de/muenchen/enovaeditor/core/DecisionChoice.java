package de.muenchen.enovaeditor.core;

import java.util.List;

/**
 * Die gewählte Sachentscheidung zu einem Ersuchen.
 *
 * @param requestCode  Code des Ersuchens; mit {@code requestIndex} nur zur Kontrolle
 * @param decisionCode Code der Sachentscheidung
 * @param requestIndex Position des Ersuchens in der Nachricht, ab 1; {@code null}: das Ersuchen wird über
 *                     seinen Code bestimmt und darf in der Antwort nur einmal vorkommen
 * @param parcels      Nummern der Grundstücke ({@link Parcel#number()}), für die die Entscheidung gilt;
 *                     leer: sie gilt für alle Grundstücke der Nachricht
 */
public record DecisionChoice(String requestCode, String decisionCode, Integer requestIndex, List<Integer> parcels) {

    public DecisionChoice {
        parcels = parcels == null ? List.of() : List.copyOf(parcels);
    }

    /** Eine Entscheidung, die über den Code des Ersuchens zugeordnet wird. */
    public DecisionChoice(String requestCode, String decisionCode) {
        this(requestCode, decisionCode, null, List.of());
    }

    /** Eine Entscheidung für alle Grundstücke, mit oder ohne Position. */
    public DecisionChoice(String requestCode, String decisionCode, Integer requestIndex) {
        this(requestCode, decisionCode, requestIndex, List.of());
    }

    /**
     * Eine Entscheidung zu dem Ersuchen an der angegebenen Position der Nachricht.
     * So lassen sich auch Ersuchen mit gleichem Code getrennt beantworten.
     */
    public static DecisionChoice forRequestAt(int requestIndex, String requestCode, String decisionCode) {
        return new DecisionChoice(requestCode, decisionCode, requestIndex);
    }

    /**
     * Eine Teilentscheidung, die nur für die angegebenen Grundstücke gilt. Zu einem Ersuchen müssen die
     * Teilentscheidungen zusammen jedes Grundstück der Nachricht genau einmal abdecken.
     */
    public static DecisionChoice forParcels(String requestCode, String decisionCode, Integer... parcels) {
        return new DecisionChoice(requestCode, decisionCode, null, List.of(parcels));
    }

    /** Dieselbe Entscheidung, beschränkt auf die angegebenen Grundstücke. */
    public DecisionChoice withParcels(Integer... parcels) {
        return new DecisionChoice(requestCode, decisionCode, requestIndex, List.of(parcels));
    }

    /** Die Entscheidung gilt nur für einzelne Grundstücke. */
    public boolean isPartial() {
        return !parcels.isEmpty();
    }
}
