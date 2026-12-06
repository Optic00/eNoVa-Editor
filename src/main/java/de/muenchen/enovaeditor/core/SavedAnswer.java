package de.muenchen.enovaeditor.core;

import org.w3c.dom.Document;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Eine erzeugte und gespeicherte Antwort.
 *
 * @param document   Inhalt der Antwort
 * @param xmlPath    gespeicherte Antwortdatei {@code <Name>-Output-<Zeitstempel>.xml}
 * @param htmlPath   Pfad der zugehörigen HTML-Ansicht mit demselben Zeitstempel;
 *                   die Datei entsteht erst durch {@link EnovaEditor#writeAnswerPreview(SavedAnswer)}
 * @param validation Ergebnis der zusätzlichen Prüfungen der Antwort; Befunde verhindern das Speichern nur
 *                   mit {@link ValidationPolicy#BLOCKING}
 * @param messageId  Nachrichten-ID in der Antwort
 * @param createdAt  Erstellungszeitpunkt in der Antwort
 * @param sha256     SHA-256 der gespeicherten Antwortdatei, hexadezimal in Kleinbuchstaben
 * @param attachments Anlagen in der Reihenfolge der Dokumente in der Antwort, mit ihrem SHA-256 beim Erzeugen
 */
public record SavedAnswer(
        Document document,
        Path xmlPath,
        Path htmlPath,
        ValidationReport validation,
        String messageId,
        OffsetDateTime createdAt,
        String sha256,
        List<AttachedFile> attachments
) {

    public SavedAnswer {
        attachments = List.copyOf(attachments);
    }
}
