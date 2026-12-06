package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.validation.SchemaFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnswerAttachmentTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String DOCUMENTS = "//tns:schriftgutobjekte/tns:dokument";

    @TempDir
    Path tempDir;

    private EditorHome home;
    private Path work;
    private EnovaEditor editor;
    private OpenedMessage message;
    private Path letter;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        work = tempDir.resolve("work");
        editor = EnovaEditor.load(home, TestHome.CLOCK);
        message = editor.open(TestHome.copyDemoMessage(SEVERAL_REQUESTS, work));
        letter = Files.writeString(Files.createDirectories(tempDir.resolve("anlagen")).resolve("bescheid.pdf"),
                "%PDF-1.7 synthetischer Bescheid");
    }

    @Test
    void attachmentIsListedAsDocumentWithIdFromItsHash() throws Exception {
        String sha256 = sha256(letter);

        SavedAnswer answer = editor.writeAnswer(message, request().withAttachments(List.of(new Attachment(letter, sha256))));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        AttachedFile attached = answer.attachments().getFirst();

        assertEquals(sha256, attached.sha256());
        assertEquals("bescheid.pdf", attached.fileName());
        assertEquals(List.of("xjustiz_nachricht.xml", "xjustiz_nachricht.xml.pkcs7", "bescheid.pdf"),
                texts(saved, DOCUMENTS + "/tns:xjustiz.fachspezifischeDaten/tns:datei/tns:dateiname"));
        assertEquals(List.of(attached.documentId()), texts(saved,
                DOCUMENTS + "[tns:xjustiz.fachspezifischeDaten/tns:datei/tns:dateiname = 'bescheid.pdf']"
                        + "/tns:identifikation/tns:id"));
        assertEquals(List.of("1", "2"), texts(saved, DOCUMENTS + "/tns:identifikation/tns:nummerImUebergeordnetenContainer"));
    }

    @Test
    void sameContentGivesTheSameDocumentId() throws Exception {
        Path copy = Files.copy(letter, Files.createDirectories(tempDir.resolve("kopie")).resolve("bescheid.pdf"));

        SavedAnswer first = editor.writeAnswer(message, request().withAttachments(List.of(new Attachment(letter, null))));
        OpenedMessage second = editor.open(TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("work2")));
        SavedAnswer again = editor.writeAnswer(second, request().withAttachments(List.of(new Attachment(copy, null))));

        assertEquals(first.attachments().getFirst().documentId(), again.attachments().getFirst().documentId());
    }

    @Test
    void sameContentUnderAnotherNameGetsAnotherDocumentId() throws Exception {
        Path copy = Files.copy(letter, letter.resolveSibling("bescheid-kopie.pdf"));

        SavedAnswer answer = editor.writeAnswer(message, request().withAttachments(List.of(
                new Attachment(letter, null), new Attachment(copy, null))));

        assertEquals(2, answer.attachments().stream().map(AttachedFile::documentId).distinct().count());
    }

    @Test
    void rejectsANameTheAnswerAlreadyUses() throws Exception {
        Path named = Files.writeString(Files.createDirectories(tempDir.resolve("gleich")).resolve("XJustiz_Nachricht.xml"), "x");
        Path signature = Files.writeString(tempDir.resolve("gleich").resolve("xjustiz_nachricht.xml.pkcs7"), "x");

        assertRejected(AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE, new Attachment(named, null));
        assertRejected(AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE, new Attachment(signature, null));
    }

    @Test
    void reservedNamesAreRejectedAlsoWhenTheRequestHasNoDocuments() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("ohne"));
        Files.writeString(input, Files.readString(input)
                .replaceAll("(?s)<tns:schriftgutobjekte>.*</tns:schriftgutobjekte>", ""));
        OpenedMessage withoutDocuments = editor.open(input);
        Path named = Files.writeString(Files.createDirectories(tempDir.resolve("reserviert")).resolve("xjustiz_nachricht.xml"), "x");

        AttachmentException exception = assertThrows(AttachmentException.class, () -> editor.writeAnswer(
                withoutDocuments, request().withAttachments(List.of(new Attachment(named, null)))));

        assertEquals(AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE, exception.reason());
        try (var files = Files.list(input.getParent())) {
            assertEquals(List.of(input), files.toList());
        }
    }

    @Test
    void rejectsAWrongHashAndSavesNothing() throws Exception {
        assertRejected(AttachmentException.Reason.ATTACHMENT_HASH, new Attachment(letter, "00".repeat(32)));
    }

    @Test
    void rejectsAMissingFileAndDuplicateNames() throws Exception {
        assertRejected(AttachmentException.Reason.ATTACHMENT_MISSING, new Attachment(tempDir.resolve("fehlt.pdf"), null));

        Path other = Files.writeString(Files.createDirectories(tempDir.resolve("andere")).resolve("bescheid.pdf"), "x");
        assertRejected(AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE,
                new Attachment(letter, null), new Attachment(other, null));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "XJUSTIZ_SCHEMA", matches = ".+")
    void answerWithAttachmentMatchesTheXJustizSchema() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message,
                request().withAttachments(List.of(new Attachment(letter, null, "017", "105"))));

        SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(Path.of(System.getenv("XJUSTIZ_SCHEMA")).toFile())
                .newValidator()
                .validate(new javax.xml.transform.stream.StreamSource(answer.xmlPath().toFile()));
    }

    private void assertRejected(AttachmentException.Reason reason, Attachment... attachments) throws Exception {
        AttachmentException exception = assertThrows(AttachmentException.class,
                () -> editor.writeAnswer(message, request().withAttachments(List.of(attachments))));

        assertEquals(reason, exception.reason());

        try (var files = Files.list(work)) {
            assertEquals(List.of(message.path()), files.toList());
        }
    }

    private AnswerRequest request() {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(new DecisionChoice("011", "019"), new DecisionChoice("012", "021"), new DecisionChoice("013", "023"))
        );
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static List<String> texts(Document document, String xpath) throws Exception {
        return new XPathReader().findNodes(document, xpath).stream().map(Node::getTextContent).toList();
    }
}
