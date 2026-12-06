package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.codelist.CodelistConfig;
import de.muenchen.enovaeditor.codelist.CodelistDefinition;
import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.codelist.GenericodeReader;
import de.muenchen.enovaeditor.config.SenderConfigLoader;
import de.muenchen.enovaeditor.config.decision.DecisionConfigLoader;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Die beim Start geladene fachliche Konfiguration: Absender, Sachentscheidungen,
 * Ersuchen und die Zuordnung, welche Entscheidungen zu welchem Ersuchen wählbar sind.
 */
public final class EditorConfiguration {

    private final Path applicationDirectory;
    private final String senderName;
    private final List<CodelistEntry> decisions;
    private final Map<String, List<String>> allowedDecisionsByRequestCode;
    private final Map<String, String> requestLabelsByCode;
    private final List<CodelistEntry> requestTypes;

    private EditorConfiguration(
            Path applicationDirectory,
            String senderName,
            List<CodelistEntry> decisions,
            Map<String, List<String>> allowedDecisionsByRequestCode,
            Map<String, String> requestLabelsByCode,
            List<CodelistEntry> requestTypes
    ) {
        this.applicationDirectory = applicationDirectory;
        this.senderName = senderName;
        this.decisions = decisions;
        this.allowedDecisionsByRequestCode = allowedDecisionsByRequestCode;
        this.requestLabelsByCode = requestLabelsByCode;
        this.requestTypes = requestTypes;
    }

    /**
     * Lädt die Konfiguration aus dem Programmverzeichnis.
     * Die Reihenfolge bestimmt, welcher Fehler bei mehreren fehlerhaften Dateien zuerst gemeldet wird.
     */
    public static EditorConfiguration load(Path applicationDirectory) throws AppException {
        Objects.requireNonNull(applicationDirectory, "applicationDirectory");

        String senderName = new SenderConfigLoader(applicationDirectory).loadSenderName();
        List<CodelistEntry> decisions = loadDecisions(applicationDirectory);
        Map<String, List<String>> allowedDecisions = new DecisionConfigLoader(applicationDirectory).load();

        List<CodelistEntry> requestEntries = loadRequestEntries(applicationDirectory);
        Map<String, String> requestLabels = new LinkedHashMap<>();

        for (CodelistEntry entry : requestEntries) {
            requestLabels.put(entry.code(), entry.value());
        }

        return new EditorConfiguration(
                applicationDirectory,
                senderName,
                List.copyOf(decisions),
                allowedDecisions,
                Map.copyOf(requestLabels),
                requestEntries.stream()
                        .filter(entry -> allowedDecisions.containsKey(entry.code()))
                        .toList()
        );
    }

    public String senderName() {
        return senderName;
    }

    /** Alle Einträge der Codelist "Sachentscheidung". */
    public List<CodelistEntry> decisions() {
        return decisions;
    }

    /** Ersuchen, die einer Antwort hinzugefügt werden können: in der Codelist vorhanden und mit Entscheidungen belegt. */
    public List<CodelistEntry> requestTypes() {
        return requestTypes;
    }

    public boolean hasDecisionMapping(String requestCode) {
        return allowedDecisionsByRequestCode.containsKey(requestCode);
    }

    public boolean hasRequestLabel(String requestCode) {
        return requestLabelsByCode.containsKey(requestCode);
    }

    /** Bezeichnung des Ersuchens aus der Codelist, {@code null} wenn der Code dort fehlt. */
    public String requestLabel(String requestCode) {
        return requestLabelsByCode.get(requestCode);
    }

    /** Die zum Ersuchen wählbaren Sachentscheidungen in der Reihenfolge der Codelist. */
    public List<CodelistEntry> allowedDecisions(String requestCode) throws AppException {

        List<String> allowedDecisionCodes = allowedDecisionsByRequestCode.get(requestCode);

        if (allowedDecisionCodes == null) {
            throw missingDecisionMapping(requestCode);
        }

        List<CodelistEntry> allowedEntries = decisions.stream()
                .filter(entry -> allowedDecisionCodes.contains(entry.code()))
                .toList();

        if (allowedEntries.isEmpty()) {
            throw new AppException(
                    "Für das Ersuchen ist keine auswählbare Sachentscheidung konfiguriert.",
                    List.of(new ErrorDetail("Request-Code", requestCode))
            );
        }

        return allowedEntries;
    }

    /** Liest die Codelist der Telekommunikationsarten bei jedem Aufruf neu, wie der Kontaktdaten-Dialog es erwartet. */
    public List<CodelistEntry> telekommunikationsarten() throws AppException {
        CodelistConfig config = new CodelistConfig(applicationDirectory);
        CodelistDefinition definition = config.get("telekommunikationsart");

        return new GenericodeReader().readAll(config.codelistFile(definition), definition);
    }

    static AppException missingDecisionMapping(String requestCode) {
        return new AppException(
                "Für das Ersuchen ist keine Entscheidungszuordnung konfiguriert.",
                List.of(new ErrorDetail("Request-Code", requestCode))
        );
    }

    static AppException missingRequestLabel(String requestCode) {
        return new AppException(
                "Für das Ersuchen ist keine Bezeichnung konfiguriert.",
                List.of(new ErrorDetail("Request-Code", requestCode))
        );
    }

    private static List<CodelistEntry> loadDecisions(Path applicationDirectory) throws AppException {
        CodelistConfig config = new CodelistConfig(applicationDirectory);
        CodelistDefinition definition = config.get("sachentscheidung");
        Path codelistFile = config.codelistFile(definition);
        List<CodelistEntry> entries = new GenericodeReader().readAll(codelistFile, definition);

        if (entries.isEmpty()) {
            throw new AppException(
                    "Die Sachentscheidung-Codelist enthält keine auswählbaren Einträge.",
                    List.of(new ErrorDetail("Datei", codelistFile.toString()))
            );
        }

        return entries;
    }

    private static List<CodelistEntry> loadRequestEntries(Path applicationDirectory) throws AppException {
        CodelistConfig config = new CodelistConfig(applicationDirectory);
        CodelistDefinition definition = config.get("ersuchenSachentscheidung");
        Path codelistFile = config.codelistFile(definition);
        List<CodelistEntry> entries = new GenericodeReader().readAll(codelistFile, definition);

        if (entries.isEmpty()) {
            throw new AppException(
                    "Die Ersuchen-Sachentscheidung-Codelist enthält keine Einträge.",
                    List.of(new ErrorDetail("Datei", codelistFile.toString()))
            );
        }

        Map<String, String> labels = new LinkedHashMap<>();

        for (CodelistEntry entry : entries) {
            if (labels.putIfAbsent(entry.code(), entry.value()) != null) {
                throw new AppException(
                        "Die Ersuchen-Sachentscheidung-Codelist enthält einen Code mehrfach.",
                        List.of(
                                new ErrorDetail("Datei", codelistFile.toString()),
                                new ErrorDetail("Code", entry.code())
                        )
                );
            }
        }

        return entries;
    }
}
