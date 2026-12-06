package de.muenchen.enovaeditor.core;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Die Angaben der Sachbearbeitung für eine Antwort.
 *
 * @param fileNumber      Aktenzeichen der Behörde
 * @param caseworkerName  Name der Sachbearbeitung, wie er in den Kontaktdaten steht
 * @param caseworkersFile Kontaktdaten-Datei, aus der die Antwort die Angaben zur Sachbearbeitung übernimmt
 * @param decisions       Entscheidungen in der Reihenfolge, in der sie in der Antwort stehen sollen
 * @param messageId       Nachrichten-ID der Antwort (UUID); {@code null}: der Editor erzeugt eine neue
 * @param createdAt       Erstellungszeitpunkt der Antwort; {@code null}: die aktuelle Zeit der Uhr des Editors
 */
public record AnswerRequest(
        String fileNumber,
        String caseworkerName,
        Path caseworkersFile,
        List<DecisionChoice> decisions,
        String messageId,
        OffsetDateTime createdAt
) {

    public AnswerRequest {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
    }

    /** Eine Antwort mit neuer Nachrichten-ID und dem aktuellen Zeitpunkt. */
    public AnswerRequest(String fileNumber, String caseworkerName, Path caseworkersFile, List<DecisionChoice> decisions) {
        this(fileNumber, caseworkerName, caseworkersFile, decisions, null, null);
    }

    /**
     * Dieselben Angaben mit fester Nachrichten-ID und festem Erstellungszeitpunkt.
     * Gleiche Eingaben ergeben dann eine Antwortdatei mit denselben Bytes.
     */
    public AnswerRequest withIdentity(String messageId, OffsetDateTime createdAt) {
        return new AnswerRequest(fileNumber, caseworkerName, caseworkersFile, decisions, messageId, createdAt);
    }
}
