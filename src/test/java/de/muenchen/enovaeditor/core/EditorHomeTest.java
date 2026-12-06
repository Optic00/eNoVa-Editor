package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.SenderConfigLoader;
import de.muenchen.enovaeditor.config.decision.DecisionConfigLoader;
import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.config.output.OutputConfigLoader;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.template.TemplateLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EditorHomeTest {

    @TempDir
    Path tempDir;

    @Test
    void loadersReadFromTheGivenApplicationDirectory() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        Path application = home.applicationDirectory();

        Files.writeString(application.resolve("sender-config.xml"),
                "<sender><name>Gemeinde Testhausen</name></sender>");
        Files.writeString(application.resolve("xml-output-config.xml"),
                "<output><lineEnding>LF</lineEnding></output>");

        assertEquals("Gemeinde Testhausen", new SenderConfigLoader(application).loadSenderName());
        assertEquals(LineEnding.LF, new OutputConfigLoader(application).loadLineEnding());
        assertEquals(application.resolve("Input.htm"),
                new TemplateLoader(application).loadInputTemplate().path());
        assertEquals(new DecisionConfigLoader().load(), new DecisionConfigLoader(application).load());
    }

    @Test
    void missingConfigurationFileIsReportedWithItsPath() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        Path template = home.applicationDirectory().resolve("Input.htm");
        Files.delete(template);

        AppException exception = assertThrows(AppException.class,
                () -> new TemplateLoader(home.applicationDirectory()).loadInputTemplate());

        assertEquals("Die Datei \"Input.htm\" wurde nicht gefunden.", exception.getMessage());
        assertEquals(List.of(new ErrorDetail("Datei", template.toString())), exception.details());
    }

    @Test
    void detectUsesTheSameDirectoriesAsTheUserInterface() throws Exception {
        EditorHome home = EditorHome.detect();

        assertEquals(TestHome.REPOSITORY, home.applicationDirectory());
    }
}
