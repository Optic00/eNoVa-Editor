package de.muenchen.enovaeditor.xml;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.List;

/** Ergänzt die Schriftgutobjekte einer Antwort um weitere Dokumente. */
public class SchriftgutobjekteWriter {

    private static final String XJUSTIZ = "http://www.xjustiz.de";
    private static final String PREFIX = "tns:";

    /**
     * Ein Dokument mit genau einer Datei (Bestandteil 001 Original).
     *
     * @param id            UUID des Dokuments
     * @param documentClass Code der Dokumentklasse
     * @param documentType  Code des Dokumenttyps
     * @param fileName      Dateiname
     */
    public record DocumentEntry(String id, String documentClass, String documentType, String fileName) {
    }

    /**
     * Hängt die Dokumente hinter die vorhandenen an und nummeriert sie fortlaufend.
     * Fehlen die Schriftgutobjekte, werden sie an ihrer Schemaposition vor den Fachdaten angelegt.
     */
    public void append(Document answer, List<DocumentEntry> entries) {

        if (entries.isEmpty()) {
            return;
        }

        Element root = answer.getDocumentElement();
        Element schriftgutobjekte = child(root, "schriftgutobjekte");

        if (schriftgutobjekte == null) {
            schriftgutobjekte = element(answer, "schriftgutobjekte");
            root.insertBefore(schriftgutobjekte, child(root, "fachdaten"));
        }

        int number = answer.getElementsByTagNameNS(XJUSTIZ, "nummerImUebergeordnetenContainer").getLength();

        for (DocumentEntry entry : entries) {
            number++;

            Element identifikation = element(answer, "identifikation");
            identifikation.appendChild(text(answer, "id", entry.id()));
            identifikation.appendChild(text(answer, "nummerImUebergeordnetenContainer", String.valueOf(number)));

            Element datei = element(answer, "datei");
            datei.appendChild(text(answer, "dateiname", entry.fileName()));
            datei.appendChild(code(answer, "bestandteil", "2.5", "001"));

            Element fachdaten = element(answer, "xjustiz.fachspezifischeDaten");
            fachdaten.appendChild(code(answer, "dokumentklasse", "1.3", entry.documentClass()));
            fachdaten.appendChild(code(answer, "dokumententyp", "4.1", entry.documentType()));
            fachdaten.appendChild(datei);

            Element dokument = element(answer, "dokument");
            dokument.appendChild(identifikation);
            dokument.appendChild(fachdaten);

            schriftgutobjekte.appendChild(dokument);
        }
    }

    private static Element child(Element parent, String localName) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element
                    && XJUSTIZ.equals(element.getNamespaceURI())
                    && localName.equals(element.getLocalName())) {
                return element;
            }
        }

        return null;
    }

    private static Element element(Document document, String localName) {
        return document.createElementNS(XJUSTIZ, PREFIX + localName);
    }

    private static Element text(Document document, String localName, String value) {
        Element element = element(document, localName);
        element.setTextContent(value);
        return element;
    }

    // Codes stehen wie in schriftgutobjekte.xml ohne Namensraum im Element <code>.
    private static Element code(Document document, String localName, String listVersion, String value) {
        Element element = element(document, localName);
        element.setAttribute("listVersionID", listVersion);
        Element code = document.createElementNS(null, "code");
        code.setTextContent(value);
        element.appendChild(code);
        return element;
    }
}
