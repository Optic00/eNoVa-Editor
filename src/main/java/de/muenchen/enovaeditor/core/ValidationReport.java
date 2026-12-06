package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;

import java.util.List;
import java.util.Objects;

/**
 * Ergebnis der zusätzlichen Prüfungen einer Nachricht.
 *
 * @param status   Gesamtergebnis
 * @param findings Befunde aller Prüfungen
 * @param problem  warum eine Prüfung nicht durchgeführt werden konnte, sonst {@code null}
 * @param checks   Ergebnis jeder einzelnen Prüfung, etwa Schema, Profil und Codelisten, in der Reihenfolge der Validatoren
 */
public record ValidationReport(Status status, List<ValidationFinding> findings, AppException problem, List<Check> checks) {

    /**
     * Ergebnis einer einzelnen Prüfung.
     *
     * @param name     Name der Prüfung, siehe {@link MessageValidator#name()}
     * @param status   Ergebnis dieser Prüfung
     * @param findings ihre Befunde
     * @param problem  warum sie nicht durchgeführt werden konnte, sonst {@code null}
     */
    public record Check(String name, Status status, List<ValidationFinding> findings, AppException problem) {

        public Check {
            findings = List.copyOf(findings);
        }
    }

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
        checks = List.copyOf(checks);
    }

    /** Ein Gesamtergebnis ohne Einzelergebnisse. */
    public ValidationReport(Status status, List<ValidationFinding> findings, AppException problem) {
        this(status, findings, problem, List.of());
    }

    /**
     * Fasst Einzelergebnisse zusammen: Ist eine Prüfung nicht möglich gewesen, gilt das Ganze als ungeprüft,
     * sonst als ungültig, sobald eine Prüfung einen Befund hat.
     */
    public static ValidationReport of(List<Check> checks) {
        if (checks.isEmpty()) {
            return notChecked();
        }

        List<ValidationFinding> findings = checks.stream()
                .flatMap(check -> check.findings().stream())
                .toList();
        AppException problem = checks.stream()
                .map(Check::problem)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        Status status = problem != null
                ? Status.NOT_CHECKED
                : findings.isEmpty() ? Status.VALID : Status.INVALID;

        return new ValidationReport(status, findings, problem, checks);
    }

    /** Eine ungeprüfte Nachricht gilt nicht als gültig. */
    public boolean isValid() {
        return status == Status.VALID;
    }

    static ValidationReport notChecked() {
        return new ValidationReport(Status.NOT_CHECKED, List.of(), null);
    }
}
