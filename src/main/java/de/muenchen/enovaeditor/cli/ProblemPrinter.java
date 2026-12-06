package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.core.AnswerRejectedException;
import de.muenchen.enovaeditor.core.AttachmentException;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.io.PrintWriter;

/** Gibt Fehler so aus, wie die Oberfläche sie im Dialog zeigt: Meldung, dann die Details als "Bezeichnung: Wert". */
final class ProblemPrinter {

    private static final String UNEXPECTED_ERROR_MESSAGE = "Ein unerwarteter Fehler ist aufgetreten.";

    private ProblemPrinter() {
    }

    static void print(PrintWriter err, Throwable problem, boolean stackTrace) {

        if (problem instanceof AppException appException) {
            err.println("Fehler: " + appException.getMessage());

            if (appException instanceof AnswerRejectedException rejected) {
                err.println("  Fehlercode: " + rejected.reason());
            }

            if (appException instanceof AttachmentException rejected) {
                err.println("  Fehlercode: " + rejected.reason());
            }

            for (ErrorDetail detail : appException.details()) {
                err.println("  " + detail.label() + ": " + detail.value());
            }
        } else {
            err.println("Fehler: " + UNEXPECTED_ERROR_MESSAGE);
            err.println("  " + problem);
        }

        if (stackTrace) {
            problem.printStackTrace(err);
        }

        err.flush();
    }
}
