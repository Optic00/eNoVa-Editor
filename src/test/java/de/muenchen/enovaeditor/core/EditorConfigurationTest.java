package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorConfigurationTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsTheDeliveredConfiguration() throws Exception {
        EditorConfiguration configuration = EditorConfiguration.load(TestHome.REPOSITORY);

        assertEquals("Behördenname in sender-config.xml eintragen", configuration.senderName());
        assertFalse(configuration.decisions().isEmpty());
        assertFalse(configuration.requestTypes().isEmpty());
        assertFalse(configuration.telekommunikationsarten().isEmpty());

        for (CodelistEntry request : configuration.requestTypes()) {
            assertTrue(configuration.hasDecisionMapping(request.code()));
            assertEquals(request.value(), configuration.requestLabel(request.code()));
            assertFalse(configuration.allowedDecisions(request.code()).isEmpty());
        }
    }

    @Test
    void allowedDecisionsFollowTheOrderOfTheCodelist() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        Files.writeString(home.applicationDirectory().resolve("decision-config.xml"), """
                <decisionMappings>
                    <request code="011">
                        <decision code="023"/>
                        <decision code="019"/>
                    </request>
                </decisionMappings>
                """);

        EditorConfiguration configuration = EditorConfiguration.load(home.applicationDirectory());

        assertEquals(List.of("019", "023"),
                configuration.allowedDecisions("011").stream().map(CodelistEntry::code).toList());
        assertEquals(List.of("011"),
                configuration.requestTypes().stream().map(CodelistEntry::code).toList());
    }

    @Test
    void requestWithoutMappingIsRejected() throws Exception {
        EditorConfiguration configuration = EditorConfiguration.load(TestHome.REPOSITORY);

        assertFalse(configuration.hasDecisionMapping("unbekannt"));
        assertNull(configuration.requestLabel("unbekannt"));

        AppException exception = assertThrows(AppException.class,
                () -> configuration.allowedDecisions("unbekannt"));

        assertEquals("Für das Ersuchen ist keine Entscheidungszuordnung konfiguriert.", exception.getMessage());
        assertEquals(List.of(new ErrorDetail("Request-Code", "unbekannt")), exception.details());
    }

    @Test
    void mappingToUnknownDecisionsLeavesNothingToChoose() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        Files.writeString(home.applicationDirectory().resolve("decision-config.xml"), """
                <decisionMappings>
                    <request code="011">
                        <decision code="gibt-es-nicht"/>
                    </request>
                </decisionMappings>
                """);

        EditorConfiguration configuration = EditorConfiguration.load(home.applicationDirectory());

        AppException exception = assertThrows(AppException.class,
                () -> configuration.allowedDecisions("011"));

        assertEquals("Für das Ersuchen ist keine auswählbare Sachentscheidung konfiguriert.", exception.getMessage());
    }

    @Test
    void emptySenderNameStopsLoading() throws Exception {
        EditorHome home = TestHome.create(tempDir);
        Files.writeString(home.applicationDirectory().resolve("sender-config.xml"),
                "<sender><name> </name></sender>");

        AppException exception = assertThrows(AppException.class,
                () -> EditorConfiguration.load(home.applicationDirectory()));

        assertEquals("In \"sender-config.xml\" ist das Element <name> leer.", exception.getMessage());
    }

    @Test
    void missingCodelistStopsLoading() throws Exception {
        EditorHome home = TestHome.create(tempDir);

        try (var files = Files.list(home.applicationDirectory().resolve("codelists"))) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }

        AppException exception = assertThrows(AppException.class,
                () -> EditorConfiguration.load(home.applicationDirectory()));

        assertTrue(exception.getMessage().endsWith("wurde nicht gefunden."), exception.getMessage());
    }
}
