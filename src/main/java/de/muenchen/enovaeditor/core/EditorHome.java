package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.error.AppException;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Verzeichnisse, aus denen der Editor seine Konfiguration liest.
 *
 * @param applicationDirectory Programmverzeichnis mit Templates, Codelists und Konfigurationsdateien
 * @param userDirectory        Benutzerverzeichnis für persönliche Kontaktdaten, {@code null} wenn keines ermittelbar ist
 */
public record EditorHome(Path applicationDirectory, Path userDirectory) {

    public EditorHome {
        Objects.requireNonNull(applicationDirectory, "applicationDirectory");
    }

    /**
     * Ermittelt die Verzeichnisse wie beim Start der Oberfläche:
     * Programmverzeichnis aus ENOVA_HOME bzw. dem Speicherort des Programms,
     * Benutzerverzeichnis aus ENOVA_USER_HOME bzw. den Vorgaben des Betriebssystems.
     */
    public static EditorHome detect() throws AppException {
        return new EditorHome(
                ApplicationPaths.getApplicationDirectory(),
                ApplicationPaths.getUserDirectory()
        );
    }
}
