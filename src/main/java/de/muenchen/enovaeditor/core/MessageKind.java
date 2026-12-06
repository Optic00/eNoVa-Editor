package de.muenchen.enovaeditor.core;

/** Art der Nachricht, die ein {@link MessageValidator} prüft. */
public enum MessageKind {
    /** Eingegangene Nachricht mit Ersuchen um Sachentscheidung. */
    REQUEST,
    /** Vom Editor erzeugte Antwort. */
    ANSWER
}
