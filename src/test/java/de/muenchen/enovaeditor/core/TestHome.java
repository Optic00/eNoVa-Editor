package de.muenchen.enovaeditor.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

/**
 * Baut für Tests ein eigenes Programmverzeichnis aus den Konfigurationsdateien des Repositories auf,
 * damit einzelne Dateien verändert oder entfernt werden können.
 */
public final class TestHome {

    public static final Path REPOSITORY = Path.of("").toAbsolutePath();

    /** Ergibt in Dateinamen den Zeitstempel 20261206101530123. */
    public static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-06T10:15:30.123Z"),
            ZoneId.of("UTC")
    );

    public static final String TIMESTAMP = "20261206101530123";

    public static final String SENDER = "Stadt Musterhausen";

    private static final List<String> CONFIG_FILES = List.of(
            "Input.htm",
            "Output.htm",
            "codelists.properties",
            "help-config.properties",
            "sender-config.xml",
            "xml-output-config.xml",
            "decision-config.xml",
            "caseworkers.xml",
            "answer-transform.xsl",
            "schriftgutobjekte.xml"
    );

    private TestHome() {
    }

    /** Legt unter {@code directory} die Unterordner "app" und "user" an und kopiert die Konfiguration nach "app". */
    public static EditorHome create(Path directory) {
        try {
            Path application = Files.createDirectories(directory.resolve("app"));
            Path user = Files.createDirectories(directory.resolve("user"));

            for (String file : CONFIG_FILES) {
                Files.copy(REPOSITORY.resolve(file), application.resolve(file));
            }

            // Mit dem ausgelieferten Platzhalter entsteht keine Antwort.
            Files.writeString(application.resolve("sender-config.xml"),
                    "<sender><name>" + SENDER + "</name></sender>");

            Path codelists = Files.createDirectories(application.resolve("codelists"));

            try (Stream<Path> files = Files.list(REPOSITORY.resolve("codelists"))) {
                for (Path file : files.toList()) {
                    Files.copy(file, codelists.resolve(file.getFileName()));
                }
            }

            return EditorHome.of(application, user);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Kopiert eine Beispielnachricht aus "demo-output" in ein Arbeitsverzeichnis. */
    public static Path copyDemoMessage(String fileName, Path directory) {
        try {
            Files.createDirectories(directory);
            return Files.copy(
                    REPOSITORY.resolve("demo-output").resolve(fileName),
                    directory.resolve(fileName)
            );
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
