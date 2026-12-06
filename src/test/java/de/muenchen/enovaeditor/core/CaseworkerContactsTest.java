package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerEntry;
import de.muenchen.enovaeditor.core.CaseworkerContacts.Source;
import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaseworkerContactsTest {

    private static final String ONE_ENTRY = """
            <caseworkers>
                <entry name="Frau Beispiel"/>
            </caseworkers>
            """;

    private static final String TWO_ENTRIES = """
            <caseworkers>
                <entry name="Frau Beispiel"/>
                <entry name="Herr Muster"/>
            </caseworkers>
            """;

    @TempDir
    Path tempDir;

    private EditorHome home;
    private CaseworkerContacts contacts;
    private Path installationFile;
    private Path userFile;

    @BeforeEach
    void setUp() throws Exception {
        home = TestHome.create(tempDir);
        contacts = EnovaEditor.load(home).caseworkers();
        installationFile = home.applicationDirectory().resolve("caseworkers.xml");
        userFile = home.userDirectory().resolve("caseworkers.xml");
    }

    @Test
    void installationFileServesEveryone() throws Exception {
        Files.writeString(userFile, ONE_ENTRY);

        CaseworkerContacts.Result result = contacts.read();

        assertTrue(contacts.installationFileExists());
        assertEquals(Source.INSTALLATION, result.source());
        assertEquals(installationFile, result.file());
        assertEquals(
                List.of(new CaseworkerEntry("Bürgermeister"), new CaseworkerEntry("Antonia"), new CaseworkerEntry("Chef")),
                result.entries()
        );
        assertFalse(result.isPersonalContact());
        assertNull(result.rejectedUserFile());
    }

    @Test
    void brokenInstallationFileIsAnError() throws Exception {
        Files.writeString(installationFile, "<falsch/>");

        assertThrows(AppException.class, () -> contacts.read());
    }

    @Test
    void personalFileIsUsedWithoutInstallationFile() throws Exception {
        Files.delete(installationFile);
        Files.writeString(userFile, ONE_ENTRY);

        CaseworkerContacts.Result result = contacts.read();

        assertFalse(contacts.installationFileExists());
        assertEquals(userFile, contacts.userFile());
        assertEquals(Source.PERSONAL, result.source());
        assertEquals(userFile, result.file());
        assertEquals(List.of(new CaseworkerEntry("Frau Beispiel")), result.entries());
        assertTrue(result.isPersonalContact());
    }

    @Test
    void nothingIsLoadedWithoutAnyFile() throws Exception {
        Files.delete(installationFile);

        CaseworkerContacts.Result result = contacts.read();

        assertEquals(Source.NONE, result.source());
        assertNull(result.file());
        assertEquals(List.of(), result.entries());
        assertNull(result.rejectedUserFile());
    }

    @Test
    void nothingIsLoadedWithoutUserDirectory() throws Exception {
        Files.delete(installationFile);
        CaseworkerContacts withoutUserDirectory =
                EnovaEditor.load(EditorHome.of(home.applicationDirectory(), null)).caseworkers();

        assertNull(withoutUserDirectory.userFile());
        assertEquals(Source.NONE, withoutUserDirectory.read().source());
    }

    @Test
    void unreadablePersonalFileIsReportedAndLeftInPlace() throws Exception {
        Files.delete(installationFile);
        Files.writeString(userFile, "kein XML");

        CaseworkerContacts.Result result = contacts.read();

        assertEquals(Source.NONE, result.source());
        assertEquals(userFile, result.rejectedUserFile());
        assertNotNull(result.problem());
        assertEquals("Die XML-Datei enthält ungültiges XML.", result.problem().getMessage());
        assertTrue(Files.exists(userFile));
    }

    @Test
    void personalFileWithSeveralEntriesIsRejectedWithoutProblem() throws Exception {
        Files.delete(installationFile);
        Files.writeString(userFile, TWO_ENTRIES);

        CaseworkerContacts.Result result = contacts.read();

        assertEquals(Source.NONE, result.source());
        assertEquals(List.of(), result.entries());
        assertEquals(userFile, result.rejectedUserFile());
        assertNull(result.problem());
    }

    @Test
    void quarantineRenamesTheFileAndReplacesAnOlderBackup() throws Exception {
        Path backup = userFile.resolveSibling("caseworkers.xml.ungueltig");
        Files.writeString(backup, "alt");
        Files.writeString(userFile, TWO_ENTRIES);

        assertEquals(backup, contacts.quarantine(userFile));
        assertFalse(Files.exists(userFile));
        assertEquals(TWO_ENTRIES, Files.readString(backup));
    }

    @Test
    void quarantineReportsFailureInsteadOfThrowing() {
        assertNull(contacts.quarantine(userFile));
    }
}
