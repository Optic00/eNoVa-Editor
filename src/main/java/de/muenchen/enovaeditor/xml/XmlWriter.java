package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.config.output.OutputConfigLoader;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.SourceLocator;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

public class XmlWriter {

    // Steht beim Schreiben ohne Zeilenumbrüche für einen Umbruch, der zum Inhalt gehört. Das Zeichen ist in
    // XJustiz nicht zulässig (Unicode-Bereich zur privaten Verwendung) und kommt in einer Nachricht nicht vor.
    private static final String TEXT_LINE_BREAK = "\uF8FE";

    private final OutputConfigLoader outputConfigLoader;

    public XmlWriter() {
        this(null);
    }

    // Ohne Angabe (null) gilt das Programmverzeichnis aus ApplicationPaths.
    public XmlWriter(Path applicationDirectory) {
        this.outputConfigLoader = new OutputConfigLoader(applicationDirectory);
    }

    /**
     * Schreibt eine neue Datei; eine bestehende Datei wird nie ersetzt.
     *
     * @return SHA-256 der geschriebenen Bytes in Hexadezimalschreibweise
     */
    public String write(Document document, File targetFile) throws AppException {
        return write(document, targetFile, false);
    }

    /**
     * @return SHA-256 der geschriebenen Bytes in Hexadezimalschreibweise, berechnet vor dem Veröffentlichen
     */
    public String write(Document document, File targetFile, boolean replaceExisting) throws AppException {

        LineEnding lineEnding = outputConfigLoader.loadLineEnding();

        Path targetPath = targetFile.toPath();

        Transformer transformer = createTransformer(targetPath, lineEnding);

        byte[] bytes = serialize(document, transformer, lineEnding, targetPath).getBytes(StandardCharsets.UTF_8);
        requireWellFormed(bytes, targetPath);

        String sha256 = sha256(bytes);

        try {
            writeSafely(targetPath, bytes, replaceExisting);
            return sha256;

        } catch (FileAlreadyExistsException e) {
            throw writeException(
                    "Die XML-Datei konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.",
                    targetPath,
                    e
            );
        } catch (AccessDeniedException e) {
            throw writeException(
                    "Der Schreibzugriff auf die XML-Zieldatei wurde verweigert.",
                    targetPath,
                    e
            );
        } catch (NoSuchFileException e) {
            throw writeException(
                    "Die XML-Datei konnte nicht gespeichert werden, weil ein Bestandteil des Zielpfads nicht vorhanden ist.",
                    targetPath,
                    e
            );
        } catch (FileSystemException e) {
            throw writeException(
                    "Die XML-Datei konnte wegen eines Dateisystemfehlers nicht gespeichert werden.",
                    targetPath,
                    e
            );
        } catch (IOException e) {
            throw writeException(
                    "Die XML-Datei konnte nicht erfolgreich gespeichert werden.",
                    targetPath,
                    e
            );
        }
    }

