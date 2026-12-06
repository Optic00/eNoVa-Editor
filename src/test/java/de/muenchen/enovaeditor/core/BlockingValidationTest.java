package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.core.ValidationReport.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockingValidationTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";
    private static final String ROOT = "nachricht.enova.entscheidung.2900003";

    /** Lässt jede Nachricht mit dem richtigen Wurzelelement zu. */
    private static final String LAX_SCHEMA = """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="http://www.xjustiz.de">
              <xs:element name="%s">
                <xs:complexType>
                  <xs:sequence><xs:any processContents="skip" minOccurs="0" maxOccurs="unbounded"/></xs:sequence>
                  <xs:anyAttribute processContents="skip"/>
                </xs:complexType>
              </xs:element>
            </xs:schema>
            """.formatted(ROOT);

    /** Verlangt ein Element, das keine Nachricht enthält. */
    private static final String STRICT_SCHEMA = """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="http://www.xjustiz.de"
                       elementFormDefault="qualified">
              <xs:element name="%s">
                <xs:complexType>
                  <xs:sequence><xs:element name="gibtEsNicht" type="xs:string"/></xs:sequence>
                  <xs:anyAttribute processContents="skip"/>
                </xs:complexType>
              </xs:element>
            </xs:schema>
            """.formatted(ROOT);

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
    void validAnswerIsSavedWhenBlocking() throws Exception {
        EnovaEditor blocking = validating(LAX_SCHEMA).withValidationPolicy(ValidationPolicy.BLOCKING);

        SavedAnswer answer = blocking.writeAnswer(blocking.open(input()), request());

        assertTrue(answer.validation().isValid());
        assertTrue(Files.exists(answer.xmlPath()));
    }

    @Test
    void everyCheckIsReportedOnItsOwn() throws Exception {
        de.muenchen.enovaeditor.error.AppException problem =
                new de.muenchen.enovaeditor.error.AppException("Codelisten fehlen.", List.of());
        EnovaEditor validating = editor.withValidators(List.of(
                new XsdMessageValidator(Files.writeString(tempDir.resolve("lax.xsd"), LAX_SCHEMA)),
                named("profile", (document, kind) -> List.of(new ValidationFinding("Rollennummer doppelt"))),
                named("codelists", (document, kind) -> {
                    throw problem;
                })
        ));

        ValidationReport report = validating.open(input()).validation();

        assertEquals(List.of("schema", "profile", "codelists"),
                report.checks().stream().map(ValidationReport.Check::name).toList());
        assertEquals(List.of(Status.VALID, Status.INVALID, Status.NOT_CHECKED),
                report.checks().stream().map(ValidationReport.Check::status).toList());
        // Eine nicht mögliche Prüfung lässt das Ganze ungeprüft, verdeckt aber die anderen Befunde nicht.
        assertEquals(Status.NOT_CHECKED, report.status());
        assertEquals(List.of(new ValidationFinding("Rollennummer doppelt")), report.findings());
        assertEquals(problem, report.problem());
    }

    private static MessageValidator named(String name, MessageValidator validator) {
        return new MessageValidator() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public List<ValidationFinding> validate(org.w3c.dom.Document document, MessageKind kind)
                    throws de.muenchen.enovaeditor.error.AppException {
                return validator.validate(document, kind);
            }
        };
    }

    @Test
    void answerWithFindingsIsNotSavedWhenBlocking() throws Exception {
        EnovaEditor blocking = validating(STRICT_SCHEMA).withValidationPolicy(ValidationPolicy.BLOCKING);

        OpenedMessage message = blocking.open(input());

        // Öffnen bleibt möglich, die Befunde stehen im Ergebnis.
        assertEquals(Status.INVALID, message.validation().status());

        ValidationFailedException exception =
                assertThrows(ValidationFailedException.class, () -> blocking.writeAnswer(message, request()));

        assertEquals("Die Antwort hat die Prüfung nicht bestanden und wurde nicht gespeichert.", exception.getMessage());
        assertEquals(Status.INVALID, exception.report().status());
        assertFalse(exception.report().findings().isEmpty());
        assertFalse(exception.details().isEmpty());
        assertOnlyTheMessageExists(message);
    }

    @Test
    void answerThatCannotBeCheckedIsNotSavedWhenBlocking() throws Exception {
        EnovaEditor blocking = editor
                .withValidators(List.of(new XsdMessageValidator(tempDir.resolve("fehlt.xsd"))))
                .withValidationPolicy(ValidationPolicy.BLOCKING);

        OpenedMessage message = blocking.open(input());

        assertEquals(Status.NOT_CHECKED, message.validation().status());

        ValidationFailedException exception =
                assertThrows(ValidationFailedException.class, () -> blocking.writeAnswer(message, request()));

        assertEquals("Die Antwort konnte nicht geprüft werden und wurde nicht gespeichert.", exception.getMessage());
        assertNotNull(exception.report().problem());
        assertOnlyTheMessageExists(message);
    }

    @Test
    void blockingWithoutValidatorSavesNothing() throws Exception {
        EnovaEditor blocking = editor.withValidationPolicy(ValidationPolicy.BLOCKING);
        OpenedMessage message = blocking.open(input());

        assertThrows(ValidationFailedException.class, () -> blocking.writeAnswer(message, request()));
        assertOnlyTheMessageExists(message);
    }

    @Test
    void findingsStayHintsByDefault() throws Exception {
        EnovaEditor advisory = validating(STRICT_SCHEMA);

        SavedAnswer answer = advisory.writeAnswer(advisory.open(input()), request());

        assertEquals(ValidationPolicy.ADVISORY, advisory.validationPolicy());
        assertEquals(Status.INVALID, answer.validation().status());
        assertTrue(Files.exists(answer.xmlPath()));
    }

    /**
     * Prüft die Demo-Nachricht und ihre Antwort gegen den echten XJustiz-Schemasatz. Läuft nur, wenn
     * {@code XJUSTIZ_SCHEMA} auf {@code xjustiz_2900_dabag_3_3.xsd} eines entpackten Schemasatzes zeigt.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "XJUSTIZ_SCHEMA", matches = ".+")
    void demoMessageAndItsAnswerMatchTheXJustizSchema() throws Exception {
        EnovaEditor blocking = editor
                .withValidators(List.of(new XsdMessageValidator(Path.of(System.getenv("XJUSTIZ_SCHEMA")))))
                .withValidationPolicy(ValidationPolicy.BLOCKING);

        OpenedMessage message = blocking.open(input());
        SavedAnswer answer = blocking.writeAnswer(message, request());

        assertEquals(List.of(), message.validation().findings());
        assertTrue(answer.validation().isValid(), () -> answer.validation().findings().toString());
    }

    private EnovaEditor validating(String schema) throws Exception {
        Path schemaFile = Files.writeString(tempDir.resolve("schema.xsd"), schema);
        return editor.withValidators(List.of(new XsdMessageValidator(schemaFile)));
    }

    private Path input() {
        return TestHome.copyDemoMessage(SEVERAL_REQUESTS, work);
    }

    private AnswerRequest request() {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(new DecisionChoice("011", "019"), new DecisionChoice("012", "021"), new DecisionChoice("013", "023"))
        );
    }

    private void assertOnlyTheMessageExists(OpenedMessage message) throws Exception {
        try (var files = Files.list(work)) {
            assertEquals(List.of(message.path()), files.toList());
        }
    }
}
