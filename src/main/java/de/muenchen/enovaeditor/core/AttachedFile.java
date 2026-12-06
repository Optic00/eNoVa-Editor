package de.muenchen.enovaeditor.core;

import java.nio.file.Path;

/**
 * Eine Anlage, wie sie in die Antwort aufgenommen wurde.
 *
 * @param file          die Datei
 * @param fileName      Dateiname in der Antwort
 * @param documentId    UUID des Dokuments in der Antwort; aus SHA-256 und Dateiname abgeleitet, also für dieselbe Datei gleich
 * @param sha256        SHA-256 der Datei beim Erzeugen der Antwort, hexadezimal in Kleinbuchstaben
 * @param documentClass Code der Dokumentklasse in der Antwort
 * @param documentType  Code des Dokumenttyps in der Antwort
 */
public record AttachedFile(
        Path file,
        String fileName,
        String documentId,
        String sha256,
        String documentClass,
        String documentType
) {
}
