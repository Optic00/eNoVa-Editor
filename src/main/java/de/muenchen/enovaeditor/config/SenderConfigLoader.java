package de.muenchen.enovaeditor.config;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;
import de.muenchen.enovaeditor.xml.XJustizText;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.file.Path;
import java.util.List;

public class SenderConfigLoader {

    private static final String CONFIG_FILE = "sender-config.xml";

    // Eintrag der ausgelieferten Datei, solange die Behörde ihren Namen noch nicht hinterlegt hat.
    private static final String PLACEHOLDER = "Behördenname in sender-config.xml eintragen";

    private final XmlLoader xmlLoader = new XmlLoader();

    // Ohne Angabe (null) gilt das Programmverzeichnis aus ApplicationPaths.
    private final Path applicationDirectory;

    public SenderConfigLoader() {
        this(null);
    }

    public SenderConfigLoader(Path applicationDirectory) {
        this.applicationDirectory = applicationDirectory;
    }

    /** Der Name, wie er in der Antwort steht: ohne überflüssige Leerzeichen und Zeilenumbrüche. */
    public String loadSenderName() throws AppException {

        Path configFile = ApplicationFileUtil.resolveReadableFile(applicationDirectory, CONFIG_FILE);

        Document document = xmlLoader.load(configFile.toFile());

        Node nameNode = document.getDocumentElement().getElementsByTagName("name").item(0);

        if (nameNode == null) {
            throw new AppException(
                    "In \"" + CONFIG_FILE + "\" fehlt das Element <name>.",
                    List.of(
                            new ErrorDetail("Datei", configFile.toString()),
                            new ErrorDetail("Element", "name")
                    )
            );
        }

        String senderName = nameNode.getTextContent();

        if (senderName == null || senderName.isBlank()) {
            throw new AppException(
                    "In \"" + CONFIG_FILE + "\" ist das Element <name> leer.",
                    List.of(
                            new ErrorDetail("Datei", configFile.toString()),
                            new ErrorDetail("Element", "name")
                    )
            );
        }

        return XJustizText.normalize(senderName.strip().replaceAll("\\s+", " "));
    }

    /** Verhindert eine Antwort, deren Absender der ausgelieferte Platzhalter ist oder die XJustiz nicht zulässt. */
    public void requireConfiguredSender() throws AppException {
        String senderName = loadSenderName();

        XJustizText.requireValid(
                senderName,
                XJustizText.Type.D,
                "Der Name der Behörde in \"" + CONFIG_FILE + "\" enthält ein Zeichen, das XJustiz nicht zulässt.",
                new ErrorDetail("Datei",
                        ApplicationFileUtil.resolveReadableFile(applicationDirectory, CONFIG_FILE).toString()),
                new ErrorDetail("Name", senderName)
        );

        if (PLACEHOLDER.equals(senderName)) {
            throw new AppException(
                    "Der Name der Behörde ist noch nicht eingetragen. Tragen Sie ihn in \"" + CONFIG_FILE
                            + "\" ein, bevor Sie eine Antwort erzeugen.",
                    List.of(new ErrorDetail(
                            "Datei",
                            ApplicationFileUtil.resolveReadableFile(applicationDirectory, CONFIG_FILE).toString()
                    ))
            );
        }
    }

}
