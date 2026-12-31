package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.template.TemplateLoader;
import de.muenchen.enovaeditor.template.XPathTemplateRenderer;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    @Test
    void listsTheAffectedPropertiesByPosition() throws Exception {
        assertEquals(
                List.of(
                        new Parcel(1, "Aberlestraße 34, 81379 München; Gemarkung 8694, Flurstück 306/46"),
                        new Parcel(2, "Huberstraße 18, 81377 München; Gemarkung 8685, Flurstück 306/46; "
                                + "Gemarkung 8685, Flurstück 307")
                ),
                editor.parcels(message)
        );
    }

    @Test
    void partialDecisionsBecomeSeparateDecisionsNamingTheirProperties() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(
                new DecisionChoice("011", "019"),
                DecisionChoice.forParcels("012", "021", 1),
                DecisionChoice.forParcels("012", "022", 2),
                new DecisionChoice("013", "023")));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());
        String label = "Antwort auf die Frage: " + editor.configuration().requestLabel("012") + " (012)";

        assertEquals(List.of("019", "021", "022", "023"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
        assertEquals(
                List.of(
                        label + "; gilt für Grundstück 1: Aberlestraße 34, 81379 München; Gemarkung 8694, Flurstück 306/46",
                        label + "; gilt für Grundstück 2: Huberstraße 18, 81377 München; Gemarkung 8685, Flurstück 306/46; "
                                + "Gemarkung 8685, Flurstück 307"
                ),
                texts(saved, DECISIONS_XPATH + "/tns:hinweise_sonstige").subList(1, 3)
        );
    }

    @Test
    void onePartialDecisionMayCoverSeveralProperties() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(DecisionChoice.forParcels("011", "019", 2, 1)));

        Document saved = new XmlLoader().load(answer.xmlPath().toFile());

        assertEquals(List.of("019"), texts(saved, DECISIONS_XPATH + "/tns:sachentscheidung/code"));
        assertTrue(texts(saved, DECISIONS_XPATH + "/tns:hinweise_sonstige").getFirst()
                .endsWith("; gilt für Grundstück 2: Huberstraße 18, 81377 München; Gemarkung 8685, Flurstück 306/46; "
                        + "Gemarkung 8685, Flurstück 307; Grundstück 1: Aberlestraße 34, 81379 München; "
                        + "Gemarkung 8694, Flurstück 306/46"));
    }

    @Test
    void rejectsPartialDecisionsThatDoNotCoverEveryPropertyExactlyOnce() throws Exception {
        assertMessage("Die Teilentscheidungen zu einem Ersuchen decken nicht alle Grundstücke ab.",
                request(DecisionChoice.forParcels("012", "021", 1)));
        assertMessage("Für ein Grundstück ist zu demselben Ersuchen mehr als eine Entscheidung angegeben.",
                request(DecisionChoice.forParcels("012", "021", 1, 2), DecisionChoice.forParcels("012", "022", 2)));
        assertMessage("Die Nachricht enthält das angegebene Grundstück nicht.",
                request(DecisionChoice.forParcels("012", "021", 1, 3)));
        assertMessage("Die Nachricht enthält das angegebene Grundstück nicht.",
                request(DecisionChoice.forParcels("012", "021", 0)));
        assertMessage("Zu einem Ersuchen sind Teilentscheidungen und eine Entscheidung für alle Grundstücke zugleich "
                        + "angegeben.",
                request(DecisionChoice.forParcels("012", "021", 1), new DecisionChoice("012", "022")));

        assertOnlyTheMessageExists();
    }

    @Test
    void rejectionsOfPartialDecisionsCarryAFixedCodeAndThePosition() throws Exception {
        AnswerRejectedException mixed = assertThrows(AnswerRejectedException.class, () -> editor.writeAnswer(message,
                request(DecisionChoice.forParcels("012", "021", 1), new DecisionChoice("012", "022"))));

        assertEquals(AnswerRejectedException.Reason.PARCEL_SCOPE_MIXED, mixed.reason());
        assertEquals(2, mixed.requestIndex());

        AnswerRejectedException missing = assertThrows(AnswerRejectedException.class, () -> editor.writeAnswer(message,
                request(DecisionChoice.forRequestAt(3, "013", "023").withParcels(2))));

        assertEquals(AnswerRejectedException.Reason.PARCEL_MISSING, missing.reason());
        assertEquals(3, missing.requestIndex());
    }

    @Test
    void namesTheMissingProperties() throws Exception {
        AppException exception = assertThrows(AppException.class,
                () -> editor.writeAnswer(message, request(DecisionChoice.forParcels("012", "021", 2))));

        assertEquals(
                List.of(new ErrorDetail("Request-Code", "012"), new ErrorDetail("Grundstücke ohne Entscheidung", "1")),
                exception.details()
        );
    }

    @Test
    void rejectsPartialDecisionsForARepeatedRequest() throws Exception {
        Path repeated = work.resolve("wiederholt.xml");
        Files.writeString(repeated, Files.readString(message.path()).replace("<code>013</code>", "<code>012</code>"));
        OpenedMessage repeatedMessage = editor.open(repeated);

        AppException exception = assertThrows(AppException.class, () -> editor.writeAnswer(repeatedMessage, request(
                DecisionChoice.forParcels("012", "021", 1),
                DecisionChoice.forParcels("012", "022", 2))));

        assertEquals(
                "Teilentscheidungen je Grundstück sind für ein Ersuchen, das die Nachricht mehrfach enthält, "
                        + "nur mit Position möglich.",
                exception.getMessage()
        );
    }

    /**
     * Prüft die Antwort mit Teilentscheidungen gegen das echte XJustiz-Schema, wenn die Umgebungsvariable
     * {@code XJUSTIZ_SCHEMA} auf {@code xjustiz_2900_dabag_3_3.xsd} eines entpackten Schemasatzes zeigt.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "XJUSTIZ_SCHEMA", matches = ".+")
    void answerWithPartialDecisionsMatchesTheXJustizSchema() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, request(
                DecisionChoice.forParcels("011", "019", 1),
                DecisionChoice.forParcels("011", "020", 2),
                new DecisionChoice("012", "021"),
                new DecisionChoice("013", "023")));

        SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(Path.of(System.getenv("XJUSTIZ_SCHEMA")).toFile())
                .newValidator()
                .validate(new StreamSource(answer.xmlPath().toFile()));
    }

    // Der ursprüngliche Absender verweist auf Rolle 1, die es hier nicht gibt; die Nummer bleibt deshalb frei.
    @Test
    void messageWithoutProceedingsStillNamesTheCaseworker() throws Exception {
        assertCaseworkerIsSender(changed("(?s)<tns:verfahrensdaten>.*?</tns:verfahrensdaten>", ""), "2");
    }

    @Test
    void messageWithoutSenderReferenceStillNamesTheCaseworker() throws Exception {
        OpenedMessage changed = changed(
                "(?s)(<tns:absender>.*?)<tns:auswahl_verweisGrunddaten>.*?</tns:auswahl_verweisGrunddaten>", "$1");

        assertCaseworkerIsSender(changed, null);
    }

    // Rollennummern sind laut Schema freier Text; auch große Zahlen müssen als ganze Zahl weitergezählt werden.
    @Test
    void countsRoleNumbersAsIntegersAndIgnoresOthers() throws Exception {
        String first = "(?s)(<tns:beteiligung>.*?<tns:rollennummer>)[^<]*";

        assertCaseworkerIsSender(changed(first, "$1K-4"), null);
        assertCaseworkerIsSender(changed(first, "$11000000"), "1000001");
    }

    // Laut Schema darf der Absender auch ein Gericht mit Routing-Information sein oder auf eine Instanz verweisen.
    @Test
    void nothingOfTheOriginalSenderStaysInTheSender() throws Exception {
        OpenedMessage changed = changed("(?s)(<tns:absender>\\s*)<tns:informationen>.*?</tns:informationen>", """
                $1<tns:informationen><tns:auswahl_kommunikationspartner>
                <tns:gericht listVersionID="3.3"><code>D2601</code></tns:gericht></tns:auswahl_kommunikationspartner>
                <tns:routingInformationAusSafeverzeichnis>DE.Justiz.fremd</tns:routingInformationAusSafeverzeichnis>
                <tns:auswahl_verweisGrunddaten><tns:ref.instanznummer>1</tns:ref.instanznummer>
                </tns:auswahl_verweisGrunddaten></tns:informationen>""");

        Document saved = new XmlLoader().load(editor.writeAnswer(changed, request(new DecisionChoice("011", "019")))
                .xmlPath().toFile());
        String sender = "//tns:absender/tns:informationen";

        assertEquals(List.of(TestHome.SENDER), texts(saved, sender + "/tns:auswahl_kommunikationspartner/*"));
        assertEquals(List.of(), texts(saved, sender + "/tns:routingInformationAusSafeverzeichnis"));
        assertEquals(List.of(), texts(saved, sender + "//tns:ref.instanznummer"));
        assertEquals(1, texts(saved, sender + "//tns:ref.rollennummer[not(*)]").size());
        assertEquals(List.of("D2601"), texts(saved, "//tns:empfaenger//tns:gericht/code"));
    }

    @Test
    void onlyTheOwnInstanceGetsTheSenderName() throws Exception {
        String instances = "(?s)<tns:instanzdaten>.*?</tns:instanzdaten>";
        String two = instance(1, "Landratsamt Beispielkreis") + instance(2, "LH München");
        String names = "//tns:instanzdaten/tns:auswahl_instanzbehoerde/tns:sonstige";

        // Der Name des Empfängers entscheidet; ein ausdrücklicher Verweis geht vor.
        assertEquals(List.of("Landratsamt Beispielkreis", TestHome.SENDER), answerTexts(changed(instances, two), names));

        OpenedMessage byReference = changed("(?s)(<tns:empfaenger>.*?)(</tns:informationen>.*?)" + instances,
                "$1<tns:auswahl_verweisGrunddaten><tns:ref.instanznummer>1</tns:ref.instanznummer>"
                        + "</tns:auswahl_verweisGrunddaten>$2" + two);

        assertEquals(List.of(TestHome.SENDER, "LH München"), answerTexts(byReference, names));

        OpenedMessage unknown = changed(instances, instance(1, "Stelle A") + instance(2, "Stelle B"));

        assertEquals(List.of(TestHome.SENDER, "Stelle B"), answerTexts(unknown, names));
    }

    // Ein Verweis ohne Rolle darf in der Antwort nicht auf die Sachbearbeitung zeigen.
    @Test
    void newRoleNumberAvoidsReferencesToMissingRoles() throws Exception {
        OpenedMessage changed = changed("(?s)(<tns:absender>.*?<tns:ref.rollennummer>\\s*<tns:ref.rollennummer>)[^<]*",
                "$1500");

        assertCaseworkerIsSender(changed, "501");
    }

    private static String instance(int number, String name) {
        return "<tns:instanzdaten><tns:instanznummer>" + number + "</tns:instanznummer><tns:auswahl_instanzbehoerde>"
                + "<tns:sonstige>" + name + "</tns:sonstige></tns:auswahl_instanzbehoerde></tns:instanzdaten>";
    }

    private List<String> answerTexts(OpenedMessage changed, String xpath) throws Exception {
        SavedAnswer answer = editor.writeAnswer(changed, request(new DecisionChoice("011", "019")));

        return texts(new XmlLoader().load(answer.xmlPath().toFile()), xpath);
    }

    @Test
    void rejectsCharactersThatXJustizDoesNotAllowInTheFileNumber() throws Exception {
        for (String fileNumber : List.of("AZ 1 \u2013 2", "AZ\u0001", "AZ \uFFFD", "AZ \uD83D\uDE00")) {
            assertMessage("Das Aktenzeichen enthält ein Zeichen, das XJustiz nicht zulässt.", withFileNumber(fileNumber));
        }

        AppException exception = assertThrows(AppException.class,
                () -> editor.writeAnswer(message, withFileNumber("AZ 1 \u2013 2")));

        assertEquals(
                List.of(new ErrorDetail("Zeichen", "„\u2013“ (U+2013)"), new ErrorDetail("Stelle", "6")),
                exception.details());
        assertOnlyTheMessageExists();
    }

    @Test
    void rejectsSenderAndContactTextThatXJustizDoesNotAllow() throws Exception {
        Path contacts = home.applicationDirectory().resolve("caseworkers.xml");
        String original = Files.readString(contacts);

        Files.writeString(contacts, original.replace(">7b<", ">7\u20139<"));
        AppException exception = assertThrows(AppException.class, () -> editor.writeAnswer(message, withFileNumber("1")));

        assertEquals("Die Kontaktdaten enthalten ein Zeichen, das XJustiz nicht zulässt.", exception.getMessage());
        assertEquals(List.of(
                new ErrorDetail("Datei", contacts.toString()),
                new ErrorDetail("Kontakt", "Bürgermeister"),
                new ErrorDetail("Feld", "Hausnummer"),
                new ErrorDetail("Zeichen", "„\u2013“ (U+2013)"),
                new ErrorDetail("Stelle", "2")), exception.details());

        // Fehler in einem anderen Kontakt halten die Antwort nicht auf.
        Files.writeString(contacts, original.replace(">Antonia<", ">Antonia 2<"));
        editor.writeAnswer(message, withFileNumber("1"));
        Files.delete(answerFile());
        Files.writeString(contacts, original);

        Path sender = home.applicationDirectory().resolve("sender-config.xml");
        Files.writeString(sender, "<sender><name>Stadt Probe \u2013 Bauamt</name></sender>");
        assertMessage("Der Name der Behörde in \"sender-config.xml\" enthält ein Zeichen, das XJustiz nicht zulässt.",
                withFileNumber("1"));
        assertOnlyTheMessageExists();
    }

    @Test
    void composesDecomposedUmlautsOfSenderAndContact() throws Exception {
        Path contacts = home.applicationDirectory().resolve("caseworkers.xml");
        Files.writeString(contacts, Files.readString(contacts).replace(">Haltenau<", ">Mu\u0308nster<"));
        Files.writeString(home.applicationDirectory().resolve("sender-config.xml"),
                "<sender><name>\n  Stadt\n  Mu\u0308nster </name></sender>");

        Document saved = new XmlLoader().load(editor.writeAnswer(message, withFileNumber("1")).xmlPath().toFile());

        assertEquals(List.of("Stadt M\u00FCnster"), texts(saved, "//tns:absender//tns:sonstige"));
        assertEquals(List.of("M\u00FCnster"), texts(saved, "//tns:beteiligung[last()]//tns:ort"));
    }

    private Path answerFile() throws Exception {
        try (var files = Files.list(work)) {
            return files.filter(file -> !file.equals(message.path())).findFirst().orElseThrow();
        }
    }

    @Test
    void composesDecomposedUmlautsInTheFileNumber() throws Exception {
        SavedAnswer answer = editor.writeAnswer(message, withFileNumber("Bu\u0308ro 7"));

        assertEquals(List.of("B\u00FCro 7"), texts(
                new XmlLoader().load(answer.xmlPath().toFile()), "//tns:absender/tns:aktenzeichen"));
    }

    @Test
    void deliveredSenderPlaceholderNeverReachesAnAnswer() throws Exception {
        Files.copy(TestHome.REPOSITORY.resolve("sender-config.xml"),
                home.applicationDirectory().resolve("sender-config.xml"), StandardCopyOption.REPLACE_EXISTING);

        AppException exception = assertThrows(AppException.class,
                () -> editor.writeAnswer(message, request(new DecisionChoice("011", "019"))));

        assertTrue(exception.getMessage().contains("sender-config.xml"), exception.getMessage());
        assertOnlyTheMessageExists();
    }

    private OpenedMessage changed(String pattern, String replacement) throws Exception {
        String xml = Files.readString(message.path());
        String changed = xml.replaceFirst(pattern, replacement);

        assertNotEquals(xml, changed);

        return editor.open(Files.writeString(Files.createTempFile(work, "geaendert", ".xml"), changed));
    }

    // Der Absender verweist auf eine Rolle, die es genau einmal gibt und die die Sachbearbeitung (212) ist.
    private void assertCaseworkerIsSender(OpenedMessage changed, String expectedNumber) throws Exception {
        SavedAnswer answer = editor.writeAnswer(changed, request(new DecisionChoice("011", "019")));
        Document saved = new XmlLoader().load(answer.xmlPath().toFile());

        List<String> references = texts(saved, "//tns:absender//tns:ref.rollennummer[not(*)]");
        assertEquals(1, references.size());

        if (expectedNumber != null) {
            assertEquals(expectedNumber, references.getFirst());
        }

        assertEquals(List.of("212"), texts(saved, "//tns:beteiligung/tns:rolle[normalize-space(tns:rollennummer) = "
                + "normalize-space(//tns:absender//tns:ref.rollennummer[not(*)])]/tns:rollenbezeichnung/code"));

        String schema = System.getenv("XJUSTIZ_SCHEMA");

        if (schema != null) {
            SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                    .newSchema(Path.of(schema).toFile())
                    .newValidator()
                    .validate(new StreamSource(answer.xmlPath().toFile()));
        }
    }

    private AnswerRequest withFileNumber(String fileNumber) {
        return new AnswerRequest(fileNumber, "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"), List.of(new DecisionChoice("011", "019")));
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
