package de.muenchen.enovaeditor.util;

import de.muenchen.enovaeditor.core.TestHome;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OutputPathUtilTest {

    private static final Path INPUT = Path.of("ordner", "nachricht.v2.xml").toAbsolutePath();

    @Test
    void previewIsNamedAfterTheInputFileAndTheTime() {
        assertEquals(
                INPUT.resolveSibling("nachricht.v2-" + TestHome.TIMESTAMP + ".htm"),
                OutputPathUtil.createOutputPath(INPUT, "", ".htm", TestHome.CLOCK)
        );
    }

    @Test
    void answerFilesShareOneTimestamp() {
        OutputPathUtil.OutputPaths paths = OutputPathUtil.createOutputPaths(INPUT, "Output", TestHome.CLOCK);

        assertEquals(INPUT.resolveSibling("nachricht.v2-Output-" + TestHome.TIMESTAMP + ".xml"), paths.xmlPath());
        assertEquals(INPUT.resolveSibling("nachricht.v2-Output-" + TestHome.TIMESTAMP + ".htm"), paths.htmlPath());
    }

    @Test
    void splitBaseNameHasNoExtension() {
        assertEquals(
                INPUT.resolveSibling("nachricht.v2-Split-" + TestHome.TIMESTAMP),
                OutputPathUtil.createOutputPath(INPUT, "Split", "", TestHome.CLOCK)
        );
    }
}
