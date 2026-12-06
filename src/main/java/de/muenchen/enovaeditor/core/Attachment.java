package de.muenchen.enovaeditor.core;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Eine Datei, die zur Antwort gehört, zum Beispiel der Bescheid als PDF.
 * <p>
 * Die Antwort führt sie als Dokument in den Schriftgutobjekten mit ihrem Dateinamen. Der Editor kopiert die Datei
 * nicht; der Aufrufer übermittelt sie zusammen mit der Antwort unter diesem Namen.
 *
 * @param file          die Datei
 * @param sha256        erwarteter SHA-256 (hexadezimal), {@code null}: nicht prüfen
 * @param documentClass Code der Dokumentklasse (GDS.Dokumentklasse 1.3), {@code null}: 017 Bescheid
 * @param documentType  Code des Dokumenttyps (GDS.Dokumenttyp 4.1), {@code null}: 105 Öffentlich-rechtliche
 *                      Genehmigung oder Bescheinigung
 */
public record Attachment(Path file, String sha256, String documentClass, String documentType) {

    public static final String DEFAULT_DOCUMENT_CLASS = "017";
    public static final String DEFAULT_DOCUMENT_TYPE = "105";

    public Attachment {
        Objects.requireNonNull(file, "file");
        documentClass = documentClass == null ? DEFAULT_DOCUMENT_CLASS : documentClass;
        documentType = documentType == null ? DEFAULT_DOCUMENT_TYPE : documentType;
    }

    /** Eine Anlage mit Standardklasse und -typ, deren Inhalt dem angegebenen SHA-256 entsprechen muss. */
    public Attachment(Path file, String sha256) {
        this(file, sha256, null, null);
    }
}
