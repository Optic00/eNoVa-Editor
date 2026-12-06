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
 */
public record AnswerRequest(
        String fileNumber,
        String caseworkerName,
        Path caseworkersFile,
        List<DecisionChoice> decisions
) {

    public AnswerRequest {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
    }
}
