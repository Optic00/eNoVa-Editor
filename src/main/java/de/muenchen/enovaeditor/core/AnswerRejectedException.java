package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.util.List;
import java.util.Objects;

/**
 * Die Angaben zu einer Antwort passen nicht zur Nachricht. Es wurde nichts gespeichert.
 * Der Code ist für Programme gedacht, die die Ablehnung auswerten; die Meldung für Menschen.
 */
public class AnswerRejectedException extends AppException {

    /** Feste Codes der Ablehnungen. */
    public enum Reason {
        /** Die Position liegt außerhalb der Ersuchen der Nachricht. */
        REQUEST_INDEX_UNKNOWN,
        /** An der Position steht ein Ersuchen mit anderem Code. */
        ANSWER_MISMATCH,
        /** Dieselbe Position ist mehrfach beantwortet. */
        ANSWER_DUPLICATE,
        /** Ein Ersuchen der Nachricht ist nicht beantwortet, obwohl eine vollständige Antwort verlangt ist. */
        ANSWER_MISSING,
        /** Eine Teilentscheidung nennt ein Grundstück, das die Nachricht nicht enthält. */
        PARCEL_UNKNOWN,
        /** Ein Grundstück hat zu einem Ersuchen mehr als eine Teilentscheidung. */
        PARCEL_DUPLICATE,
        /** Die Teilentscheidungen zu einem Ersuchen decken nicht jedes Grundstück ab. */
        PARCEL_MISSING,
        /** Zu einem Ersuchen stehen Teilentscheidungen neben einer Entscheidung für alle Grundstücke. */
        PARCEL_SCOPE_MIXED,
        /** Teilentscheidungen ohne Position zu einem Ersuchen, das die Nachricht mehrfach enthält. */
        PARCEL_REQUEST_AMBIGUOUS
    }

    private final Reason reason;
    private final Integer requestIndex;

    public AnswerRejectedException(Reason reason, Integer requestIndex, String message, List<ErrorDetail> details) {
        super(message, details);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.requestIndex = requestIndex;
    }

    public Reason reason() {
        return reason;
    }

    /** Position des betroffenen Ersuchens ab 1, {@code null} wenn die Ablehnung kein einzelnes Ersuchen betrifft. */
    public Integer requestIndex() {
        return requestIndex;
    }
}
