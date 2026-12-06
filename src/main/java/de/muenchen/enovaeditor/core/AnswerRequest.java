package de.muenchen.enovaeditor.core;

import java.nio.file.Path;
import java.util.List;

/**
 * Die Angaben der Sachbearbeitung für eine Antwort.
 *
 * @param fileNumber      Aktenzeichen der Behörde
 * @param caseworkerName  Name der Sachbearbeitung, wie er in den Kontaktdaten steht
 * @param caseworkersFile Kontaktdaten-Datei, aus der die Antwort die Angaben zur Sachbearbeitung übernimmt
 * @param decisions       Entscheidungen in der Reihenfolge, in der sie in der Antwort stehen sollen;
 *                        mit Position stehen sie in der Reihenfolge der Ersuchen
 * @param complete        {@code true}: jedes Ersuchen der Nachricht muss genau einmal beantwortet sein
 */
public record AnswerRequest(
        String fileNumber,
        String caseworkerName,
        Path caseworkersFile,
        List<DecisionChoice> decisions,
        boolean complete
) {

    public AnswerRequest {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
    }

    /** Eine Antwort, die auch nur einen Teil der Ersuchen beantworten darf, wie in der Oberfläche. */
    public AnswerRequest(String fileNumber, String caseworkerName, Path caseworkersFile, List<DecisionChoice> decisions) {
        this(fileNumber, caseworkerName, caseworkersFile, decisions, false);
    }

    /** Dieselben Angaben mit der Bedingung, dass jedes Ersuchen der Nachricht genau einmal beantwortet ist. */
    public AnswerRequest requiringEveryRequest() {
        return new AnswerRequest(fileNumber, caseworkerName, caseworkersFile, decisions, true);
    }
}
