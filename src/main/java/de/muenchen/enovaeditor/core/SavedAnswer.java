package de.muenchen.enovaeditor.core;

import org.w3c.dom.Document;

import java.nio.file.Path;
import java.util.List;

/**
 * Eine erzeugte und gespeicherte Antwort.
 *
 * @param document Inhalt der Antwort
 * @param xmlPath  gespeicherte Antwortdatei {@code <Name>-Output-<Zeitstempel>.xml}
 * @param htmlPath Pfad der zugehörigen HTML-Ansicht mit demselben Zeitstempel;
 *                 die Datei entsteht erst durch {@link EnovaEditor#writeAnswerPreview(SavedAnswer)}
 * @param validation Ergebnis der zusätzlichen Prüfungen der Antwort; Befunde verhindern das Speichern nicht
 * @param attachments Anlagen in der Reihenfolge der Dokumente in der Antwort, mit ihrem SHA-256 beim Erzeugen
 */
public record SavedAnswer(
        Document document,
        Path xmlPath,
        Path htmlPath,
        ValidationReport validation,
        List<AttachedFile> attachments
) {

    public SavedAnswer {
        attachments = List.copyOf(attachments);
    }
}
