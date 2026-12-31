package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.core.AnswerRejectedException;
import de.muenchen.enovaeditor.core.AttachedFile;
import de.muenchen.enovaeditor.core.AttachmentException;
import de.muenchen.enovaeditor.core.SplitWriteException;
import de.muenchen.enovaeditor.core.ValidationFailedException;
import de.muenchen.enovaeditor.core.ValidationFinding;
import de.muenchen.enovaeditor.core.ValidationReport;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bausteine der JSON-Ausgabe, die alle Befehle gleich schreiben. */
final class JsonResults {

    static final String OK = "ok";
    static final String FAILED = "failed";
    static final String PARTIAL = "partial";
    static final String UNEXPECTED = "unexpected";
    static final String USAGE = "usage";

    private JsonResults() {
    }

    /** Beginnt ein Ergebnis mit den Feldern, die jede Ausgabe trägt. */
    static Map<String, Object> result(String command, String status) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("command", command);
        result.put("status", status);
        return result;
    }

    static Map<String, Object> validation(ValidationReport report) {
        List<Object> checks = new ArrayList<>();

        for (ValidationReport.Check check : report.checks()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", check.name());
            entry.put("status", check.status().name());
            entry.put("findings", findings(check.findings()));
            entry.put("problem", check.problem() == null ? null : error(check.problem()));
            checks.add(entry);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", report.status().name());
        result.put("findings", findings(report.findings()));
        result.put("problem", report.problem() == null ? null : error(report.problem()));
        result.put("checks", checks);
        return result;
    }

    private static List<Object> findings(List<ValidationFinding> findings) {
        List<Object> result = new ArrayList<>();

        for (ValidationFinding finding : findings) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("message", finding.message());
            entry.put("line", finding.line());
            entry.put("column", finding.column());
            entry.put("code", finding.code());
            result.add(entry);
        }

        return result;
    }

    static List<Object> attachments(List<AttachedFile> attachments) {
        List<Object> result = new ArrayList<>();

        for (AttachedFile attached : attachments) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("file", attached.file().toString());
            entry.put("fileName", attached.fileName());
            entry.put("documentId", attached.documentId());
            entry.put("sha256", attached.sha256());
            result.add(entry);
        }

        return result;
    }

    static Map<String, Object> error(Throwable problem) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Object> details = new ArrayList<>();

        if (problem instanceof AppException appException) {
            result.put("message", appException.getMessage());

            if (appException instanceof AnswerRejectedException rejected) {
                result.put("code", rejected.reason().name());
                result.put("requestIndex", rejected.requestIndex());
            }

            if (appException instanceof AttachmentException rejected) {
                result.put("code", rejected.reason().name());
            }

            for (ErrorDetail detail : appException.details()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("label", detail.label());
                entry.put("value", detail.value());
                details.add(entry);
            }
        } else {
            result.put("message", "Ein unerwarteter Fehler ist aufgetreten.");
            result.put("exception", problem.toString());
        }

        result.put("details", details);
        return result;
    }

    /** Ergebnis eines gescheiterten Befehls, passend zum Rückgabewert der Kommandozeile. */
    static Map<String, Object> failure(String command, Throwable problem) {

        if (problem instanceof SplitWriteException partiallySaved) {
            Map<String, Object> result = result(command, PARTIAL);
            result.put("files", paths(partiallySaved.savedFiles()));
            result.put("error", error(partiallySaved.getCause()));
            return result;
        }

        Map<String, Object> result = result(command, problem instanceof AppException ? FAILED : UNEXPECTED);
        result.put("error", error(problem));

        if (problem instanceof ValidationFailedException rejected) {
            result.put("validation", validation(rejected.report()));
        }

        return result;
    }

    /** Ergebnis eines fehlerhaften Aufrufs. Der Befehl fehlt, wenn keiner angegeben war. */
    static Map<String, Object> usage(String command, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("message", message);
        error.put("details", List.of());

        Map<String, Object> result = result(command, USAGE);
        result.put("error", error);
        return result;
    }

    static List<Object> paths(List<Path> files) {
        return new ArrayList<>(files.stream().map(Path::toString).toList());
    }
}
