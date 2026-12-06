package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.template.TemplateLoader;
import de.muenchen.enovaeditor.template.XPathTemplateRenderer;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnovaEditorAnswerTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String BASE_NAME = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach";

    private static final String DECISIONS_XPATH =
            "/tns:nachricht.enova.entscheidung.2900003/tns:fachdaten"
                    + "/tns:auswahl_GegenstandDerNachricht/tns:sachentscheidung";

    @TempDir
    Path tempDir;

    private EditorHome home;
    private Path work;
    private EnovaEditor editor;
    private OpenedMessage message;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        work = tempDir.resolve("work");
        editor = EnovaEditor.load(home, TestHome.CLOCK);
        message = editor.open(TestHome.copyDemoMessage(SEVERAL_REQUESTS, work));
    }

    @Test
    void writesAnswerNextToTheMessage() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(
                new DecisionChoice("012", "021"),
                new DecisionChoice("011", "019")));

        assertEquals(work.resolve(BASE_NAME + "-Output-" + TestHome.TIMESTAMP + ".xml"), answer.xmlPath());
        assertEquals(work.resolve(BASE_NAME + "-Output-" + TestHome.TIMESTAMP + ".htm"), answer.htmlPath());
        assertTrue(Files.exists(answer.xmlPath()));
        assertFalse(Files.exists(answer.htmlPath()));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());

        assertEquals(List.of("021", "019"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
        assertEquals(
                List.of(
                        "Antwort auf die Frage: " + editor.configuration().requestLabel("012") + " (012)",
                        "Antwort auf die Frage: " + editor.configuration().requestLabel("011") + " (011)"
                ),
                texts(saved, DECISIONS_XPATH + "/tns:hinweise_sonstige")
        );
        assertEquals(List.of("AZ-81"), texts(saved,
                "//tns:aktenzeichen[. = 'AZ-81']"));
    }

    @Test
    void answerPreviewShowsTheSavedAnswer() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(new DecisionChoice("011", "019")));

        Path preview = editor.writeAnswerPreview(answer);

        assertEquals(answer.htmlPath(), preview);

        String expected = new XPathTemplateRenderer().render(
                new TemplateLoader().loadOutputTemplate(),
                answer.document()
        );

        assertEquals(expected, Files.readString(preview));
    }

    @Test
    void answerStaysWhenThePreviewFails() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(new DecisionChoice("011", "019")));
        Files.delete(home.applicationDirectory().resolve("Output.htm"));

        AppException exception = assertThrows(AppException.class, () -> editor.writeAnswerPreview(answer));

        assertEquals("Die Datei \"Output.htm\" wurde nicht gefunden.", exception.getMessage());
        assertTrue(Files.exists(answer.xmlPath()));
    }

    @Test
    void answerIsNotWrittenTwiceUnderTheSameName() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(new DecisionChoice("011", "019")));

        AppException exception = assertThrows(AppException.class,
                () -> editor.writeAnswer(message, request(new DecisionChoice("011", "020"))));

        assertEquals(
                "Die XML-Datei konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.",
                exception.getMessage()
        );
        assertEquals(List.of("019"), texts(
                new XmlLoader().load(answer.xmlPath().toFile()),
                DECISIONS_XPATH + "/tns:sachentscheidung/code"));
    }

    @Test
    void brokenTransformationRuleWritesNothing() throws Exception {
        Files.writeString(home.applicationDirectory().resolve("answer-transform.xsl"), "<kein-xslt/>");

        assertThrows(AppException.class,
                () -> editor.writeAnswer(message, request(new DecisionChoice("011", "019"))));

        assertOnlyTheMessageExists();
    }

    @Test
    void rejectsIncompleteInput() throws Exception {
        Path caseworkers = home.applicationDirectory().resolve("caseworkers.xml");
        List<DecisionChoice> decisions = List.of(new DecisionChoice("011", "019"));

        assertMessage("Für die Antwort fehlt das Aktenzeichen.",
                new AnswerRequest(" ", "Bürgermeister", caseworkers, decisions));
        assertMessage("Für die Antwort ist keine Sachbearbeitung ausgewählt.",
                new AnswerRequest("AZ-81", "", caseworkers, decisions));
        assertMessage("Für die Antwort ist keine Sachbearbeitung ausgewählt.",
                new AnswerRequest("AZ-81", "Bürgermeister", null, decisions));
        assertMessage("Für die Antwort ist keine Sachentscheidung angegeben.",
                new AnswerRequest("AZ-81", "Bürgermeister", caseworkers, List.of()));

        assertOnlyTheMessageExists();
    }

    @Test
    void rejectsDecisionThatTheRequestDoesNotAllow() throws Exception {
        AppException exception = assertThrows(AppException.class,
                () -> editor.writeAnswer(message, request(new DecisionChoice("011", "gibt-es-nicht"))));

        assertEquals("Die Sachentscheidung ist für das Ersuchen nicht zulässig.", exception.getMessage());
        assertEquals(
                List.of(new ErrorDetail("Request-Code", "011"), new ErrorDetail("Decision-Code", "gibt-es-nicht")),
                exception.details()
        );
        assertOnlyTheMessageExists();
    }

    @Test
    void rejectsUnknownRequests() throws Exception {
        assertMessage("Für das Ersuchen ist keine Entscheidungszuordnung konfiguriert.",
                request(new DecisionChoice("unbekannt", "023")));
    }

    // Wie vor der Trennung von Oberfläche und Fachlogik: Ein wiederholtes Ersuchen wird je Formularzeile beantwortet.
    @Test
    void repeatedRequestIsAnsweredInTheGivenOrder() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(
                new DecisionChoice("011", "019"),
                new DecisionChoice("012", "021"),
                new DecisionChoice("011", "020")));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());

        assertEquals(List.of("019", "021", "020"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
    }

    private AnswerRequest request(DecisionChoice... decisions) {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(decisions)
        );
    }

    private void assertMessage(String expected, AnswerRequest request) {
        AppException exception = assertThrows(AppException.class, () -> editor.writeAnswer(message, request));

        assertEquals(expected, exception.getMessage());
    }

    private void assertOnlyTheMessageExists() throws Exception {
        try (var files = Files.list(work)) {
            assertEquals(List.of(message.path()), files.toList());
        }
    }

    private static List<String> texts(Document document, String xpath) throws Exception {
        return new XPathReader().findNodes(document, xpath).stream().map(Node::getTextContent).toList();
    }
}
