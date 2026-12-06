package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.util.List;
import java.util.Objects;

/** Eine Anlage passt nicht zu den Angaben. Es wurde nichts gespeichert. */
public class AttachmentException extends AppException {

    /** Feste Codes der Ablehnungen. */
    public enum Reason {
        /** Die Datei fehlt oder ist nicht lesbar. */
        ATTACHMENT_MISSING,
        /** Der Inhalt der Datei passt nicht zum angegebenen SHA-256. */
        ATTACHMENT_HASH,
        /** Zwei Anlagen haben denselben Dateinamen. */
        ATTACHMENT_NAME_DUPLICATE
    }

    private final Reason reason;

    AttachmentException(Reason reason, String message, List<ErrorDetail> details) {
        super(message, details);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }
}
