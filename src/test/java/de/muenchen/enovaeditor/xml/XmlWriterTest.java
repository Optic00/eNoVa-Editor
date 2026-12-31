package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XmlWriterTest {

    @TempDir
    Path tempDir;

    private XmlWriter writer() throws Exception {
        Path application = Files.createDirectories(tempDir.resolve("app"));
        Files.copy(Path.of("xml-output-config.xml"), application.resolve("xml-output-config.xml"));
        Files.createDirectories(tempDir.resolve("out"));
        return new XmlWriter(application);
    }

    @Test
    void returnsTheHashOfTheWrittenBytesAndLeavesNoTempFile() throws Exception {
        XmlWriter writer = writer();
        Path target = tempDir.resolve("out").resolve("antwort.xml");

        String sha256 = writer.write(document(), target.toFile());

        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(target))),
                sha256);
        assertEquals(List.of(target), files());
    }

    @Test
    void neverReplacesOrRemovesAnExistingFile() throws Exception {
        XmlWriter writer = writer();
        Path target = Files.writeString(tempDir.resolve("out").resolve("antwort.xml"), "fremde Datei");

        AppException exception = assertThrows(AppException.class,
                () -> writer.write(document(), target.toFile()));

        assertTrue(exception.getMessage().contains("bereits existiert"), exception.getMessage());
        assertEquals("fremde Datei", Files.readString(target));
        assertEquals(List.of(target), files());
    }

    @Test
    void withoutLineBreaksOnlyTheIndentationDisappears() throws Exception {
        XmlWriter writer = writer();
        Path config = tempDir.resolve("app").resolve("xml-output-config.xml");
        Files.writeString(config, Files.readString(config)
                .replaceFirst("(?s)<lineEnding>.*?</lineEnding>", "<lineEnding>NONE</lineEnding>"));
        Path source = Files.writeString(tempDir.resolve("quelle.xml"),
                "<a>\n  <!-- eins\nzwei -->\n  <b>Haus\nHof</b>\n  <c><![CDATA[x < y\n&#10;]]></c>\n</a>");
        Path target = tempDir.resolve("out").resolve("antwort.xml");

        writer.write(new XmlLoader().load(source.toFile()), target.toFile());

        String written = Files.readString(target);
        assertFalse(written.contains("\n"), written);
        assertTrue(written.contains("<!-- eins zwei --><b>Haus&#10;Hof</b><c>"), written);

        Document read = new XmlLoader().load(target.toFile());
        assertEquals("Haus\nHof", read.getElementsByTagName("b").item(0).getTextContent());
        assertEquals("x < y\n&#10;", read.getElementsByTagName("c").item(0).getTextContent());
    }

    @Test
    void neverWritesAFileThatNoParserCanRead() throws Exception {
        XmlWriter writer = writer();
        Document document = document();
        document.getDocumentElement().setTextContent("AZ\u0001");

        assertThrows(AppException.class,
                () -> writer.write(document, tempDir.resolve("out").resolve("antwort.xml").toFile()));
        assertEquals(List.of(), files());
    }

    private List<Path> files() throws Exception {
        try (var listing = Files.list(tempDir.resolve("out"))) {
            return listing.toList();
        }
    }

    private static Document document() throws Exception {
        Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        document.appendChild(document.createElement("antwort"));
        return document;
    }
}
