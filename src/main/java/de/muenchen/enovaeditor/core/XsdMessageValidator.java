package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;

import javax.xml.XMLConstants;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Prüft Nachrichten gegen ein XML-Schema, zum Beispiel {@code xjustiz_2900_dabag_3_3.xsd} aus dem XJustiz-Schemasatz.
 * <p>
 * Das Schema wird nicht mitgeliefert, sondern als Datei übergeben; eingebundene Schemadateien werden relativ dazu
 * gelesen. Andere Quellen, etwa aus dem Netz, werden nicht nachgeladen. Das Schema wird beim ersten Gebrauch
 * einmal eingelesen.
 */
public final class XsdMessageValidator implements MessageValidator {

    private static final String LOCALE_PROPERTY = "http://apache.org/xml/properties/locale";

    private final Path schemaFile;
    private volatile Schema schema;

    public XsdMessageValidator(Path schemaFile) {
        this.schemaFile = Objects.requireNonNull(schemaFile, "schemaFile").toAbsolutePath().normalize();
    }

    public Path schemaFile() {
        return schemaFile;
    }

    /** Liest das Schema schon jetzt ein, damit ein falscher Pfad vor der ersten Prüfung auffällt. */
    public void load() throws AppException {
        schema();
    }

    @Override
    public String name() {
        return "schema";
    }

    @Override
    public List<ValidationFinding> validate(Document document, MessageKind kind) throws AppException {
        Validator validator = schema().newValidator();
        List<ValidationFinding> findings = new ArrayList<>();

        setQuietly(validator, XMLConstants.ACCESS_EXTERNAL_DTD, "");
        setQuietly(validator, XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        setQuietly(validator, LOCALE_PROPERTY, Locale.GERMAN);

        validator.setErrorHandler(new ErrorHandler() {
            @Override
            public void warning(SAXParseException exception) {
                // Warnungen sind keine Befunde.
            }

            @Override
            public void error(SAXParseException exception) {
                findings.add(finding(exception));
            }

            @Override
            public void fatalError(SAXParseException exception) {
                findings.add(finding(exception));
            }
        });

        try {
            validator.validate(new DOMSource(document));
        } catch (SAXException exception) {
            // Ein schwerer Fehler ist schon als Befund erfasst; die Prüfung endet damit.
            if (findings.isEmpty()) {
                findings.add(new ValidationFinding(exception.getMessage()));
            }
        } catch (IOException exception) {
            throw new AppException(
                    "Die Nachricht konnte nicht gegen das Schema geprüft werden.",
                    List.of(new ErrorDetail("Schema", schemaFile.toString())),
                    exception
            );
        }

        return List.copyOf(findings);
    }

    private Schema schema() throws AppException {
        Schema loaded = schema;

        if (loaded != null) {
            return loaded;
        }

        synchronized (this) {
            if (schema == null) {
                schema = readSchema();
            }

            return schema;
        }
    }

    private Schema readSchema() throws AppException {

        if (!Files.isRegularFile(schemaFile)) {
            throw new AppException(
                    "Die Schemadatei wurde nicht gefunden.",
                    List.of(new ErrorDetail("Schema", schemaFile.toString()))
            );
        }

        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);

        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            // Eingebundene Schemadateien liegen neben dem Hauptschema; aus dem Netz wird nichts geladen.
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file");

            return factory.newSchema(schemaFile.toFile());
        } catch (SAXException exception) {
            throw new AppException(
                    "Die Schemadatei konnte nicht eingelesen werden.",
                    List.of(new ErrorDetail("Schema", schemaFile.toString())),
                    exception
            );
        }
    }

    private static ValidationFinding finding(SAXParseException exception) {
        return new ValidationFinding(
                exception.getMessage(),
                exception.getLineNumber() > 0 ? exception.getLineNumber() : null,
                exception.getColumnNumber() > 0 ? exception.getColumnNumber() : null
        );
    }

    private static void setQuietly(Validator validator, String property, Object value) {
        try {
            validator.setProperty(property, value);
        } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
            // Nicht jede Implementierung kennt jede Eigenschaft; die Prüfung bleibt dieselbe.
        }
    }
}
