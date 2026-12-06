package de.muenchen.enovaeditor.core;

/**
 * Was beim Aufteilen einer Nachricht entsteht.
 *
 * @param flurstueckCount    Anzahl der Flurstücke; je Flurstück entsteht eine Einzeldatei
 * @param weitereRechteCount Anzahl der weiteren betroffenen Rechte, die nicht nach Flurstücken aufgeteilt
 *                           und gemeinsam in eine zusätzliche Einzeldatei übernommen werden
 */
public record SplitPlan(int flurstueckCount, int weitereRechteCount) {

    /** Anzahl der Einzeldateien, die beim Aufteilen entstehen. */
    public int fileCount() {
        return flurstueckCount + (weitereRechteCount > 0 ? 1 : 0);
    }
}
