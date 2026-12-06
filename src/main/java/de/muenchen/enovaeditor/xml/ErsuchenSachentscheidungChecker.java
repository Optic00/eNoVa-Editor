package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.List;

public class ErsuchenSachentscheidungChecker {

    private static final String XJUSTIZ_NAMESPACE =
            "http://www.xjustiz.de";

    private static final String EXPECTED_ROOT =
            "nachricht.enova.entscheidung.2900003";

    private static final String SUPPORTED_XJUSTIZ_VERSION =
            "3.6.2";

    public void check(Document document) throws AppException {

        Element root = document.getDocumentElement();

        if (!XJUSTIZ_NAMESPACE.equals(root.getNamespaceURI())) {
            throw new AppException(
                    "Die ausgewählte Datei ist keine XJustiz-Nachricht.",
                    List.of()
            );
        }

        if (!EXPECTED_ROOT.equals(root.getLocalName())) {
            throw new AppException(
                    "Die ausgewählte Datei ist keine eNoVA-Nachricht 2900003.",
                    List.of()
            );
        }

        Element fachdaten =
                getDirectChild(root, "fachdaten");

        if (fachdaten == null) {
            throw new AppException(
                    "Die Nachricht enthält keine eNoVA-Fachdaten.",
                    List.of()
            );
        }

        Element gegenstand =
                getDirectChild(
                        fachdaten,
                        "auswahl_GegenstandDerNachricht"
                );

        if (gegenstand == null) {
            throw new AppException(
                    "Die Nachricht enthält keinen Gegenstand der Nachricht.",
                    List.of()
            );
        }

        Element ersuchen =
                getDirectChild(
                        gegenstand,
                        "ersuchenSachentscheidung"
                );

        if (ersuchen == null) {
            throw new AppException(
                    "Die ausgewählte Nachricht ist kein Ersuchen um Sachentscheidung.",
                    List.of()
            );
        }

        // Laut Schema gibt es genau einen Gegenstand der Nachricht.
        int gegenstandCount = 0;
        for (Node node = fachdaten.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element
                    && XJUSTIZ_NAMESPACE.equals(element.getNamespaceURI())
                    && "auswahl_GegenstandDerNachricht".equals(element.getLocalName())) {
                gegenstandCount++;
            }
        }

        if (gegenstandCount != 1) {
            throw new AppException(
                    "Die Nachricht enthält mehr als einen Gegenstand der Nachricht. "
                            + "Solche Nachrichten sind nicht schemakonform und werden nicht unterstützt.",
                    List.of(new ErrorDetail("Anzahl", String.valueOf(gegenstandCount)))
            );
        }

        // Ein Ersuchen enthält keine Sachentscheidung, auch nicht an anderer Stelle der Fachdaten.
        if (fachdaten.getElementsByTagNameNS(XJUSTIZ_NAMESPACE, "sachentscheidung").getLength() > 0) {
            throw new AppException(
                    "Die Nachricht enthält neben den Ersuchen um Sachentscheidung bereits eine Sachentscheidung. "
                            + "Solche Nachrichten sind nicht schemakonform und werden nicht unterstützt.",
                    List.of()
            );
        }

        // Laut Schema enthält der Gegenstand der Nachricht entweder Ersuchen oder Sachentscheidungen.
        // Eine Nachricht, die neben den Ersuchen weitere Inhalte (z. B. eine Sachentscheidung) enthält,
        // wird abgelehnt, damit solche Inhalte nicht unbemerkt in die Antwort gelangen.
        for (Node node = gegenstand.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element
                    && !(XJUSTIZ_NAMESPACE.equals(element.getNamespaceURI())
                    && "ersuchenSachentscheidung".equals(element.getLocalName()))) {
                throw new AppException(
                        "Die Nachricht enthält neben den Ersuchen um Sachentscheidung weitere Angaben im "
                                + "Gegenstand der Nachricht. Solche Nachrichten sind nicht schemakonform und "
                                + "werden nicht unterstützt.",
                        List.of(new ErrorDetail("Unerwartetes Element", element.getLocalName()))
                );
            }
        }

        Element nachrichtenkopf =
                getDirectChild(root, "nachrichtenkopf");

        String xjustizVersion = nachrichtenkopf == null
                ? ""
                : nachrichtenkopf.getAttribute("xjustizVersion");

        if (xjustizVersion.isBlank()) {
            throw new AppException(
                    "Die Nachricht enthält keine Angabe zur XJustiz-Version. Der eNoVA-Editor unterstützt derzeit nur Version %s."
                            .formatted(SUPPORTED_XJUSTIZ_VERSION),
                    List.of()
            );
        }

        if (!SUPPORTED_XJUSTIZ_VERSION.equals(xjustizVersion)) {
            throw new AppException(
                    "Die Nachricht verwendet XJustiz-Version „%s“. Der eNoVA-Editor unterstützt derzeit nur Version %s."
                            .formatted(xjustizVersion, SUPPORTED_XJUSTIZ_VERSION),
                    List.of()
            );
        }
    }

    private Element getDirectChild(
            Element parent,
            String localName
    ) {

        for (Node node = parent.getFirstChild();
             node != null;
             node = node.getNextSibling()) {

            if (node instanceof Element element
                    && XJUSTIZ_NAMESPACE.equals(element.getNamespaceURI())
                    && localName.equals(element.getLocalName())) {

                return element;
            }
        }

        return null;
    }
}
