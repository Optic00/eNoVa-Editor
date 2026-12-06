package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Prüfsummen geschriebener und übergebener Dateien. */
final class FileHashes {

    private FileHashes() {
    }

    /** @return SHA-256 der Datei, hexadezimal in Kleinbuchstaben */
    static String sha256(Path file) throws AppException {
        MessageDigest digest = newDigest();
        byte[] buffer = new byte[8192];

        try (InputStream in = Files.newInputStream(file)) {
            for (int read = in.read(buffer); read != -1; read = in.read(buffer)) {
                digest.update(buffer, 0, read);
            }
        } catch (IOException exception) {
            throw new AppException(
                    "Die Prüfsumme der Datei konnte nicht berechnet werden.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    exception
            );
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            // Jede Java-Laufzeit muss SHA-256 anbieten.
            throw new IllegalStateException(exception);
        }
    }
}
