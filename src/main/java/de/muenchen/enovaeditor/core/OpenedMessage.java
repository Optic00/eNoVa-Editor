package de.muenchen.enovaeditor.core;

import org.w3c.dom.Document;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Eine geladene und geprüfte Nachricht mit Ersuchen um Sachentscheidung.
 *
 * @param path            Datei, aus der die Nachricht geladen wurde
 * @param document        Inhalt der Nachricht
 * @param flurstueckCount Anzahl der Flurstücke, nach denen sich die Nachricht aufteilen lässt
 * @param requestCodes    Codes der Ersuchen in der Reihenfolge der Nachricht
 * @param validation      Ergebnis der zusätzlichen Prüfungen; Befunde verhindern das Öffnen nicht
 */
public record OpenedMessage(
        Path path,
        Document document,
        int flurstueckCount,
        List<String> requestCodes,
        ValidationReport validation
) {

    public OpenedMessage {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(validation, "validation");
        requestCodes = List.copyOf(requestCodes);
    }

    /** Eine Nachricht mit mehreren Flurstücken lässt sich in Einzeldateien aufteilen. */
    public boolean canBeSplit() {
        return flurstueckCount > 1;
    }

    /** Dieselbe Nachricht mit eigenem Dokument für einen anderen Thread: Ein DOM ist auch beim Lesen nicht threadsicher. */
    public OpenedMessage copy() {
        return new OpenedMessage(path, (Document) document.cloneNode(true), flurstueckCount, requestCodes, validation);
    }
}
