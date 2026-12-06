package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.codelist.CodelistEntry;

import java.util.List;

/**
 * Ein Ersuchen um Sachentscheidung mit den dazu wählbaren Entscheidungen.
 *
 * @param code             Code des Ersuchens
 * @param label            Bezeichnung aus der Codelist
 * @param allowedDecisions wählbare Sachentscheidungen in der Reihenfolge der Codelist
 */
public record Request(String code, String label, List<CodelistEntry> allowedDecisions) {

    public Request {
        allowedDecisions = List.copyOf(allowedDecisions);
    }
}
