package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnovaProfileValidatorTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";

    @TempDir
    Path tempDir;

    private final EnovaProfileValidator validator = new EnovaProfileValidator();
    private String demo;

    @BeforeEach
    void setUp() throws Exception {
        demo = Files.readString(TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("demo")));
    }

    @Test
    void demoMessageAndItsAnswerHaveNoFindings() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        EnovaEditor editor = EnovaEditor.load(home, TestHome.CLOCK).withValidators(List.of(validator));

        OpenedMessage message = editor.open(TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("work")));
        SavedAnswer answer = editor.writeAnswer(message, new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(new DecisionChoice("011", "019"))
        ));

        assertTrue(message.validation().isValid(), () -> message.validation().findings().toString());
        assertTrue(answer.validation().isValid(), () -> answer.validation().findings().toString());
    }

    @Test
    void reportsMissingDocumentData() throws Exception {
        String xml = demo.replaceAll("(?s)<tns:datenDerUrkunde>.*?</tns:datenDerUrkunde>", "");

        assertEquals(List.of(EnovaProfileValidator.DOCUMENT_MISSING), codes(xml));
    }

    @Test
    void reportsDuplicateRoleNumbers() throws Exception {
        String xml = demo.replace("<tns:rollennummer>4</tns:rollennummer>", "<tns:rollennummer>3</tns:rollennummer>");

        List<ValidationFinding> findings = validator.validate(load(xml), MessageKind.REQUEST);

        assertEquals(List.of(EnovaProfileValidator.ROLE_NUMBER_DUPLICATE),
                findings.stream().map(ValidationFinding::code).toList());
        assertTrue(findings.getFirst().message().contains("Rollennummer 3"), findings.toString());
    }

    @Test
    void reportsDuplicateParticipantNumbers() throws Exception {
        String xml = demo.replace("<tns:beteiligtennummer>3</tns:beteiligtennummer>",
                "<tns:beteiligtennummer>2</tns:beteiligtennummer>");

        assertEquals(List.of(EnovaProfileValidator.PARTICIPANT_NUMBER_DUPLICATE), codes(xml));
    }

    @Test
    void reportsReferencesToUnknownRoles() throws Exception {
        String xml = demo.replaceFirst("<tns:ref.rollennummer>1</tns:ref.rollennummer>",
                "<tns:ref.rollennummer>9</tns:ref.rollennummer>");

        assertEquals(List.of(EnovaProfileValidator.ROLE_REFERENCE_UNKNOWN), codes(xml));
    }

    private List<String> codes(String xml) throws Exception {
        return validator.validate(load(xml), MessageKind.REQUEST).stream().map(ValidationFinding::code).toList();
    }

    private Document load(String xml) throws Exception {
        Path file = Files.writeString(tempDir.resolve("nachricht.xml"), xml);
        return new XmlLoader().load(file.toFile());
    }
}
