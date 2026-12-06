package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Eine Antwort wurde wegen {@link ValidationPolicy#BLOCKING} nicht gespeichert. */
public class ValidationFailedException extends AppException {

    private final transient ValidationReport report;

    ValidationFailedException(ValidationReport report) {
        super(message(report), details(report), report.problem());
        this.report = Objects.requireNonNull(report, "report");
    }

    /** Das Ergebnis der Prüfung, an der das Speichern gescheitert ist. */
    public ValidationReport report() {
        return report;
    }

    private static String message(ValidationReport report) {
        return report.status() == ValidationReport.Status.INVALID
                ? "Die Antwort hat die Prüfung nicht bestanden und wurde nicht gespeichert."
                : "Die Antwort konnte nicht geprüft werden und wurde nicht gespeichert.";
    }

    private static List<ErrorDetail> details(ValidationReport report) {
        List<ErrorDetail> details = new ArrayList<>();

        if (report.problem() != null) {
            details.add(new ErrorDetail("Ursache", report.problem().getMessage()));
        }

        for (ValidationFinding finding : report.findings()) {
            details.add(new ErrorDetail(
                    finding.line() == null ? "Befund" : "Befund in Zeile " + finding.line(),
                    finding.message()
            ));
        }

        return details;
    }
}
