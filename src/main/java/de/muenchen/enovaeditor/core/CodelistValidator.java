package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Prüft Codes einer Nachricht gegen die eingerichteten Codelisten (Genericode-Dateien im Ordner {@code codelists}).
 * <p>
 * Geprüft wird jedes Element mit dem Attribut {@code listVersionID}, dessen Codeliste eingerichtet ist:
 * Die Version muss vorhanden sein und der Code in dieser Version vorkommen. Zugeordnet wird über {@code listURI},
 * ohne dieses Attribut über den Elementnamen, der dem Kurznamen der Codeliste ohne Präfix entspricht
 * (zum Beispiel {@code rollenbezeichnung} für {@code gds.rollenbezeichnung}), sonst über den Namen des
 * Elternelements (zum Beispiel {@code artDesRechtsgeschaefts/art} für {@code enova.artdesrechtsgeschaefts}). Codes ohne eingerichtete Codeliste
 * werden nicht geprüft; das übernimmt gegebenenfalls das Schema.
 */
public final class CodelistValidator implements MessageValidator {

    /** Die angegebene Version der Codeliste ist nicht eingerichtet. */
    public static final String CODELIST_VERSION_UNKNOWN = "CODELIST_VERSION_UNKNOWN";
    /** Der Code kommt in der angegebenen Version der Codeliste nicht vor. */
    public static final String CODELIST_CODE_UNKNOWN = "CODELIST_CODE_UNKNOWN";

    // Kennung der Codeliste (CanonicalUri) -> Version -> Codes
    private final Map<String, Map<String, Set<String>>> codelists;

    private CodelistValidator(Map<String, Map<String, Set<String>>> codelists) {
        this.codelists = codelists;
    }

    /** Liest alle Genericode-Dateien ({@code *.xml}) im angegebenen Ordner. */
    public static CodelistValidator fromDirectory(Path directory) throws AppException {
        Map<String, Map<String, Set<String>>> codelists = new TreeMap<>();

        List<Path> files;
        try (Stream<Path> listing = Files.list(directory)) {
            files = listing.filter(file -> file.getFileName().toString().endsWith(".xml")).sorted().toList();
        } catch (IOException exception) {
            throw new AppException(
                    "Der Ordner mit den Codelisten konnte nicht gelesen werden.",
                    List.of(new ErrorDetail("Ordner", directory.toString())),
                    exception
            );
        }

        XmlLoader loader = new XmlLoader();

        for (Path file : files) {
            Document codelist = loader.load(file.toFile());
            String uri = text(codelist, "CanonicalUri");
            String version = text(codelist, "Version");

            if (uri == null || version == null) {
                throw new AppException(
                        "Eine Codeliste nennt keine Kennung (CanonicalUri) oder keine Version.",
                        List.of(new ErrorDetail("Datei", file.toString()))
                );
            }

            codelists.computeIfAbsent(uri, key -> new TreeMap<>())
                    .computeIfAbsent(version, key -> new LinkedHashSet<>())
                    .addAll(codes(codelist));
        }

        return new CodelistValidator(codelists);
    }

    /**
     * Name dieser Prüfung im Ergebnis. Ohne {@code @Override}, damit die Klasse auch ohne
     * {@code MessageValidator#name()} übersetzbar bleibt; mit ihr wird die Prüfung als „codelists“ ausgewiesen.
     */
    public String name() {
        return "codelists";
    }

    @Override
    public List<ValidationFinding> validate(Document document, MessageKind kind) {
        Set<ValidationFinding> findings = new LinkedHashSet<>();
        NodeList elements = document.getElementsByTagNameNS("*", "*");

        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element) elements.item(i);

            if (!element.hasAttribute("listVersionID")) {
                continue;
            }

            String uri = codelistUri(element);

            if (uri == null) {
                continue;
            }

            String shortName = uri.substring(uri.lastIndexOf(':') + 1);
            String version = element.getAttribute("listVersionID").strip();
            Map<String, Set<String>> versions = codelists.get(uri);
            Set<String> codes = versions.get(version);

            if (codes == null) {
                findings.add(ValidationFinding.coded(CODELIST_VERSION_UNKNOWN,
                        "Die Codeliste " + shortName + " ist nicht in Version " + version + " eingerichtet"
                                + " (eingerichtet: " + String.join(", ", versions.keySet()) + ")."));
                continue;
            }

            String code = childText(element, "code");

            if (code != null && !codes.contains(code)) {
                findings.add(ValidationFinding.coded(CODELIST_CODE_UNKNOWN,
                        "Der Code " + code + " kommt in der Codeliste " + shortName + " Version " + version
                                + " nicht vor (Element " + element.getLocalName() + ")."));
            }
        }

        return new ArrayList<>(findings);
    }

    private String codelistUri(Element element) {
        String listUri = element.getAttribute("listURI").strip();

        if (!listUri.isEmpty()) {
            return codelists.containsKey(listUri) ? listUri : null;
        }

        String uri = codelistNamed(element.getLocalName());

        // Allgemein benannte Codes wie artDesRechtsgeschaefts/art tragen den Namen der Codeliste am Elternelement.
        if (uri == null && element.getParentNode() instanceof Element parent) {
            uri = codelistNamed(parent.getLocalName());
        }

        return uri;
    }

    private String codelistNamed(String elementName) {
        String name = elementName.toLowerCase(Locale.ROOT);

        return codelists.keySet().stream()
                .filter(uri -> {
                    String shortName = uri.substring(uri.lastIndexOf(':') + 1);
                    return shortName.substring(shortName.indexOf('.') + 1).equals(name);
                })
                .findFirst()
                .orElse(null);
    }

    private static Set<String> codes(Document codelist) {
        Set<String> codes = new LinkedHashSet<>();
        NodeList values = codelist.getElementsByTagNameNS("*", "Value");

        for (int i = 0; i < values.getLength(); i++) {
            Element value = (Element) values.item(i);

            if ("code".equals(value.getAttribute("ColumnRef"))) {
                String code = childText(value, "SimpleValue");

                if (code != null) {
                    codes.add(code);
                }
            }
        }

        return codes;
    }

    private static String text(Document document, String localName) {
        NodeList nodes = document.getElementsByTagNameNS("*", localName);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent().strip();
    }

    private static String childText(Element parent, String localName) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE && localName.equals(child.getLocalName())) {
                return child.getTextContent().strip();
            }
        }

        return null;
    }
}
