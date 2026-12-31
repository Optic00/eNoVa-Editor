package de.muenchen.enovaeditor.codelist;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CodelistConfig {
    private static final String CONFIG_FILE = "codelists.properties";

    // Die Version stammt aus der Nachricht und kann beliebig lang sein; ohne die Grenze und die possessiven
    // Quantoren (++) läuft der Ausdruck bei sehr langen Angaben in einen Stapelüberlauf.
    private static final int LONGEST_VERSION = 50;
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z]++(?:\\.[0-9A-Za-z]++)*+");
    private static final Pattern VERSIONED_FILE = Pattern.compile("(?<name>.+)-[0-9A-Za-z]+(\\.[0-9A-Za-z]+)*\\.xml");

    private final Properties properties = new Properties();
    private final Path configFile;
    private final Path applicationDirectory;

    public CodelistConfig() throws AppException {
        this(null);
    }

    // Ohne Angabe (null) gilt das Programmverzeichnis aus ApplicationPaths.
    public CodelistConfig(Path applicationDirectory) throws AppException {

        this.applicationDirectory = applicationDirectory != null
                ? applicationDirectory
                : ApplicationPaths.getApplicationDirectory();

        configFile = ApplicationFileUtil.requireReadableFile(
                this.applicationDirectory.resolve(CONFIG_FILE)
        );

        try (Reader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
            properties.load(reader);

        } catch (IOException exception) {
            throw new AppException(
                    "Die Konfigurationsdatei \"" + CONFIG_FILE + "\" konnte nicht gelesen werden.",
                    List.of(new ErrorDetail("Datei", configFile.toString())),
                    exception
            );
        } catch (IllegalArgumentException exception) {
            throw new AppException(
                    "Die Konfigurationsdatei \"" + CONFIG_FILE + "\" enthält einen ungültigen Eintrag.",
                    List.of(new ErrorDetail("Datei", configFile.toString())),
                    exception
            );
        }
    }

    public Path codelistFile(CodelistDefinition definition) {
        return applicationDirectory
                .resolve("codelists")
                .resolve(definition.file());
    }

    /**
     * Die Datei zur Version, die eine Nachricht mit {@code listVersionID} nennt, sofern sie mitgeliefert ist:
     * Zu {@code ENOVA.Sachentscheidung-1.1.xml} und Version 1.0 ist das {@code ENOVA.Sachentscheidung-1.0.xml}.
     */
    public Optional<Path> codelistFile(CodelistDefinition definition, String version) {
        Matcher configured = VERSIONED_FILE.matcher(definition.file());

        // Die Version stammt aus der Nachricht und darf nie auf eine Datei außerhalb des Ordners führen.
        if (version.length() > LONGEST_VERSION || !VERSION.matcher(version).matches() || !configured.matches()) {
            return Optional.empty();
        }

        Path file = applicationDirectory
                .resolve("codelists")
                .resolve(configured.group("name") + "-" + version + ".xml");

        return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
    }

    public CodelistDefinition get(String name) throws AppException {
        String fileName = getRequiredProperty(name, "file");

        try {
            Path.of(fileName);
        } catch (InvalidPathException exception) {
            throw new AppException(
                    "Der Dateipfad für die Codelist \"" + name + "\" ist ungültig.",
                    List.of(
                            new ErrorDetail("Datei", configFile.toString()),
                            new ErrorDetail("Codelist", name),
                            new ErrorDetail("Eintrag", "file"),
                            new ErrorDetail("Wert", fileName)
                    ),
                    exception
            );
        }

        return new CodelistDefinition(fileName, getRequiredProperty(name, "keyColumn"), getRequiredProperty(name, "valueColumn"), getRequiredProperty(name, "rowElement"), getRequiredProperty(name, "valueElement"), getRequiredProperty(name, "columnAttribute"), getRequiredProperty(name, "simpleValueElement"));
    }

    private String getRequiredProperty(String name, String property) throws AppException {

        String key = name + "." + property;
        String defaultKey = "default." + property;

        String value = properties.getProperty(key);

        if (value == null || value.isBlank()) {
            value = properties.getProperty(defaultKey);
        }

        if (value == null || value.isBlank()) {
            throw new AppException(
                    "In \"" + CONFIG_FILE
                            + "\" fehlt die Eigenschaft \""
                            + key
                            + "\" und es ist kein Standardwert \""
                            + defaultKey
                            + "\" definiert.",
                    List.of(
                            new ErrorDetail("Datei", configFile.toString()),
                            new ErrorDetail("Eintrag", key),
                            new ErrorDetail("Standard-Eintrag", defaultKey)
                    )
            );
        }

        return value.trim();
    }
}
