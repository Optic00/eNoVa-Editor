package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.error.AppException;

/** Stellt den Kern bereit. Im Programm aus dem Installationsverzeichnis, in Tests aus einem eigenen Verzeichnis. */
@FunctionalInterface
public interface EditorFactory {

    EnovaEditor create() throws AppException;
}
