package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.codelist.CodelistConfig;
import de.muenchen.enovaeditor.codelist.CodelistDefinition;
import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.codelist.GenericodeReader;
import de.muenchen.enovaeditor.error.AppException;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Bezeichnungen zu Codes für eine Ansicht. Jede Codeliste wird nur einmal gelesen. */
final class CodelistLabels {

    private final CodelistConfig config;
    private final Map<Path, Map<String, String>> labelsByFile = new HashMap<>();

    CodelistLabels(CodelistConfig config) {
        this.config = config;
    }

    /**
     * Bezeichnung aus der Listenversion, die die Nachricht nennt, sonst aus der eingerichteten Liste.
     * Ein unbekannter Code darf die Ansicht nicht verhindern: Er erscheint selbst, mit einem Hinweis.
     */
    String label(String codelist, String code, String version) throws AppException {
        CodelistDefinition definition = config.get(codelist);

        if (code.isEmpty()) {
            return "";
        }

        Optional<Path> versionFile = config.codelistFile(definition, version);
        String label = versionFile.isPresent() ? labels(versionFile.get(), definition).get(code) : null;

        if (label == null) {
            label = labels(config.codelistFile(definition), definition).get(code);
        }

        return label != null ? label : code + " (unbekannter Code)";
    }

    private Map<String, String> labels(Path file, CodelistDefinition definition) throws AppException {
        Map<String, String> labels = labelsByFile.get(file);

        if (labels == null) {
            labels = new HashMap<>();

            for (CodelistEntry entry : new GenericodeReader().readAll(file, definition)) {
                labels.putIfAbsent(entry.code(), entry.value());
            }

            labelsByFile.put(file, labels);
        }

        return labels;
    }
}
