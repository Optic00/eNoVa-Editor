package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.nio.file.Path;
import java.util.List;

/**
 * Das Aufteilen ist gescheitert, nachdem schon Einzeldateien gespeichert wurden.
 * {@link #getCause()} ist der ursprüngliche Fehler, {@link #savedFiles()} nennt die vorhandenen Dateien.
 */
public class SplitWriteException extends AppException {

    private final List<Path> savedFiles;

    public SplitWriteException(List<Path> savedFiles, Exception cause) {
        super(
                "Die Aufteilung wurde nur teilweise gespeichert. Bereits erzeugte Dateien bleiben erhalten.",
                savedFiles.stream()
                        .map(file -> new ErrorDetail("Bereits gespeicherte Datei", file.toString()))
                        .toList(),
                cause
        );
        this.savedFiles = List.copyOf(savedFiles);
    }

    public List<Path> savedFiles() {
        return savedFiles;
    }
}
