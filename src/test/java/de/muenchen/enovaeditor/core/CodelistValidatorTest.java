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

class CodelistValidatorTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";

    @TempDir
    Path tempDir;

    private EditorHome home;
    private CodelistValidator validator;
    private String demo;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        validator = CodelistValidator.fromDirectory(home.applicationDirectory().resolve("codelists"));
        demo = Files.readString(TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("demo")));
    }

    @Test
    void demoMessageAndItsAnswerHaveNoFindings() throws Exception {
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
    void reportsACodeThatTheCodelistVersionDoesNotContain() throws Exception {
        String xml = demo.replaceFirst("<code>208</code>", "<code>999</code>");

        List<ValidationFinding> findings = validator.validate(load(xml), MessageKind.REQUEST);

        assertEquals(List.of(CodelistValidator.CODELIST_CODE_UNKNOWN), codes(findings));
        assertTrue(findings.getFirst().message().contains("999"), findings.toString());
        assertTrue(findings.getFirst().message().contains("gds.rollenbezeichnung"), findings.toString());
    }

    @Test
    void reportsAVersionThatIsNotSetUp() throws Exception {
        String xml = demo.replace("<tns:rollenbezeichnung listVersionID=\"3.5\">",
                "<tns:rollenbezeichnung listVersionID=\"2.0\">");

        List<ValidationFinding> findings = validator.validate(load(xml), MessageKind.REQUEST);

        // Jede Abweichung wird einmal gemeldet, auch wenn mehrere Rollen sie haben.
        assertEquals(List.of(CodelistValidator.CODELIST_VERSION_UNKNOWN), codes(findings));
        assertTrue(findings.getFirst().message().contains("3.5, 3.6"), findings.toString());
    }

    @Test
    void parentNameSelectsTheCodelistOfAGenericallyNamedCode() throws Exception {
        String xml = Files.readString(TestHome.copyDemoMessage("xjustiz_nachricht-Test2.xml", tempDir.resolve("test2")))
                .replaceAll("(?s)(<tns:artDesRechtsgeschaefts>\\s*<tns:art listVersionID=\"1.1\">\\s*<code>)[^<]*",
                        "$1999");

        assertEquals(List.of(CodelistValidator.CODELIST_CODE_UNKNOWN),
                codes(validator.validate(load(xml), MessageKind.REQUEST)));
    }

    @Test
    void codesWithoutASetUpCodelistAreNotChecked() throws Exception {
        String xml = demo.replace("<tns:staat listVersionID=\"6.1\">", "<tns:staat listVersionID=\"0.1\">");

        assertEquals(List.of(), validator.validate(load(xml), MessageKind.REQUEST));
    }

    @Test
    void listUriSelectsTheCodelist() throws Exception {
        String xml = demo.replaceFirst("<tns:staat listVersionID=\"6.1\">",
                "<tns:staat listURI=\"urn:xoev-de:xjustiz:codeliste:gds.rollenbezeichnung\" listVersionID=\"3.5\">");

        // Code 000 gibt es in den Rollenbezeichnungen nicht.
        assertEquals(List.of(CodelistValidator.CODELIST_CODE_UNKNOWN),
                codes(validator.validate(load(xml), MessageKind.REQUEST)));
    }

    private static List<String> codes(List<ValidationFinding> findings) {
        return findings.stream().map(ValidationFinding::code).toList();
    }

    private Document load(String xml) throws Exception {
        Path file = Files.writeString(tempDir.resolve("nachricht.xml"), xml);
        return new XmlLoader().load(file.toFile());
    }
}