    private Transformer createTransformer(Path targetPath, LineEnding lineEnding) throws AppException {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();

            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");

            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

            Transformer transformer = factory.newTransformer();

            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");

            transformer.setOutputProperty(OutputKeys.INDENT, lineEnding == LineEnding.NONE ? "no" : "yes");

            return transformer;

        } catch (TransformerConfigurationException | IllegalArgumentException e) {
            throw new AppException(
                    "Die XML-Ausgabe konnte nicht vorbereitet werden.",
                    List.of(new ErrorDetail("Zieldatei", targetPath.toString())),
                    e
            );
        }
    }

    private String serialize(
            Document document,
            Transformer transformer,
            LineEnding lineEnding,
            Path targetPath
    ) throws AppException {
        StringWriter writer = new StringWriter();

        Document source = lineEnding == LineEnding.NONE ? withoutLayout(document) : document;

        try {
            transformer.transform(new DOMSource(source), new StreamResult(writer));

        } catch (TransformerException e) {
            throw new AppException(
                    "Die XML-Datei konnte nicht für das Speichern aufbereitet werden.",
                    transformationDetails(targetPath, e),
                    e
            );
        }

        return applyLineEnding(writer.toString(), lineEnding);
    }

    private List<ErrorDetail> transformationDetails(Path targetPath, TransformerException exception) {
        List<ErrorDetail> details = new ArrayList<>();
        details.add(new ErrorDetail("Zieldatei", targetPath.toString()));

        SourceLocator locator = findLocator(exception);

        if (locator != null) {
            if (locator.getSystemId() != null && !locator.getSystemId().isBlank()) {
                details.add(new ErrorDetail("Fehlerquelle", locator.getSystemId()));
            }

            if (locator.getLineNumber() > 0) {
                String position = "Zeile " + locator.getLineNumber();

                if (locator.getColumnNumber() > 0) {
                    position += ", Spalte " + locator.getColumnNumber();
                }

                details.add(new ErrorDetail("Transformationsfehler erkannt bei", position));
            }
        }

        return List.copyOf(details);
    }

    private SourceLocator findLocator(Throwable throwable) {
        Throwable current = throwable;
        SourceLocator firstLocator = null;

        while (current != null) {
            if (current instanceof TransformerException transformerException) {
                SourceLocator locator = transformerException.getLocator();

                if (locator != null) {
                    if (firstLocator == null) {
                        firstLocator = locator;
                    }

                    if (locator.getLineNumber() > 0) {
                        return locator;
                    }
                }
            }

            current = current.getCause();
        }

        return firstLocator;
    }

    private AppException writeException(String message, Path targetPath, IOException cause) {
        return new AppException(
                message,
                List.of(new ErrorDetail("Zieldatei", targetPath.toString())),
                cause
        );
    }

    private String applyLineEnding(String xml, LineEnding lineEnding) {

        String normalized = xml.replace("\r\n", "\n").replace("\r", "\n");

        String result = normalized.replace("\n", lineEnding.value());

        return lineEnding == LineEnding.NONE
                ? result.replace(TEXT_LINE_BREAK, "&#10;")
                : result;
    }

    // Ohne Zeilenumbrüche entfällt nur die Einrückung zwischen Elementen. Umbrüche im Text gehören zum Inhalt
    // und werden als Zeichenreferenz geschrieben, sonst würden Wörter verschmelzen.
    private static Document withoutLayout(Document document) {
        Document copy = (Document) document.cloneNode(true);
        removeLayout(copy);
        return copy;
    }

    private static void removeLayout(Node parent) {
        boolean hasElements = false;

        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            hasElements |= child instanceof Element;
        }

        Node next;

        for (Node child = parent.getFirstChild(); child != null; child = next) {
            next = child.getNextSibling();

            switch (child.getNodeType()) {
                case Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    if (hasElements && child.getNodeValue().isBlank()) {
                        parent.removeChild(child);
                    } else {
                        // Auch CDATA wird zu Text: Darin wäre die Zeichenreferenz selbst Inhalt.
                        parent.replaceChild(child.getOwnerDocument().createTextNode(
                                child.getNodeValue().replace("\n", TEXT_LINE_BREAK)), child);
                    }
                }
                case Node.COMMENT_NODE, Node.PROCESSING_INSTRUCTION_NODE ->
                        child.setNodeValue(child.getNodeValue().replace('\n', ' '));
                default -> removeLayout(child);
            }
        }
    }

    // Prüft die Bytes, die gleich in der Datei stehen. Ein Zeichen, das XML nicht kennt, fällt erst hier auf.
    private void requireWellFormed(byte[] bytes, Path targetPath) throws AppException {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.newSAXParser().parse(new ByteArrayInputStream(bytes), new DefaultHandler());

        } catch (SAXException e) {
            throw new AppException(
                    "Die XML-Datei wurde nicht gespeichert, weil ihr Inhalt kein gültiges XML ergibt.",
                    List.of(
                            new ErrorDetail("Zieldatei", targetPath.toString()),
                            new ErrorDetail("Parser-Hinweis", String.valueOf(e.getMessage()))
                    ),
                    e
            );
        } catch (ParserConfigurationException | IOException e) {
            throw new AppException(
                    "Die XML-Ausgabe konnte vor dem Speichern nicht geprüft werden.",
                    List.of(new ErrorDetail("Zieldatei", targetPath.toString())),
                    e
            );
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist in jeder Java-Laufzeit vorhanden.", e);
        }
    }

    // Erst in eine eigene Temp-Datei im Zielordner schreiben, dann veröffentlichen.
    // Aufgeräumt wird nur diese Temp-Datei, nie die Zieldatei oder eine andere fremde Datei.
    private void writeSafely(Path targetPath, byte[] bytes, boolean replaceExisting) throws IOException {
        Path directory = targetPath.toAbsolutePath().getParent();
        Path tempFile = Files.createTempFile(directory, ".enova-", ".tmp");

        try {
            Files.write(tempFile, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);

            if (replaceExisting) {
                replace(tempFile, targetPath);
            } else {
                publishWithoutReplacing(tempFile, targetPath, bytes);
            }

        } finally {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException cleanupException) {
                // Die Temp-Datei ist versteckt und gehört nur diesem Aufruf; sie bleibt im Zweifel liegen.
            }
        }
    }

    // Veröffentlicht atomar und ohne Ersetzen: Ein harter Link entsteht nur, wenn die Zieldatei noch nicht existiert,
    // und zeigt sofort auf den vollständigen Inhalt. Eine bestehende Datei führt zu FileAlreadyExistsException.
    private void publishWithoutReplacing(Path tempFile, Path targetPath, byte[] bytes) throws IOException {
        try {
            Files.createLink(targetPath, tempFile);
            return;
        } catch (UnsupportedOperationException e) {
            // Dateisystem ohne harte Links: weiter unten exklusiv anlegen.
        } catch (FileAlreadyExistsException e) {
            throw e;
        } catch (FileSystemException e) {
            if (Files.exists(targetPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException(targetPath.toString());
            }
            // Links nicht erlaubt (etwa FAT oder Netzlaufwerk): weiter unten exklusiv anlegen.
        }

        // Exklusives Anlegen ist ebenfalls atomar ohne Ersetzen; scheitert danach das Schreiben,
        // wird nur diese selbst angelegte Datei entfernt.
        try (var out = Files.newOutputStream(targetPath, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            try {
                out.write(bytes);
            } catch (IOException | RuntimeException e) {
                out.close();
                try {
                    Files.deleteIfExists(targetPath);
                } catch (IOException cleanupException) {
                    e.addSuppressed(cleanupException);
                }
                throw e;
            }
        }
    }

    private void replace(Path tempFile, Path targetPath) throws IOException {
        try {
            Files.move(
                    tempFile,
                    targetPath,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
