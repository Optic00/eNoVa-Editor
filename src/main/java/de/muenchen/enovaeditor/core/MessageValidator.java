package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import org.w3c.dom.Document;

import java.util.List;

/**
 * Einhängepunkt für zusätzliche Prüfungen einer Nachricht, zum Beispiel gegen das XJustiz-Schema.
 * <p>
 * Befunde sind Hinweise: Sie verhindern weder das Öffnen einer Nachricht noch das Speichern einer Antwort,
 * außer mit {@link ValidationPolicy#BLOCKING}, die das Speichern einer Antwort mit Befund verhindert.
 * Registriert wird ein Validator über {@link EnovaEditor#withValidators(List)}.
 * Mitgeliefert ist {@link XsdMessageValidator} für die Prüfung gegen ein XML-Schema.
 */
public interface MessageValidator {

    /** Name der Prüfung im Ergebnis, zum Beispiel {@code schema}; ohne eigene Angabe der Klassenname. */
    default String name() {
        return getClass().getSimpleName();
    }

    /**
     * @return die Befunde, leer wenn die Nachricht die Prüfung besteht
     * @throws AppException wenn die Prüfung nicht durchgeführt werden kann, etwa weil ein Schema fehlt
     */
    List<ValidationFinding> validate(Document document, MessageKind kind) throws AppException;
}
