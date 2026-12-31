package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.core.EditorHome;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.TestHome;
import de.muenchen.enovaeditor.core.ValidationFinding;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Node;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnovaCliTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String ANSWER_BASE =
            "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach-Output-" + TestHome.TIMESTAMP;
    private static final String MIXED = "xjustiz_nachricht-Test2.xml";
    private static final String SPLIT_BASE = "xjustiz_nachricht-Test2-Split-" + TestHome.TIMESTAMP;

    @TempDir
    Path tempDir;

    private EditorHome home;
    private Path work;
    private EditorFactory factory;
    private String out;
    private String err;

    @BeforeEach
    void setUp() {
        home = TestHome.create(tempDir);
        work = tempDir.resolve("work");
        factory = () -> EnovaEditor.load(home, TestHome.CLOCK);
    }

    @Test
    void helpListsTheCommands() {
        assertEquals(ExitCodes.OK, run("--help"));

        assertTrue(out.contains("check"), out);
        assertTrue(out.contains("answer"), out);
        assertTrue(out.contains("split"), out);
        assertEquals("", err);
    }

    @Test
    void versionComesFromTheManufacturerInformation() {
        assertEquals(ExitCodes.OK, run("--version"));

        assertTrue(out.startsWith("LHM-eNoVA-Generator "), out);
    }

    @Test
    void callWithoutCommandIsAUsageError() {
        assertEquals(ExitCodes.USAGE, run());

        assertTrue(err.contains("Es wurde kein Befehl angegeben."), err);
    }

    @Test
    void unknownOptionIsAUsageError() {
        assertEquals(ExitCodes.USAGE, run("check", "--gibt-es-nicht", "datei.xml"));
    }

    @Test
    void checkShowsRequestsAndWritesNothing() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("check", input.toString()));

        assertTrue(out.contains("Datei: " + input), out);
        assertTrue(out.contains("Aufteilbar: "), out);
        assertTrue(out.contains("  1. 011  "), out);
        assertTrue(out.contains("Zulässige Entscheidungen: 019, 020, 031, 032, 033"), out);
        assertTrue(out.contains("Prüfung der Nachricht: nicht durchgeführt"), out);
        assertEquals("", err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void checkWithPreviewWritesTheHtmlFile() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);
        Path preview = work.resolve("xjustiz_nachricht-Test2-" + TestHome.TIMESTAMP + ".htm");

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--preview"));

        assertTrue(out.contains("Aufteilbar: ja, in 4 Einzeldateien"), out);
        assertTrue(out.contains("HTML-Vorschau: " + preview), out);
        assertTrue(Files.exists(preview));
    }

    @Test
    void checkReportsFindingsOfAValidatorWithoutFailing() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        factory = () -> EnovaEditor.load(home, TestHome.CLOCK).withValidators(List.of(
                (document, kind) -> List.of(new ValidationFinding("Element fehlt", 12, 4))));

        assertEquals(ExitCodes.OK, run("check", input.toString()));

        assertTrue(out.contains("Prüfung der Nachricht: 1 Befund(e)"), out);
        assertTrue(out.contains("  Zeile 12, Spalte 4: Element fehlt"), out);
    }

    @Test
    void strictAnswerWithSchemaFindingsSavesNothing() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Path schema = Files.writeString(tempDir.resolve("schema.xsd"), """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="http://www.xjustiz.de"
                           elementFormDefault="qualified">
                  <xs:element name="nachricht.enova.entscheidung.2900003">
                    <xs:complexType>
                      <xs:sequence><xs:element name="gibtEsNicht" type="xs:string"/></xs:sequence>
                      <xs:anyAttribute processContents="skip"/>
                    </xs:complexType>
                  </xs:element>
                </xs:schema>
                """);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--json", "--strict",
                "--schema", schema.toString(), "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertSingleJsonObject();
        assertTrue(out.contains("\"status\":\"failed\""), out);
        assertTrue(out.contains("Die Antwort hat die Pr\\u00fcfung nicht bestanden"), out);
        assertTrue(out.contains("\"validation\":{\"status\":\"INVALID\""), out);
        assertEquals(List.of(input), filesInWork());

        // Ohne --strict bleibt es beim Hinweis.
        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--no-html",
                "--schema", schema.toString(), "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));
        assertTrue(out.contains("Prüfung der Antwort: 1 Befund(e)"), out);
    }

    @Test
    void strictAnswerWithoutSchemaSavesNothing() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--strict",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertTrue(err.contains("--strict verlangt --schema."), err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void checkWithProfileReportsDuplicateRoleNumbers() throws Exception {
        Path demo = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("demo"));
        Files.createDirectories(work);
        Path input = Files.writeString(work.resolve("ersuchen.xml"), Files.readString(demo)
                .replace("<tns:rollennummer>4</tns:rollennummer>", "<tns:rollennummer>3</tns:rollennummer>"));

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--profile"));
        assertTrue(out.contains("Prüfung der Nachricht: 1 Befund(e)"), out);
        assertTrue(out.contains("[ROLE_NUMBER_DUPLICATE]"), out);

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--profile", "--json"));
        assertTrue(out.contains("\"code\":\"ROLE_NUMBER_DUPLICATE\""), out);
    }

    @Test
    void checkReportsUnknownCodesWithCodelists() throws Exception {
        Path demo = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("demo"));
        Path input = Files.writeString(Files.createDirectories(work).resolve("ersuchen.xml"),
                Files.readString(demo).replaceFirst("<code>208</code>", "<code>999</code>"));

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--codelists"));
        assertTrue(out.contains("Prüfung der Nachricht: 1 Befund(e)"), out);
        assertTrue(out.contains("[CODELIST_CODE_UNKNOWN]"), out);
    }

    @Test
    void checkFailsForAFileThatIsNotARequest() throws Exception {
        Path input = Files.writeString(Files.createDirectories(work).resolve("anderes.xml"), "<brief/>");

        assertEquals(ExitCodes.FAILED, run("check", input.toString()));

        assertTrue(err.startsWith("Fehler: "), err);
        assertEquals("", out);
    }

    @Test
    void brokenConfigurationIsReportedLikeAnyOtherError() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Files.delete(home.applicationDirectory().resolve("sender-config.xml"));

        assertEquals(ExitCodes.FAILED, run("check", input.toString()));

        assertTrue(err.contains("Fehler: Die Datei \"sender-config.xml\" wurde nicht gefunden."), err);
        assertTrue(err.contains("  Datei: " + home.applicationDirectory().resolve("sender-config.xml")), err);
        assertFalse(err.contains("\tat "), err);
    }

    @Test
    void requestThatIsNotConfiguredCanBeOmitted() throws Exception {
        Path input = messageWithRequests("011", "999");

        assertEquals(ExitCodes.OK, run("check", input.toString()));
        assertTrue(out.contains("Mit --omit 999 weglassen."), out);

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--json"));
        assertTrue(out.contains("\"code\":\"999\",\"label\":\"Unbekanntes Ersuchen\",\"answerable\":false"), out);

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--file-number", "AZ-81",
                "--caseworker", "Bürgermeister", "--decision", "011=019", "--omit", "999"));
    }

    @Test
    void stacktraceIsOnlyPrintedOnRequest() throws Exception {
        assertEquals(ExitCodes.FAILED, run("check", work.resolve("fehlt.xml").toString(), "--stacktrace"));

        assertTrue(err.contains("\tat "), err);
    }

    @Test
    void answerWritesXmlAndHtmlInTheGivenOrder() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("answer", input.toString(),
                "--file-number", "AZ-81",
                "--caseworker", "Antonia",
                "--decision", "013=023",
                "--decision", "011=019",
                "--omit", "012"));

        Path xml = work.resolve(ANSWER_BASE + ".xml");
        Path html = work.resolve(ANSWER_BASE + ".htm");

        assertTrue(out.contains("Antwort: " + xml), out);
        assertTrue(out.contains("HTML-Ansicht: " + html), out);
        assertEquals("", err);
        assertTrue(Files.exists(html));
        assertEquals(List.of("023", "019"), new XPathReader().findNodes(
                        new XmlLoader().load(xml.toFile()),
                        "/tns:nachricht.enova.entscheidung.2900003/tns:fachdaten"
                                + "/tns:auswahl_GegenstandDerNachricht/tns:sachentscheidung"
                                + "/tns:sachentscheidung/code")
                .stream().map(Node::getTextContent).toList());
    }

    @Test
    void answerWithoutHtml() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia", "--no-html",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertTrue(Files.exists(work.resolve(ANSWER_BASE + ".xml")));
        assertFalse(Files.exists(work.resolve(ANSWER_BASE + ".htm")));
        assertFalse(out.contains("HTML-Ansicht"), out);
    }

    @Test
    void answerNeedsADecisionForEveryRequestOfTheMessage() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "013=023"));

        assertTrue(err.contains("Für ein Ersuchen der Nachricht ist keine Entscheidung angegeben."), err);
        assertTrue(err.contains("  Request-Code: 012"), err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerNeedsADecisionForEveryOccurrenceOfARepeatedRequest() throws Exception {
        Path input = messageWithRequests("011", "012", "011");

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021"));
        assertTrue(err.contains("Die Nachricht enthält das Ersuchen mehrfach."), err);
        assertTrue(err.contains("  Vorkommen in der Nachricht: 2"), err);
        assertEquals(List.of(input), filesInWork());

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "011=020"));
        assertEquals(List.of("019", "021", "020"), decisionCodes(work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml")));
    }

    @Test
    void answerWithPositionsAnswersARepeatedRequestTwice() throws Exception {
        Path input = messageWithRequests("018", "018", "011");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--json", "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "2:018=003", "--decision", "1:018=001", "--omit", "3:011"));

        assertTrue(out.contains("\"status\":\"ok\""), out);
        assertEquals(List.of("001", "003"), decisionCodes(work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml")));
    }

    @Test
    void answerWithPositionsReportsAMissingRequestWithCodeAndPosition() throws Exception {
        Path input = messageWithRequests("018", "018");

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--json",
                "--file-number", "AZ-81", "--caseworker", "Antonia", "--decision", "1:018=001"));

        assertSingleJsonObject();
        assertTrue(out.contains("\"code\":\"ANSWER_MISSING\",\"requestIndex\":2"), out);
        assertEquals(List.of(input), filesInWork());

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "1:018=001", "--decision", "2:011=019"));

        assertTrue(err.contains("Fehlercode: ANSWER_MISMATCH"), err);
        assertEquals(List.of(input), filesInWork());

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "1:018=001", "--decision", "018=003"));

        assertTrue(err.contains("braucht jedes Ersuchen der Nachricht eine Position"), err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void partialDecisionsCombineWithPositions() throws Exception {
        Path input = messageWithRequests("018", "018");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--no-html", "--decision", "1:018=001@1", "--decision", "1:018=003@2", "--decision", "2:018=001"), err);

        Path answer = work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml");
        assertEquals(List.of("001", "003", "001"), decisionCodes(answer));

        List<String> hints = new XPathReader().findNodes(new XmlLoader().load(answer.toFile()),
                        "//tns:auswahl_GegenstandDerNachricht/tns:sachentscheidung/tns:hinweise_sonstige")
                .stream().map(Node::getTextContent).toList();
        assertTrue(hints.get(0).contains(", Ersuchen 1"), hints.get(0));
        assertTrue(hints.get(0).endsWith("; gilt für Grundstück 1: Aberlestraße 34, 81379 München; "
                + "Gemarkung 8694, Flurstück 306/46"), hints.get(0));
        assertTrue(hints.get(1).contains("; gilt für Grundstück 2: Huberstraße 18"), hints.get(1));
        assertFalse(hints.get(2).contains("gilt für"), hints.get(2));
    }

    @Test
    void rejectedPartialDecisionsCarryAFixedCode() throws Exception {
        Path input = messageWithRequests("018", "018");
        String[] base = {"answer", input.toString(), "--json", "--file-number", "AZ-81", "--caseworker", "Antonia"};

        assertEquals(ExitCodes.FAILED, run(concat(base,
                new String[]{"--decision", "1:018=001@1", "--decision", "2:018=001"})));
        assertTrue(out.contains("\"code\":\"PARCEL_MISSING\",\"requestIndex\":1"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base,
                new String[]{"--decision", "1:018=001@1,3", "--decision", "2:018=001"})));
        assertTrue(out.contains("\"code\":\"PARCEL_UNKNOWN\",\"requestIndex\":1"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base,
                new String[]{"--decision", "2:018=001@1,2", "--decision", "2:018=003@2", "--decision", "1:018=001"})));
        assertTrue(out.contains("\"code\":\"PARCEL_DUPLICATE\",\"requestIndex\":2"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base,
                new String[]{"--decision", "018=001@1", "--decision", "018=003@2", "--decision", "018=001"})));
        assertTrue(out.contains("\"code\":\"PARCEL_REQUEST_AMBIGUOUS\",\"requestIndex\":null"), out);

        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerWithPositionsReportsWrongPositionsPrecisely() throws Exception {
        Path input = messageWithRequests("018", "018");
        String[] base = {"answer", input.toString(), "--json", "--file-number", "AZ-81", "--caseworker", "Antonia"};

        assertEquals(ExitCodes.FAILED, run(concat(base, new String[]{"--decision", "1:018=001", "--decision", "3:018=003"})));
        assertTrue(out.contains("\"code\":\"REQUEST_INDEX_UNKNOWN\",\"requestIndex\":3"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base, new String[]{"--decision", "1:018=001", "--decision", "2:011=019"})));
        assertTrue(out.contains("\"code\":\"ANSWER_MISMATCH\",\"requestIndex\":2"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base, new String[]{"--decision", "1:018=001", "--decision", "1:018=003"})));
        assertTrue(out.contains("\"code\":\"ANSWER_DUPLICATE\",\"requestIndex\":1"), out);

        assertEquals(ExitCodes.FAILED, run(concat(base,
                new String[]{"--decision", "99999999999999999999:018=001", "--decision", "2:018=003"})));
        assertTrue(out.contains("\"code\":\"REQUEST_INDEX_UNKNOWN\""), out);

        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void omitWithPositionWorksWithoutPositionedDecisions() throws Exception {
        Path input = messageWithRequests("011", "012");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "018=001", "--omit", "1:011", "--omit", "2:012"));
        assertEquals(List.of("001"), decisionCodes(work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml")));

        Files.delete(work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml"));

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--json",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "2:012=021", "--omit", "1:012"));
        assertTrue(out.contains("\"code\":\"ANSWER_MISMATCH\",\"requestIndex\":1"), out);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void addedQuestionWithPositionsComesAfterTheRequestsOfTheMessage() throws Exception {
        Path input = messageWithRequests("018", "018");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "2:018=003", "--decision", "1:018=001"));
        assertEquals(List.of("001", "003", "019"),
                decisionCodes(work.resolve("ersuchen-Output-" + TestHome.TIMESTAMP + ".xml")));
    }

    @Test
    void answerChecksOmittedRequestsAgainstTheMessage() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023", "--omit", "018"));

        assertTrue(err.contains("Das mit --omit angegebene Ersuchen ist in der Nachricht nicht enthalten."), err);
        assertTrue(err.contains("  Request-Code: 018"), err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerAddsADecisionForARequestTheMessageDoesNotContain() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023", "--decision", "018=001"));

        assertEquals(List.of("019", "021", "023", "001"), decisionCodes(work.resolve(ANSWER_BASE + ".xml")));

        Path second = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("second"));

        assertEquals(ExitCodes.FAILED, run("answer", second.toString(), "--no-html",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023",
                "--decision", "018=001", "--decision", "018=003"));
        assertTrue(err.contains("Ein Ersuchen, das die Nachricht nicht enthält, ist mehrfach beantwortet."), err);

        try (var files = Files.list(second.getParent())) {
            assertEquals(List.of(second), files.toList());
        }
    }

    @Test
    void answerRejectsMalformedAndContradictoryDecisions() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia", "--decision", "011"));
        assertTrue(err.contains("hat nicht die Form ERSUCHEN=ENTSCHEIDUNG"), err);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--omit", "011"));
        assertTrue(err.contains("zugleich mit --decision beantwortet und mit --omit weggelassen"), err);

        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void checkListsThePropertiesForPartialDecisions() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("check", input.toString()));

        assertTrue(out.contains("  1  Aberlestraße 34, 81379 München; Gemarkung 8694, Flurstück 306/46"), out);
        assertTrue(out.contains("  2  Huberstraße 18, 81377 München; Gemarkung 8685, Flurstück 306/46; "
                + "Gemarkung 8685, Flurstück 307"), out);
    }

    @Test
    void checkAsJsonListsTheProperties() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--json"));

        assertSingleJsonObject();
        assertTrue(out.contains("\"parcels\":[{\"number\":1,\"description\":\"Aberlestra\\u00dfe 34, "), out);
        assertTrue(out.contains("{\"number\":2,\"description\":\"Huberstra\\u00dfe 18, "), out);
    }

    @Test
    void answerWritesPartialDecisionsPerProperty() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.OK, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia", "--no-html",
                "--decision", "011=019",
                "--decision", "012=021@1",
                "--decision", "012=022@2",
                "--decision", "013=023@2,1"), err);

        assertEquals(List.of("019", "021", "022", "023"), decisionCodes(work.resolve(ANSWER_BASE + ".xml")));
    }

    @Test
    void answerRejectsMalformedAndIncompletePropertyScopes() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        for (String malformed : List.of("012=021@", "012=021@0", "012=021@1,,2", "012=021@a")) {
            assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                    "--file-number", "AZ-81", "--caseworker", "Antonia",
                    "--decision", "011=019", "--decision", malformed, "--decision", "013=023"));
            assertTrue(err.contains("nicht als Nummern ab 1 angegeben"), malformed + ": " + err);
        }

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021@1", "--decision", "013=023"));
        assertTrue(err.contains("decken nicht alle Grundstücke ab"), err);
        assertTrue(err.contains("  Grundstücke ohne Entscheidung: 2"), err);

        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerWithoutFileNumberIsAUsageError() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.USAGE, run("answer", input.toString(), "--decision", "011=019"));
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerNeedsTheCaseworkerWhenSeveralAreConfigured() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        String[] decisions = {"--decision", "011=019", "--decision", "012=021", "--decision", "013=023"};

        assertEquals(ExitCodes.FAILED, run(concat(
                new String[]{"answer", input.toString(), "--file-number", "AZ-81"}, decisions)));
        assertTrue(err.contains("Die Sachbearbeitung ist nicht angegeben."), err);
        assertTrue(err.contains("  Vorhandene Einträge: Bürgermeister, Antonia, Chef"), err);

        assertEquals(ExitCodes.FAILED, run(concat(
                new String[]{"answer", input.toString(), "--file-number", "AZ-81", "--caseworker", "Niemand"},
                decisions)));
        assertTrue(err.contains("Die Sachbearbeitung wurde in den Kontaktdaten nicht gefunden."), err);

        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerUsesThePersonalContactWithoutAskingForAName() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Path installationFile = home.applicationDirectory().resolve("caseworkers.xml");
        Path userFile = home.userDirectory().resolve("caseworkers.xml");

        // Die persönliche Datei besteht aus genau einem der ausgelieferten Einträge.
        String delivered = Files.readString(installationFile);
        int start = delivered.indexOf("<entry name=\"Antonia\">");
        int end = delivered.indexOf("</entry>", start) + "</entry>".length();
        Files.writeString(userFile, "<caseworkers xmlns:tns=\"http://www.xjustiz.de\">"
                + delivered.substring(start, end) + "</caseworkers>");
        Files.delete(installationFile);

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--file-number", "AZ-81", "--no-html",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"), () -> err);

        // Ein unbrauchbarer persönlicher Eintrag wird gemeldet, die Datei bleibt unangetastet.
        Files.writeString(userFile, "kein XML");

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--file-number", "AZ-82", "--no-html",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));
        assertTrue(err.contains("Die persönlichen Kontaktdaten konnten nicht geladen werden."), err);
        assertEquals("kein XML", Files.readString(userFile));
    }

    @Test
    void answerWithFailedHtmlViewIsAPartialSuccess() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Files.delete(home.applicationDirectory().resolve("Output.htm"));

        assertEquals(ExitCodes.PARTIAL, run("answer", input.toString(),
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertTrue(out.contains("Antwort: " + work.resolve(ANSWER_BASE + ".xml")), out);
        assertTrue(err.contains("Die Antwort-XML wurde erfolgreich gespeichert."), err);
        assertTrue(err.contains("Fehler: Die Datei \"Output.htm\" wurde nicht gefunden."), err);
        assertTrue(Files.exists(work.resolve(ANSWER_BASE + ".xml")));
    }

    @Test
    void splitWritesTheNumberedFiles() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);

        assertEquals(ExitCodes.OK, run("split", input.toString()));

        assertTrue(out.contains("Die XML-Datei enthält 3 Flurstücke."), out);

        for (int i = 1; i <= 4; i++) {
            Path file = work.resolve(SPLIT_BASE + "-0" + i + ".xml");

            assertTrue(out.contains("Gespeichert: " + file), out);
            assertTrue(Files.exists(file));
        }
    }

    @Test
    void splitDryRunWritesNothing() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);

        assertEquals(ExitCodes.OK, run("split", input.toString(), "--dry-run"));

        assertTrue(out.contains("Es würden 4 Einzeldateien erstellt."), out);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void splitOfAMessageWithOneFlurstueckFails() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);
        assertEquals(ExitCodes.OK, run("split", input.toString()));
        Path part = work.resolve(SPLIT_BASE + "-01.xml");

        assertEquals(ExitCodes.OK, run("check", part.toString()));
        assertTrue(out.contains("Aufteilbar: nein"), out);

        assertEquals(ExitCodes.FAILED, run("split", part.toString()));
        assertTrue(err.contains("Fehler: Die XML-Datei enthält nicht mehrere Flurstücke."), err);
    }

    @Test
    void splitThatStopsHalfwayIsAPartialSuccess() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);
        Files.writeString(work.resolve(SPLIT_BASE + "-02.xml"), "belegt");

        assertEquals(ExitCodes.PARTIAL, run("split", input.toString()));

        assertTrue(err.contains("Fehler: Die Aufteilung wurde nur teilweise gespeichert."), err);
        assertTrue(err.contains("  Bereits gespeicherte Datei: " + work.resolve(SPLIT_BASE + "-01.xml")), err);
        assertTrue(err.contains("weil die Zieldatei bereits existiert"), err);
    }

    @Test
    void checkAsJsonListsRequestsAndTheirAllowedDecisions() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);
        Path preview = work.resolve("xjustiz_nachricht-Test2-" + TestHome.TIMESTAMP + ".htm");

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--preview", "--json"));

        assertSingleJsonObject();
        assertTrue(out.startsWith("{\"command\":\"check\",\"status\":\"ok\",\"file\":" + json(input)), out);
        assertTrue(out.contains("\"flurstueckCount\":3,\"splittable\":true,"
                + "\"split\":{\"fileCount\":4,\"weitereRechteCount\":5}"), out);
        assertTrue(out.contains("\"preview\":" + json(preview)), out);
        assertTrue(out.contains("\"requests\":[{\"index\":1,\"code\":\""), out);
        assertTrue(out.contains("\"allowedDecisions\":[{\"code\":\""), out);
        assertTrue(out.contains("\"validation\":{\"status\":\"NOT_CHECKED\",\"findings\":[],\"problem\":null,\"checks\":[]}"), out);
        assertEquals("", err);
        assertTrue(Files.exists(preview));
    }

    @Test
    void checkAsJsonCarriesTheFindingsOfAValidator() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        factory = () -> EnovaEditor.load(home, TestHome.CLOCK).withValidators(List.of(
                (document, kind) -> List.of(new ValidationFinding("Element \"x\" fehlt", 12, 4))));

        assertEquals(ExitCodes.OK, run("--json", "check", input.toString()));

        assertSingleJsonObject();
        assertTrue(out.contains("\"preview\":null"), out);
        assertTrue(out.contains("\"validation\":{\"status\":\"INVALID\",\"findings\":"
                + "[{\"message\":\"Element \\\"x\\\" fehlt\",\"line\":12,\"column\":4,\"code\":null}]"), out);
    }

    @Test
    void errorsAsJsonGoToStandardOutputWithTheSameExitCode() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Path missing = home.applicationDirectory().resolve("sender-config.xml");
        Files.delete(missing);

        assertEquals(ExitCodes.FAILED, run("check", input.toString(), "--json"));

        assertSingleJsonObject();
        assertTrue(out.startsWith("{\"command\":\"check\",\"status\":\"failed\",\"error\":{\"message\":"
                + "\"Die Datei \\\"sender-config.xml\\\" wurde nicht gefunden.\""), out);
        assertTrue(out.contains("{\"label\":\"Datei\",\"value\":" + json(missing) + "}"), out);
        assertEquals("", err);
    }

    @Test
    void usageErrorsAreJsonToo() {
        assertEquals(ExitCodes.USAGE, run("check", "--json", "--gibt-es-nicht", "datei.xml"));

        assertSingleJsonObject();
        assertTrue(out.startsWith("{\"command\":\"check\",\"status\":\"usage\",\"error\":{\"message\":"), out);
        assertEquals("", err);

        assertEquals(ExitCodes.USAGE, run("answer", "datei.xml", "--json"));
        assertTrue(out.startsWith("{\"command\":\"answer\",\"status\":\"usage\""), out);

        assertEquals(ExitCodes.USAGE, run("--json"));
        assertTrue(out.startsWith("{\"command\":null,\"status\":\"usage\""), out);
    }

    @Test
    void answerAsJsonNamesTheWrittenFiles() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Path xml = work.resolve(ANSWER_BASE + ".xml");
        Path html = work.resolve(ANSWER_BASE + ".htm");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--json",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertSingleJsonObject();
        assertTrue(out.startsWith("{\"command\":\"answer\",\"status\":\"ok\",\"file\":" + json(input)
                + ",\"answer\":" + json(xml) + ",\"html\":" + json(html) + ",\"validation\":{"), out);
        assertEquals("", err);
        assertTrue(Files.exists(xml));
        assertTrue(Files.exists(html));
    }

    @Test
    void answerWithMessageIdAndTimeIsReproducible() throws Exception {
        String[] args = {"--json", "--file-number", "AZ-81", "--caseworker", "Antonia", "--no-html",
                "--message-id", "00000000-0000-4000-8000-000000000001", "--created-at", "2026-12-06T12:00:00+01:00",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"};

        Path first = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work.resolve("a"));
        assertEquals(ExitCodes.OK, run(concat(new String[]{"answer", first.toString()}, args)));
        String firstOut = out;

        Path second = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work.resolve("b"));
        assertEquals(ExitCodes.OK, run(concat(new String[]{"answer", second.toString()}, args)));

        assertTrue(out.contains(",\"messageId\":\"00000000-0000-4000-8000-000000000001\""
                + ",\"createdAt\":\"2026-12-06T12:00:00+01:00\",\"sha256\":\""), out);
        String hash = out.substring(out.indexOf("\"sha256\":"));
        assertTrue(firstOut.contains(hash), firstOut);
        assertEquals(
                Files.mismatch(work.resolve("a").resolve(ANSWER_BASE + ".xml"), work.resolve("b").resolve(ANSWER_BASE + ".xml")),
                -1L
        );
    }

    @Test
    void answerRejectsACreationTimeWithoutZone() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);

        assertEquals(ExitCodes.FAILED, run("answer", input.toString(), "--file-number", "AZ-81",
                "--caseworker", "Antonia", "--created-at", "2026-12-06T12:00:00",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertTrue(err.contains("--created-at"), err);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void answerTakesAttachmentsAndChecksTheirHash() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Path letter = Files.writeString(Files.createDirectories(tempDir.resolve("anlagen")).resolve("bescheid.pdf"),
                "%PDF-1.7 synthetisch");
        String sha256 = java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(letter)));
        String[] decisionsArgs = {"--file-number", "AZ-81", "--caseworker", "Antonia", "--no-html",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"};

        assertEquals(ExitCodes.FAILED, run(concat(new String[]{"answer", input.toString(), "--json",
                "--attachment", letter.toString(), "--attachment-sha256", "00".repeat(32)}, decisionsArgs)));
        assertTrue(out.contains("\"code\":\"ATTACHMENT_HASH\""), out);
        assertEquals(List.of(input), filesInWork());

        assertEquals(ExitCodes.OK, run(concat(new String[]{"answer", input.toString(), "--json",
                "--attachment", letter.toString(), "--attachment-sha256", sha256}, decisionsArgs)));
        assertTrue(out.contains("\"attachments\":[{\"file\":" + json(letter)
                + ",\"fileName\":\"bescheid.pdf\",\"documentId\":\""), out);
        assertTrue(out.contains("\"sha256\":\"" + sha256 + "\"}]"), out);
    }

    @Test
    void answerAsJsonWithFailedHtmlViewIsAPartialSuccess() throws Exception {
        Path input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
        Files.delete(home.applicationDirectory().resolve("Output.htm"));

        assertEquals(ExitCodes.PARTIAL, run("answer", input.toString(), "--json",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertSingleJsonObject();
        assertTrue(out.contains("\"status\":\"partial\""), out);
        assertTrue(out.contains("\"answer\":" + json(work.resolve(ANSWER_BASE + ".xml")) + ",\"html\":null"), out);
        assertTrue(out.contains("\"error\":{\"message\":\"Die Datei \\\"Output.htm\\\" wurde nicht gefunden.\""), out);
        assertEquals("", err);

        // Mit --stacktrace stehen die technischen Details auf der Fehlerausgabe, die Standardausgabe bleibt JSON.
        Path second = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("second"));

        assertEquals(ExitCodes.PARTIAL, run("answer", second.toString(), "--json", "--stacktrace",
                "--file-number", "AZ-81", "--caseworker", "Antonia",
                "--decision", "011=019", "--decision", "012=021", "--decision", "013=023"));

        assertSingleJsonObject();
        assertTrue(err.contains("AppException"), err);
    }

    @Test
    void splitAsJsonListsTheNumberedFiles() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);

        assertEquals(ExitCodes.OK, run("split", input.toString(), "--json"));

        assertSingleJsonObject();
        assertTrue(out.contains("\"dryRun\":false,\"flurstueckCount\":3,\"weitereRechteCount\":5,\"fileCount\":4,"
                + "\"files\":[" + json(work.resolve(SPLIT_BASE + "-01.xml")) + ","), out);
        assertTrue(Files.exists(work.resolve(SPLIT_BASE + "-04.xml")));
    }

    @Test
    void splitDryRunAsJsonWritesNothing() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);

        assertEquals(ExitCodes.OK, run("split", input.toString(), "--dry-run", "--json"));

        assertTrue(out.contains("\"dryRun\":true,"), out);
        assertTrue(out.contains("\"fileCount\":4,\"files\":[]}"), out);
        assertEquals(List.of(input), filesInWork());
    }

    @Test
    void splitAsJsonThatStopsHalfwayNamesTheSavedFiles() throws Exception {
        Path input = TestHome.copyDemoMessage(MIXED, work);
        Files.writeString(work.resolve(SPLIT_BASE + "-02.xml"), "belegt");

        assertEquals(ExitCodes.PARTIAL, run("split", input.toString(), "--json"));

        assertSingleJsonObject();
        assertTrue(out.startsWith("{\"command\":\"split\",\"status\":\"partial\",\"files\":["
                + json(work.resolve(SPLIT_BASE + "-01.xml")) + "],\"error\":{\"message\":"), out);
        assertTrue(out.contains("weil die Zieldatei bereits existiert"), out);
        assertEquals("", err);
    }

    @Test
    void relativePathsAreResolvedAgainstTheWorkingDirectory() {
        assertEquals(ExitCodes.FAILED, run("check", "gibt-es-nicht.xml"));

        assertTrue(err.contains("  Datei: " + Path.of("gibt-es-nicht.xml").toAbsolutePath()), err);
    }

    @Test
    void aValueStartingWithAnAtSignIsNeverReadAsAFile() throws Exception {
        Path input = messageWithRequests("011");
        Path arguments = Files.writeString(work.resolve("7"), "--no-html");

        assertEquals(ExitCodes.OK, run("answer", input.toString(), "--file-number", "@" + arguments,
                "--caseworker", "Antonia", "--decision", "011=019", "--no-html"), err);

        assertEquals(List.of("@" + arguments), new XPathReader().findNodes(
                        new XmlLoader().load(answerFile().toFile()), "//tns:absender/tns:aktenzeichen")
                .stream().map(Node::getTextContent).toList());
    }

    @Test
    void unusableSchemaIsAUsageError() throws Exception {
        Path input = messageWithRequests("011");
        Path missing = work.resolve("fehlt.xsd");
        Path broken = Files.writeString(work.resolve("kaputt.xsd"), "<xs:schema");

        for (Path schema : List.of(missing, broken)) {
            assertEquals(ExitCodes.USAGE, run("check", input.toString(), "--schema", schema.toString(), "--json"));

            assertSingleJsonObject();
            assertTrue(out.startsWith("{\"command\":\"check\",\"status\":\"usage\""), out);
            assertTrue(out.contains(schema.getFileName().toString()), out);
        }

        assertEquals(ExitCodes.USAGE, run("answer", input.toString(), "--schema", missing.toString(),
                "--file-number", "1", "--caseworker", "Antonia", "--decision", "011=019"));
        assertTrue(err.contains("Die Schemadatei wurde nicht gefunden."), err);
        assertEquals(List.of(input, broken), filesInWork());
    }

    @Test
    void savedAnswerIsReportedWhenThePreviewFailsUnexpectedly() throws Exception {
        Path input = messageWithRequests("011");
        // So tief geklammert läuft das Auswerten in einen Stapelüberlauf.
        Files.writeString(home.applicationDirectory().resolve("Output.htm"),
                "{{xpath:" + "(".repeat(200_000) + "1" + ")".repeat(200_000) + "}}");

        assertEquals(ExitCodes.PARTIAL, run("answer", input.toString(), "--file-number", "1",
                "--caseworker", "Antonia", "--decision", "011=019", "--json"), out + err);

        assertSingleJsonObject();
        assertTrue(out.contains("\"answer\":" + json(answerFile())), out);
        assertTrue(out.contains("StackOverflowError"), out);
    }

    @Test
    void longCodelistVersionDoesNotBreakThePreview() throws Exception {
        Path input = messageWithRequests("011");
        Files.writeString(input, Files.readString(input)
                .replaceFirst("(<tns:wirtschaftsart listVersionID=\")[^\"]*", "$1" + "1.".repeat(20_000) + "1"));

        assertEquals(ExitCodes.OK, run("check", input.toString(), "--preview"), err);
    }

    @Test
    void tooDeeplyNestedMessageIsRejected() throws Exception {
        Path input = messageWithRequests("011");
        Files.writeString(input, Files.readString(input).replace("</tns:fachdaten>",
                "<tns:x>".repeat(20_000) + "</tns:x>".repeat(20_000) + "</tns:fachdaten>"));

        assertEquals(ExitCodes.FAILED, run("split", input.toString(), "--json"));

        assertSingleJsonObject();
        assertTrue(out.contains("Die XML-Datei ist zu tief verschachtelt."), out);
    }

    @Test
    void anErrorOfTheRuntimeIsAnUnexpectedError() {
        factory = () -> {
            throw new StackOverflowError();
        };

        assertEquals(ExitCodes.UNEXPECTED, run("check", "egal.xml", "--json"));
        assertSingleJsonObject();
    }

    private Path answerFile() throws Exception {
        return filesInWork().stream().filter(file -> file.getFileName().toString().contains("Output"))
                .findFirst().orElseThrow();
    }

    /** Die Demo-Nachricht als {@code ersuchen.xml} mit den angegebenen Ersuchen. */
    private Path messageWithRequests(String... codes) throws Exception {
        Path demo = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("demo"));
        StringBuilder subject = new StringBuilder("<tns:auswahl_GegenstandDerNachricht>");

        for (String code : codes) {
            subject.append("<tns:ersuchenSachentscheidung><tns:ersuchenSachentscheidung listVersionID=\"1.1\"><code>")
                    .append(code)
                    .append("</code></tns:ersuchenSachentscheidung></tns:ersuchenSachentscheidung>");
        }

        String xml = Files.readString(demo).replaceFirst(
                "(?s)<tns:auswahl_GegenstandDerNachricht>.*?</tns:auswahl_GegenstandDerNachricht>",
                subject.append("</tns:auswahl_GegenstandDerNachricht>").toString());

        Files.createDirectories(work);
        return Files.writeString(work.resolve("ersuchen.xml"), xml);
    }

    private static List<String> decisionCodes(Path answer) throws Exception {
        return new XPathReader().findNodes(new XmlLoader().load(answer.toFile()),
                        "//tns:auswahl_GegenstandDerNachricht/tns:sachentscheidung/tns:sachentscheidung/code")
                .stream().map(Node::getTextContent).toList();
    }

    private int run(String... args) {
        StringWriter outWriter = new StringWriter();
        StringWriter errWriter = new StringWriter();

        int exitCode = EnovaCli.execute(factory, new PrintWriter(outWriter), new PrintWriter(errWriter), args);

        out = outWriter.toString();
        err = errWriter.toString();

        return exitCode;
    }

    /** Die JSON-Ausgabe ist genau eine Zeile mit einem Objekt, damit sie sich zeilenweise lesen lässt. */
    private void assertSingleJsonObject() {
        String line = out.strip();

        assertTrue(line.startsWith("{") && line.endsWith("}"), out);
        assertFalse(line.contains("\n"), out);
    }

    private static String json(Path path) {
        return Json.write(path.toString());
    }

    private List<Path> filesInWork() throws Exception {
        try (var files = Files.list(work)) {
            return files.sorted().toList();
        }
    }

    private static String[] concat(String[] first, String[] second) {
        String[] result = new String[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }
}
