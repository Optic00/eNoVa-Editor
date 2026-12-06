package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerConfigLoader;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerEntry;
import de.muenchen.enovaeditor.error.AppException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Die Kontaktdaten der Sachbearbeitung.
 * <p>
 * Liegt im Programmverzeichnis eine {@code caseworkers.xml}, gilt sie für alle und kann mehrere Einträge enthalten.
 * Andernfalls gelten die persönlichen Kontaktdaten im Benutzerverzeichnis mit genau einem Eintrag.
 */
public final class CaseworkerContacts {

    /** Woher die Kontaktdaten stammen. */
    public enum Source {
        /** Aus dem Programmverzeichnis, gemeinsam für alle. */
        INSTALLATION,
        /** Persönliche Kontaktdaten aus dem Benutzerverzeichnis. */
        PERSONAL,
        /** Es sind keine verwendbaren Kontaktdaten vorhanden. */
        NONE
    }

    /**
     * Ergebnis von {@link #read()}.
     *
     * @param source           Herkunft der Kontaktdaten
     * @param file             die geladene Datei, {@code null} bei {@link Source#NONE}
     * @param entries          die geladenen Einträge
     * @param rejectedUserFile persönliche Datei, die nicht verwendet wird, sonst {@code null}
     * @param problem          warum {@code rejectedUserFile} nicht lesbar ist; {@code null}, wenn die Datei
     *                         lesbar ist, aber mehr als einen Eintrag enthält
     */
    public record Result(
            Source source,
            Path file,
            List<CaseworkerEntry> entries,
            Path rejectedUserFile,
            AppException problem
    ) {

        public Result {
            entries = List.copyOf(entries);
        }

        /** Persönliche Kontaktdaten bestehen aus genau einem Eintrag und brauchen keine Auswahl. */
        public boolean isPersonalContact() {
            return source == Source.PERSONAL;
        }
    }

    private final EditorHome home;
    private final CaseworkerConfigLoader loader = new CaseworkerConfigLoader();

    /** Kontaktdaten zu einem Programm- und Benutzerverzeichnis, auch ohne geladene Fachkonfiguration. */
    public CaseworkerContacts(EditorHome home) {
        this.home = home;
    }

    public Path installationFile() {
        return home.applicationDirectory().resolve(CaseworkerConfigLoader.CONFIG_FILE);
    }

    /** Liegt die Datei im Programmverzeichnis, werden persönliche Kontaktdaten nicht verwendet. */
    public boolean installationFileExists() {
        return Files.exists(installationFile());
    }

    /** Datei der persönlichen Kontaktdaten, {@code null} wenn es kein Benutzerverzeichnis gibt. */
    public Path userFile() throws AppException {
        Path userDirectory = home.userDirectory();

        return userDirectory == null
                ? null
                : userDirectory.resolve(CaseworkerConfigLoader.CONFIG_FILE);
    }

    /**
     * Liest die Kontaktdaten, ohne etwas zu verändern.
     * Eine fehlerhafte Datei im Programmverzeichnis ist ein Fehler. Eine unbrauchbare persönliche Datei
     * wird im Ergebnis gemeldet, damit der Aufrufer sie mit {@link #quarantine(Path)} beiseitelegen kann.
     */
    public Result read() throws AppException {
        Path installationFile = installationFile();

        if (Files.exists(installationFile)) {
            return new Result(Source.INSTALLATION, installationFile, loader.load(installationFile), null, null);
        }

        Path userFile = userFile();

        if (userFile == null || !Files.exists(userFile)) {
            return new Result(Source.NONE, null, List.of(), null, null);
        }

        List<CaseworkerEntry> entries;

        try {
            entries = loader.load(userFile);
        } catch (AppException exception) {
            return new Result(Source.NONE, null, List.of(), userFile, exception);
        }

        if (entries.size() > 1) {
            return new Result(Source.NONE, null, List.of(), userFile, null);
        }

        return new Result(Source.PERSONAL, userFile, entries, null, null);
    }

    /**
     * Benennt eine unbrauchbare persönliche Datei in {@code caseworkers.xml.ungueltig} um.
     *
     * @return die umbenannte Datei, {@code null} wenn das Umbenennen scheitert
     */
    public Path quarantine(Path userFile) {
        Path backupFile = userFile.resolveSibling(CaseworkerConfigLoader.CONFIG_FILE + ".ungueltig");

        try {
            Files.move(userFile, backupFile, StandardCopyOption.REPLACE_EXISTING);
            return backupFile;
        } catch (IOException e) {
            return null;
        }
    }
}
