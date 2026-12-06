package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfo;

import java.util.List;

/**
 * @param createdAt Erstellungszeitpunkt als xs:dateTime; {@code null}: die Transformationsregel nimmt die aktuelle Zeit
 */
public record AnswerParameters(
        String fileNumber,
        String messageId,
        String createdAt,
        ManufacturerInfo manufacturerInfo,
        String caseworkerName,
        String caseworkersFile,
        List<DecisionAnswer> decisions
) {
}
