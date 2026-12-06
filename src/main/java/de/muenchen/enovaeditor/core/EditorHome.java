package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.error.AppException;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Verzeichnisse, aus denen der Editor seine Konfiguration liest:
 * das Programmverzeichnis mit Templates, Codelists und Konfigurationsdateien
 * und das Benutzerverzeichnis für persönliche Kontaktdaten.
 */
public final class EditorHome {

    private final Path applicationDirectory;
    private final Path userDirectory;
    private final boolean detectUserDirectory;

    private EditorHome(Path applicationDirectory, Path userDirectory, boolean detectUserDirectory) {
        this.applicationDirectory = Objects.requireNonNull(applicationDirectory, "applicationDirectory");
        this.userDirectory = userDirectory;
        this.detectUserDirectory = detectUserDirectory;
    }

    /**
     * Ermittelt die Verzeichnisse wie beim Start der Oberfläche:
     * Programmverzeichnis aus ENOVA_HOME bzw. dem Speicherort des Programms,
     * Benutzerverzeichnis aus ENOVA_USER_HOME bzw. den Vorgaben des Betriebssystems.
     * <p>
     * Das Benutzerverzeichnis wird erst ermittelt, wenn es gebraucht wird. Eine fehlerhafte Angabe
     * stört deshalb nicht, solange die Kontaktdaten im Programmverzeichnis liegen.
     */
    public static EditorHome detect() throws AppException {
        return new EditorHome(ApplicationPaths.getApplicationDirectory(), null, true);
    }

    /**
     * Feste Verzeichnisse, etwa für Tests.
     *
     * @param userDirectory darf {@code null} sein, wenn es kein Benutzerverzeichnis gibt
     */
    public static EditorHome of(Path applicationDirectory, Path userDirectory) {
        return new EditorHome(applicationDirectory, userDirectory, false);
    }

    public Path applicationDirectory() {
        return applicationDirectory;
    }

    /** Das Benutzerverzeichnis, {@code null} wenn keines ermittelbar ist. */
    public Path userDirectory() throws AppException {
        return detectUserDirectory ? ApplicationPaths.getUserDirectory() : userDirectory;
    }
}
