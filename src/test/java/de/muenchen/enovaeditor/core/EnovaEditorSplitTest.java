package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.xml.FlurstueckSplitter;
import de.muenchen.enovaeditor.xml.XmlLoader;
import de.muenchen.enovaeditor.xml.XmlWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnovaEditorSplitTest {

    // Drei Flurstücke und fünf weitere betroffene Rechte.
    private static final String MIXED = "xjustiz_nachricht-Test2.xml";
    private static final String SPLIT_BASE = "xjustiz_nachricht-Test2-Split-" + TestHome.TIMESTAMP;

    @TempDir
    Path tempDir;

    private Path work;
    private EnovaEditor editor;
    private OpenedMessage message;

    @BeforeEach
    void setUp() throws Exception {
        work = tempDir.resolve("work");
        editor = EnovaEditor.load(TestHome.create(tempDir), TestHome.CLOCK);
        message = editor.open(TestHome.copyDemoMessage(MIXED, work));
    }

    @Test
    void planCountsFilesIncludingTheOneForOtherRights() throws Exception {
        SplitPlan plan = editor.planSplit(message);

        assertTrue(message.canBeSplit());
        assertEquals(3, plan.flurstueckCount());
        assertEquals(5, plan.weitereRechteCount());
        assertEquals(4, plan.fileCount());
    }

    @Test
    void planWithoutOtherRightsNeedsNoAdditionalFile() {
        assertEquals(2, new SplitPlan(2, 0).fileCount());
    }

    @Test
    void writesOneNumberedFilePerPartAndKeepsTheOriginal() throws Exception {
        byte[] original = Files.readAllBytes(message.path());

        List<Path> files = editor.split(message, editor.planSplit(message));

        assertEquals(
                List.of(
                        work.resolve(SPLIT_BASE + "-01.xml"),
                        work.resolve(SPLIT_BASE + "-02.xml"),
                        work.resolve(SPLIT_BASE + "-03.xml"),
                        work.resolve(SPLIT_BASE + "-04.xml")
                ),
                files
        );
        assertArrayEquals(original, Files.readAllBytes(message.path()));

        // Inhalt wie beim direkten Aufruf von Splitter und Writer.
        List<Document> expected = new FlurstueckSplitter().split(new XmlLoader().load(message.path().toFile()));
        Path reference = Files.createDirectories(tempDir.resolve("reference"));

        for (int i = 0; i < expected.size(); i++) {
            Path expectedFile = reference.resolve(i + ".xml");
            new XmlWriter().write(expected.get(i), expectedFile.toFile());

            assertEquals(Files.readString(expectedFile), Files.readString(files.get(i)));
        }
    }

    @Test
    void everyPartCanBeOpenedAgainAndIsNotSplitFurther() throws Exception {
        List<Path> files = editor.split(message, editor.planSplit(message));

        for (Path file : files.subList(0, 3)) {
            OpenedMessage part = editor.open(file);

            assertEquals(1, part.flurstueckCount());
            assertFalse(part.canBeSplit());
            assertEquals(message.requestCodes(), part.requestCodes());
        }

        OpenedMessage otherRights = editor.open(files.getLast());

        assertEquals(0, otherRights.flurstueckCount());

        AppException exception = assertThrows(AppException.class, () -> editor.planSplit(otherRights));

        assertEquals("Die XML-Datei enthält nicht mehrere Flurstücke.", exception.getMessage());
    }

    @Test
    void reportsFilesAlreadySavedWhenWritingStopsHalfway() throws Exception {
        Path blocked = Files.writeString(work.resolve(SPLIT_BASE + "-02.xml"), "belegt");

        SplitWriteException exception = assertThrows(SplitWriteException.class,
                () -> editor.split(message, editor.planSplit(message)));

        assertEquals(List.of(work.resolve(SPLIT_BASE + "-01.xml")), exception.savedFiles());
        assertTrue(Files.exists(work.resolve(SPLIT_BASE + "-01.xml")));
        assertFalse(Files.exists(work.resolve(SPLIT_BASE + "-03.xml")));
        assertEquals("belegt", Files.readString(blocked));

        AppException cause = assertInstanceOf(AppException.class, exception.getCause());

        assertEquals(
                "Die XML-Datei konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.",
                cause.getMessage()
        );
        assertEquals(List.of(new ErrorDetail("Zieldatei", blocked.toString())), cause.details());
        assertEquals(
                List.of(new ErrorDetail("Bereits gespeicherte Datei", work.resolve(SPLIT_BASE + "-01.xml").toString())),
                exception.details()
        );
    }

    @Test
    void failureBeforeTheFirstFileIsAnOrdinaryError() throws Exception {
        Files.writeString(work.resolve(SPLIT_BASE + "-01.xml"), "belegt");

        AppException exception = assertThrows(AppException.class,
                () -> editor.split(message, editor.planSplit(message)));

        assertFalse(exception instanceof SplitWriteException);
        assertEquals(List.of(work.resolve(SPLIT_BASE + "-01.xml"), message.path()), filesInWork());
    }

    @Test
    void planThatDoesNotMatchTheMessageWritesNothing() throws Exception {
        AppException exception = assertThrows(AppException.class,
                () -> editor.split(message, new SplitPlan(2, 0)));

        assertEquals(
                "Die Anzahl der erzeugten XML-Dokumente stimmt nicht mit der Anzahl der Flurstücke überein.",
                exception.getMessage()
        );
        assertEquals(
                List.of(new ErrorDetail("Erwartet", "2"), new ErrorDetail("Erzeugt", "4")),
                exception.details()
        );
        assertEquals(List.of(message.path()), filesInWork());
    }

    @Test
    void nothingOpenedCannotBeSplit() {
        AppException exception = assertThrows(AppException.class, () -> editor.planSplit(null));

        assertEquals("Es ist keine XML-Datei zum Aufteilen geöffnet.", exception.getMessage());
    }

    private List<Path> filesInWork() throws Exception {
        try (var files = Files.list(work)) {
            return new ArrayList<>(files.sorted().toList());
        }
    }
}
