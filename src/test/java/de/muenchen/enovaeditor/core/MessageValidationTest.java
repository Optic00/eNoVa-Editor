package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.core.ValidationReport.Status;
import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageValidationTest {

    private static final String SEVERAL_REQUESTS = "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml";

    @TempDir
    Path tempDir;

    private EditorHome home;
    private EnovaEditor editor;
    private Path input;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        editor = EnovaEditor.load(home, TestHome.CLOCK);
        input = TestHome.copyDemoMessage(SEVERAL_REQUESTS, tempDir.resolve("work"));
    }

    @Test
    void withoutValidatorNothingIsClaimedToBeValid() throws Exception {
        OpenedMessage message = editor.open(input);
        SavedAnswer answer = editor.writeAnswer(message, request());

        assertEquals(Status.NOT_CHECKED, message.validation().status());
        assertFalse(message.validation().isValid());
        assertEquals(Status.NOT_CHECKED, answer.validation().status());
    }

    @Test
    void validatorSeesRequestAndAnswer() throws Exception {
        List<MessageKind> seen = new ArrayList<>();
        EnovaEditor validating = editor.withValidators(List.of((document, kind) -> {
            seen.add(kind);
            return List.of();
        }));

        OpenedMessage message = validating.open(input);
        SavedAnswer answer = validating.writeAnswer(message, request());

        assertEquals(List.of(MessageKind.REQUEST, MessageKind.ANSWER), seen);
        assertTrue(message.validation().isValid());
        assertTrue(answer.validation().isValid());
    }

    @Test
    void findingsNeitherPreventOpeningNorSaving() throws Exception {
        ValidationFinding finding = new ValidationFinding("Element fehlt", 12, 4);
        EnovaEditor validating = editor.withValidators(List.of(
                (document, kind) -> List.of(finding),
                (document, kind) -> List.of(new ValidationFinding("Zweiter Befund"))
        ));

        OpenedMessage message = validating.open(input);
        SavedAnswer answer = validating.writeAnswer(message, request());

        assertEquals(Status.INVALID, message.validation().status());
        assertEquals(List.of(finding, new ValidationFinding("Zweiter Befund")), message.validation().findings());
        assertNull(message.validation().problem());
        assertEquals(Status.INVALID, answer.validation().status());
        assertTrue(Files.exists(answer.xmlPath()));
    }

    @Test
    void checkThatCannotRunLeavesTheMessageUnchecked() throws Exception {
        AppException problem = new AppException("Das Schema wurde nicht gefunden.", List.of());
        EnovaEditor validating = editor.withValidators(List.of((document, kind) -> {
            throw problem;
        }));

        OpenedMessage message = validating.open(input);

        assertEquals(Status.NOT_CHECKED, message.validation().status());
        assertSame(problem, message.validation().problem());
        assertFalse(message.validation().isValid());
    }

    private AnswerRequest request() {
        return new AnswerRequest(
                "AZ-81",
                "Bürgermeister",
                home.applicationDirectory().resolve("caseworkers.xml"),
                List.of(new DecisionChoice("011", "019"))
        );
    }
}
