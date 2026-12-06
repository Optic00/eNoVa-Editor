package de.muenchen.enovaeditor.core;

import java.nio.file.Path;
import java.util.List;

/**
 * Die Angaben der Sachbearbeitung für eine Antwort.
 *
 * @param fileNumber      Aktenzeichen der Behörde
 * @param caseworkerName  Name der Sachbearbeitung, wie er in den Kontaktdaten steht
 * @param caseworkersFile Kontaktdaten-Datei, aus der die Antwort die Angaben zur Sachbearbeitung übernimmt
 * @param decisions       Entscheidungen in der Reihenfolge, in der sie in der Antwort stehen sollen
 * @param attachments     Dateien, die als weitere Dokumente in die Antwort aufgenommen werden
 */
public record AnswerRequest(
        String fileNumber,
        String caseworkerName,
        Path caseworkersFile,
        List<DecisionChoice> decisions,
        List<Attachment> attachments
) {

    public AnswerRequest {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    /** Eine Antwort ohne Anlagen. */
    public AnswerRequest(String fileNumber, String caseworkerName, Path caseworkersFile, List<DecisionChoice> decisions) {
        this(fileNumber, caseworkerName, caseworkersFile, decisions, List.of());
    }

    /** Dieselben Angaben mit diesen Anlagen. */
    public AnswerRequest withAttachments(List<Attachment> attachments) {
        return new AnswerRequest(fileNumber, caseworkerName, caseworkersFile, decisions, attachments);
    }
}
