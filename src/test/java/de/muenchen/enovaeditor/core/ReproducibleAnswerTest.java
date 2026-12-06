package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReproducibleAnswerTest {

    private static final String MESSAGE = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String MESSAGE_ID = "00000000-0000-4000-8000-000000000001";
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-06T12:00:00+01:00");

    @TempDir
    Path tempDir;

    @Test
    void sameInputGivesSameBytes() throws Exception {
        EditorHome home = TestHome.create(tempDir);

        SavedAnswer first = answer(home, tempDir.resolve("a"), request(home).withIdentity(MESSAGE_ID, CREATED_AT));
        SavedAnswer second = answer(home, tempDir.resolve("b"), request(home).withIdentity(MESSAGE_ID, CREATED_AT));

        assertArrayEquals(Files.readAllBytes(first.xmlPath()), Files.readAllBytes(second.xmlPath()));
        assertEquals(first.sha256(), second.sha256());
    }

    @Test
    void savedAnswerCarriesIdentityAndHashOfTheFile() throws Exception {
        EditorHome home = TestHome.create(tempDir);

        SavedAnswer answer = answer(home, tempDir.resolve("a"), request(home).withIdentity(MESSAGE_ID, CREATED_AT));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        XPathReader xpath = new XPathReader();

        assertEquals(MESSAGE_ID, xpath.findNodes(saved,
                "//tns:nachrichtenkopf/tns:absender/tns:eigeneNachrichtenID").getFirst().getTextContent());
        assertEquals("2026-12-06T12:00:00+01:00", xpath.findNodes(saved,
                "//tns:nachrichtenkopf/tns:erstellungszeitpunkt").getFirst().getTextContent());
        assertEquals(MESSAGE_ID, answer.messageId());
        assertEquals(CREATED_AT, answer.createdAt());
        assertEquals(sha256(answer.xmlPath()), answer.sha256());
    }

    @Test
    void withoutIdentityTheEditorCreatesANewIdAndUsesItsClock() throws Exception {
        EditorHome home = TestHome.create(tempDir);

        SavedAnswer first = answer(home, tempDir.resolve("a"), request(home));
        SavedAnswer second = answer(home, tempDir.resolve("b"), request(home));

        assertNotEquals(first.messageId(), second.messageId());
        assertEquals(OffsetDateTime.now(TestHome.CLOCK), first.createdAt());
    }

    @Test
    void headerFieldsMissingInTheRequestAreCompletedWithoutEmptyElements() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        EnovaEditor editor = EnovaEditor.load(home, TestHome.CLOCK);
        Path input = TestHome.copyDemoMessage(MESSAGE, tempDir.resolve("a"));
        Files.writeString(input, Files.readString(input)
                .replaceFirst("<tns:erstellungszeitpunkt>[^<]*</tns:erstellungszeitpunkt>", "")
                .replaceFirst("<tns:eigeneNachrichtenID>[^<]*</tns:eigeneNachrichtenID>", ""));

        SavedAnswer answer = editor.writeAnswer(editor.open(input), request(home).withIdentity(MESSAGE_ID, CREATED_AT));
        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        XPathReader xpath = new XPathReader();

        assertEquals("2026-12-06T12:00:00+01:00",
                xpath.findNodes(saved, "//tns:nachrichtenkopf/*[1][self::tns:erstellungszeitpunkt]")
                        .getFirst().getTextContent().strip());
        // Ohne ID im Ersuchen gibt es keine fremde Nachrichten-ID; ein leeres Element lehnt das Schema ab.
        assertEquals(0, xpath.findNodes(saved, "//tns:empfaenger/tns:fremdeNachrichtenID").size());
    }

    @Test
    void messageIdIsAddedWhenTheRequestHasNone() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        EnovaEditor editor = EnovaEditor.load(home, TestHome.CLOCK);
        Path input = TestHome.copyDemoMessage(MESSAGE, tempDir.resolve("a"));
        Files.writeString(input, Files.readString(input)
                .replaceFirst("<tns:eigeneNachrichtenID>[^<]*</tns:eigeneNachrichtenID>", ""));

        SavedAnswer answer = editor.writeAnswer(editor.open(input), request(home).withIdentity(MESSAGE_ID, CREATED_AT));

        assertEquals(MESSAGE_ID, new XPathReader().findNodes(new XmlLoader().load(answer.xmlPath().toFile()),
                "//tns:nachrichtenkopf/tns:absender/tns:eigeneNachrichtenID").getFirst().getTextContent().strip());
    }

    @Test
    void rejectsAMessageIdThatIsNoUuid() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        EnovaEditor editor = EnovaEditor.load(home, TestHome.CLOCK);
        Path work = tempDir.resolve("a");
        OpenedMessage message = editor.open(TestHome.copyDemoMessage(MESSAGE, work));

        AppException exception = assertThrows(AppException.class, () -> editor.writeAnswer(message,
                request(home).withIdentity("antwort-1", CREATED_AT)));

        assertEquals("Die Nachrichten-ID ist keine UUID.", exception.getMessage());

        try (var files = Files.list(work)) {
            assertEquals(List.of(message.path()), files.toList());
        }
    }

    private static SavedAnswer answer(EditorHome home, Path work, AnswerRequest request) throws Exception {
        EnovaEditor editor = EnovaEditor.load(home, TestHome.CLOCK);
        return editor.writeAnswer(editor.open(TestHome.copyDemoMessage(MESSAGE, work)), request);
    }

    private static AnswerRequest request(EditorHome home) {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(new DecisionChoice("011", "019"), new DecisionChoice("012", "021"))
        );
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
}
