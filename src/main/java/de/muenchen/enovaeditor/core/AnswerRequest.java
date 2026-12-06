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
 * @param decisions       Entscheidungen in der Reihenfolge, in der sie in der Antwort stehen sollen;
 *                        tragen alle eine Position, stehen sie in der Reihenfolge der Ersuchen
 * @param messageId       Nachrichten-ID der Antwort (UUID); {@code null}: der Editor erzeugt eine neue
 * @param createdAt       Erstellungszeitpunkt der Antwort; {@code null}: die aktuelle Zeit der Uhr des Editors
 * @param complete        {@code true}: jedes Ersuchen der Nachricht muss genau einmal beantwortet sein
 * @param attachments     Dateien, die als weitere Dokumente in die Antwort aufgenommen werden
 */
public record AnswerRequest(
        String fileNumber,
        String caseworkerName,
        Path caseworkersFile,
        List<DecisionChoice> decisions,
        String messageId,
        OffsetDateTime createdAt,
        boolean complete,
        List<Attachment> attachments
) {

    public AnswerRequest {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    /** Eine Antwort mit neuer Nachrichten-ID und dem aktuellen Zeitpunkt, die auch nur einen Teil beantworten darf. */
    public AnswerRequest(String fileNumber, String caseworkerName, Path caseworkersFile, List<DecisionChoice> decisions) {
        this(fileNumber, caseworkerName, caseworkersFile, decisions, null, null, false, List.of());
    }

    /**
     * Dieselben Angaben mit fester Nachrichten-ID und festem Erstellungszeitpunkt.
     * Gleiche Eingaben ergeben dann eine Antwortdatei mit denselben Bytes.
     */
    public AnswerRequest withIdentity(String messageId, OffsetDateTime createdAt) {
        return new AnswerRequest(fileNumber, caseworkerName, caseworkersFile, decisions, messageId, createdAt, complete, attachments);
    }

    /** Dieselben Angaben mit diesen Anlagen. */
    public AnswerRequest withAttachments(List<Attachment> attachments) {
        return new AnswerRequest(
                fileNumber, caseworkerName, caseworkersFile, decisions, messageId, createdAt, complete, attachments);
    }

    /** Dieselben Angaben mit der Bedingung, dass jedes Ersuchen der Nachricht genau einmal beantwortet ist. */
    public AnswerRequest requiringEveryRequest() {
        return new AnswerRequest(fileNumber, caseworkerName, caseworkersFile, decisions, messageId, createdAt, true, attachments);
    }
}
