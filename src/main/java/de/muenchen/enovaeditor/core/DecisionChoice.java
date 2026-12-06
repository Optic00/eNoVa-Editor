package de.muenchen.enovaeditor.core;

import java.util.List;

/**
 * Die gewählte Sachentscheidung zu einem Ersuchen.
 *
 * @param requestCode  Code des Ersuchens
 * @param decisionCode Code der Sachentscheidung
 * @param parcels      Nummern der Grundstücke ({@link Parcel#number()}), für die die Entscheidung gilt;
 *                     leer: sie gilt für alle Grundstücke der Nachricht
 */
public record DecisionChoice(String requestCode, String decisionCode, List<Integer> parcels) {

    public DecisionChoice {
        parcels = parcels == null ? List.of() : List.copyOf(parcels);
    }

    /** Eine Entscheidung für alle Grundstücke der Nachricht. */
    public DecisionChoice(String requestCode, String decisionCode) {
        this(requestCode, decisionCode, List.of());
    }

    /**
     * Eine Teilentscheidung, die nur für die angegebenen Grundstücke gilt. Zu einem Ersuchen müssen die
     * Teilentscheidungen zusammen jedes Grundstück der Nachricht genau einmal abdecken.
     */
    public static DecisionChoice forParcels(String requestCode, String decisionCode, Integer... parcels) {
        return new DecisionChoice(requestCode, decisionCode, List.of(parcels));
    }

    /** Die Entscheidung gilt nur für einzelne Grundstücke. */
    public boolean isPartial() {
        return !parcels.isEmpty();
    }
}
