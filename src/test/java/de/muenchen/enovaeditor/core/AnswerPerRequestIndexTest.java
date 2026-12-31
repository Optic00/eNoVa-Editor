package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnswerPerRequestIndexTest {

    private static final String DEMO = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String DECISIONS_XPATH =
            "/tns:nachricht.enova.entscheidung.2900003/tns:fachdaten"
                    + "/tns:auswahl_GegenstandDerNachricht/tns:sachentscheidung";

    @TempDir
    Path tempDir;

    private EditorHome home;
    private Path work;
    private EnovaEditor editor;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        work = tempDir.resolve("work");
        editor = EnovaEditor.load(home, TestHome.CLOCK);
    }

    @Test
    void repeatedRequestCodeIsAnsweredPerPosition() throws Exception {
        OpenedMessage message = open(new String[]{"018", "Flurstück 12/1"}, new String[]{"018", "Flurstück 12/2"});

        SavedAnswer answer = editor.writeAnswer(message, request(
                DecisionChoice.forRequestAt(2, "018", "003"),
                DecisionChoice.forRequestAt(1, "018", "001")));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        String label = editor.configuration().requestLabel("018");

        assertEquals(List.of("001", "003"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
        assertEquals(
                List.of(
                        "Antwort auf die Frage: " + label + " (018), Ersuchen 1: Flurstück 12/1",
                        "Antwort auf die Frage: " + label + " (018), Ersuchen 2: Flurstück 12/2"
                ),
                texts(saved, DECISIONS_XPATH + "/tns:hinweise_sonstige")
        );
    }

    @Test
    void withoutPositionARepeatedCodeFollowsTheGivenOrder() throws Exception {
        OpenedMessage message = open(new String[]{"018", null}, new String[]{"018", null});

        SavedAnswer answer = editor.writeAnswer(message, request(
                new DecisionChoice("018", "003"),
                new DecisionChoice("018", "001")));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        String label = "Antwort auf die Frage: " + editor.configuration().requestLabel("018") + " (018)";

        assertEquals(List.of("003", "001"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
        // Zwei gleiche Fragen bleiben nur mit der Position unterscheidbar.
        assertEquals(List.of(label + ", Ersuchen 1", label + ", Ersuchen 2"),
                texts(saved, DECISIONS_XPATH + "/tns:hinweise_sonstige"));
    }

    @Test
    void anAnswerWithoutPositionBelongsToTheOpenOccurrence() throws Exception {
        OpenedMessage message = open(new String[]{"018", null}, new String[]{"018", "Garten"});

        SavedAnswer answer = editor.writeAnswer(message, request(
                DecisionChoice.forRequestAt(1, "018", "001"),
                new DecisionChoice("018", "003"),
                new DecisionChoice("018", "003")));

        String label = "Antwort auf die Frage: " + editor.configuration().requestLabel("018") + " (018)";

        assertEquals(List.of(label + ", Ersuchen 1", label + ", Ersuchen 2: Garten", label),
                texts(new XmlLoader().load(answer.xmlPath().toFile()), DECISIONS_XPATH + "/tns:hinweise_sonstige"));
    }

    @Test
    void positionsLeaveTheHintOfANonRepeatedRequestUnchanged() throws Exception {
        OpenedMessage message = open(new String[]{"001", "Hinweis"}, new String[]{"018", null});

        SavedAnswer answer = editor.writeAnswer(message, request(
                DecisionChoice.forRequestAt(1, "001", firstAllowed("001"))));

        assertEquals(List.of("Antwort auf die Frage: " + editor.configuration().requestLabel("001") + " (001)"),
                texts(new XmlLoader().load(answer.xmlPath().toFile()), DECISIONS_XPATH + "/tns:hinweise_sonstige"));
    }

    @Test
    void rejectsACodeThatDoesNotMatchThePosition() throws Exception {
        OpenedMessage message = open(new String[]{"001", null}, new String[]{"004", null}, new String[]{"018", null});

        assertRejected(AnswerRejectedException.Reason.ANSWER_MISMATCH, 3, message, request(
                DecisionChoice.forRequestAt(1, "001", firstAllowed("001")),
                DecisionChoice.forRequestAt(3, "004", firstAllowed("004"))));
    }

    @Test
    void rejectsUnknownAndDuplicatePositions() throws Exception {
        OpenedMessage message = open(new String[]{"018", null}, new String[]{"018", null});

        assertRejected(AnswerRejectedException.Reason.REQUEST_INDEX_UNKNOWN, 3, message, request(
                DecisionChoice.forRequestAt(3, "018", "001")));
        assertRejected(AnswerRejectedException.Reason.REQUEST_INDEX_UNKNOWN, 0, message, request(
                DecisionChoice.forRequestAt(0, "018", "001")));
        assertRejected(AnswerRejectedException.Reason.ANSWER_DUPLICATE, 1, message, request(
                DecisionChoice.forRequestAt(1, "018", "001"),
                DecisionChoice.forRequestAt(1, "018", "003")));
    }

    @Test
    void positionsAndAddedQuestionsCanBeMixedAsInTheForm() throws Exception {
        OpenedMessage message = open(new String[]{"018", null}, new String[]{"018", null});

        SavedAnswer answer = editor.writeAnswer(message, request(
                new DecisionChoice("011", "019"),
                DecisionChoice.forRequestAt(2, "018", "003"),
                DecisionChoice.forRequestAt(1, "018", "001")));

        assertEquals(List.of("001", "003", "019"), texts(new XmlLoader().load(answer.xmlPath().toFile()),
                DECISIONS_XPATH + "/tns:sachentscheidung/code"));
    }

    @Test
    void completeAnswerNeedsEveryRequest() throws Exception {
        OpenedMessage message = open(new String[]{"001", null}, new String[]{"004", null}, new String[]{"018", null});

        assertRejected(AnswerRejectedException.Reason.ANSWER_MISSING, 2, message, request(
                DecisionChoice.forRequestAt(1, "001", firstAllowed("001")),
                DecisionChoice.forRequestAt(3, "018", "001")).requiringEveryRequest());
        assertRejected(AnswerRejectedException.Reason.ANSWER_MISSING, 2, message, request(
                new DecisionChoice("001", firstAllowed("001")),
                new DecisionChoice("018", "001")).requiringEveryRequest());
        assertRejected(AnswerRejectedException.Reason.ANSWER_MISMATCH, null, message, request(
                new DecisionChoice("001", firstAllowed("001")),
                new DecisionChoice("004", firstAllowed("004")),
                new DecisionChoice("018", "001"),
                new DecisionChoice("011", "019")).requiringEveryRequest());

        editor.writeAnswer(message, request(
                DecisionChoice.forRequestAt(1, "001", firstAllowed("001")),
                DecisionChoice.forRequestAt(2, "004", firstAllowed("004")),
                DecisionChoice.forRequestAt(3, "018", "001")).requiringEveryRequest());
    }

    @Test
    void partialAnswerStaysAllowedWithoutTheCompleteFlag() throws Exception {
        OpenedMessage message = open(new String[]{"001", null}, new String[]{"004", null});

        editor.writeAnswer(message, request(DecisionChoice.forRequestAt(2, "004", firstAllowed("004"))));
    }

    private void assertRejected(
            AnswerRejectedException.Reason reason,
            Integer index,
            OpenedMessage message,
            AnswerRequest request
    ) throws Exception {
        AnswerRejectedException exception =
                assertThrows(AnswerRejectedException.class, () -> editor.writeAnswer(message, request));

        assertEquals(reason, exception.reason());
        assertEquals(index, exception.requestIndex());

        try (var files = Files.list(work)) {
            assertEquals(List.of(message.path()), files.toList());
        }
    }

    private String firstAllowed(String requestCode) throws AppException {
        return editor.configuration().allowedDecisions(requestCode).getFirst().code();
    }

    private AnswerRequest request(DecisionChoice... decisions) {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(decisions)
        );
    }

    /** Die Demo-Nachricht mit den angegebenen Ersuchen, je Ersuchen Code und Hinweis (oder {@code null}). */
    private OpenedMessage open(String[]... requests) throws Exception {
        Path file = TestHome.copyDemoMessage(DEMO, work);
        String xml = Files.readString(file, StandardCharsets.UTF_8);

        StringBuilder subject = new StringBuilder("<tns:auswahl_GegenstandDerNachricht>");

        for (String[] request : requests) {
            subject.append("<tns:ersuchenSachentscheidung><tns:ersuchenSachentscheidung listVersionID=\"1.1\"><code>")
                    .append(request[0])
                    .append("</code></tns:ersuchenSachentscheidung>");

            if (request[1] != null) {
                subject.append("<tns:hinweise_sonstige>").append(request[1]).append("</tns:hinweise_sonstige>");
            }

            subject.append("</tns:ersuchenSachentscheidung>");
        }

        subject.append("</tns:auswahl_GegenstandDerNachricht>");

        xml = Pattern.compile("<tns:auswahl_GegenstandDerNachricht>.*?</tns:auswahl_GegenstandDerNachricht>", Pattern.DOTALL)
                .matcher(xml)
                .replaceFirst(Matcher.quoteReplacement(subject.toString()));

        Files.writeString(file, xml, StandardCharsets.UTF_8);

        return editor.open(file);
    }

    private static List<String> texts(Document document, String xpath) throws Exception {
        return new XPathReader().findNodes(document, xpath).stream().map(Node::getTextContent).toList();
    }
}
