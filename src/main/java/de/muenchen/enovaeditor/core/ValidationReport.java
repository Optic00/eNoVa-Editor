package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;

import java.util.List;

/**
 * Ergebnis der zusätzlichen Prüfungen einer Nachricht.
 *
 * @param status   Gesamtergebnis
 * @param findings Befunde aller Prüfungen
 * @param problem  warum eine Prüfung nicht durchgeführt werden konnte, sonst {@code null}
 */
public record ValidationReport(Status status, List<ValidationFinding> findings, AppException problem) {

    public enum Status {
        /** Es wurde nicht geprüft: Es ist keine Prüfung eingerichtet, oder sie war nicht möglich. */
        NOT_CHECKED,
        /** Alle Prüfungen sind ohne Befund durchgelaufen. */
        VALID,
        /** Mindestens eine Prüfung hat Befunde geliefert. */
        INVALID
    }

    public ValidationReport {
        findings = List.copyOf(findings);
    }

    /** Eine ungeprüfte Nachricht gilt nicht als gültig. */
    public boolean isValid() {
        return status == Status.VALID;
    }

    static ValidationReport notChecked() {
        return new ValidationReport(Status.NOT_CHECKED, List.of(), null);
    }
}
