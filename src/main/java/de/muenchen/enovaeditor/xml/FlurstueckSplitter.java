package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.xpath.XPathExpressionException;
import java.util.ArrayList;
import java.util.List;

public class FlurstueckSplitter {

    private final XPathReader xPathReader = new XPathReader();

    private static final String FLURSTUECKE_IM_DOKUMENT_XPATH =
            "/tns:nachricht.enova.entscheidung.2900003"
                    + "/tns:fachdaten"
                    + "/tns:beschreibungDesBetroffenenRechts"
                    + "/tns:buchungsstelle"
                    + "/tns:auswahl_buchungsstelle"
                    + "/tns:grundstueck"
                    + "/tns:flurstuecke";

    private static final String FLURSTUECKE_IN_BESCHREIBUNG_XPATH =
            "tns:buchungsstelle"
                    + "/tns:auswahl_buchungsstelle"
                    + "/tns:grundstueck"
                    + "/tns:flurstuecke";

    private static final String BETROFFENES_RECHT_ANCESTOR_XPATH = "ancestor::tns:beschreibungDesBetroffenenRechts";

    private static final String BESCHREIBUNGEN_XPATH = "tns:beschreibungDesBetroffenenRechts";

    // Beschreibungen ohne Grundstück mit Flurstücken (z. B. Erbbaurecht, Nutzungsrecht, WEG-Einheit, Miteigentum).
    // Sie werden nicht nach Flurstücken aufgeteilt, auch wenn sie selbst Flurstücke enthalten (z. B. WEG-Einheit).
    private static final String WEITERE_BESCHREIBUNGEN_XPATH =
            "/tns:nachricht.enova.entscheidung.2900003"
                    + "/tns:fachdaten"
                    + "/tns:beschreibungDesBetroffenenRechts"
                    + "[not(" + FLURSTUECKE_IN_BESCHREIBUNG_XPATH + ")]";

    public int countFlurstuecke(Document document) throws AppException {
        return findFlurstuecke(document).size();
    }

    /**
     * Zählt die Beschreibungen des betroffenen Rechts, die nicht nach Flurstücken aufgeteilt werden.
     * Sie werden beim Aufteilen gemeinsam in eine zusätzliche Teildatei übernommen.
     */
    public int countWeitereBeschreibungen(Document document) throws AppException {
        return findWeitereBeschreibungen(document).size();
    }

    /**
     * Teilt die Nachricht auf: je Flurstück ein Dokument. Enthält die Nachricht weitere
     * Beschreibungen, die nicht nach Flurstücken aufgeteilt werden, folgt als letztes Dokument eines mit genau diesen
     * Beschreibungen, damit beim Aufteilen keine Angaben verloren gehen.
     */
    public List<Document> split(Document document) throws AppException {
        List<Node> flurstuecke = findFlurstuecke(document);
        List<Document> documents = new ArrayList<>();

        for (int i = 0; i < flurstuecke.size(); i++) {
            Document copy = (Document) document.cloneNode(true);
            retainOnlyFlurstueck(copy, i);
            documents.add(copy);
        }

        if (!findWeitereBeschreibungen(document).isEmpty()) {
            Document copy = (Document) document.cloneNode(true);
            retainOnlyWeitereBeschreibungen(copy);
            documents.add(copy);
        }
        return documents;
    }

    private void retainOnlyWeitereBeschreibungen(Document copy) throws AppException {
        List<Node> beschreibungenOhneFlurstueck = findWeitereBeschreibungen(copy);
        Node fachdaten = beschreibungenOhneFlurstueck.getFirst().getParentNode();

        for (Node beschreibung : findBeschreibungen(fachdaten)) {
            if (!beschreibungenOhneFlurstueck.contains(beschreibung)) {
                fachdaten.removeChild(beschreibung);
            }
        }
    }

    private void retainOnlyFlurstueck(Document copy, int index) throws AppException {
        List<Node> flurstuecke = findFlurstuecke(copy);
        Node selectedFlurstueck = flurstuecke.get(index);
        Node beschreibungDesBetroffenenRechts = findBeschreibungDesBetroffenenRechts(selectedFlurstueck);
        Node fachdaten = beschreibungDesBetroffenenRechts.getParentNode();
        List<Node> beschreibungen = findBeschreibungen(fachdaten);

        for (Node beschreibung : beschreibungen) {
            if (beschreibung != beschreibungDesBetroffenenRechts) {
                fachdaten.removeChild(beschreibung);
            }
        }

        List<Node> flurstueckeInBeschreibung = findFlurstueckeInBeschreibung(beschreibungDesBetroffenenRechts);

        for (Node flurstueck : flurstueckeInBeschreibung) {
            if (flurstueck != selectedFlurstueck) {
                flurstueck.getParentNode().removeChild(flurstueck);
            }
        }
    }

    private Node findBeschreibungDesBetroffenenRechts(Node flurstueck) throws AppException {
        try {
            List<Node> beschreibungen = xPathReader.findNodes(flurstueck, BETROFFENES_RECHT_ANCESTOR_XPATH);
            if (beschreibungen.size() != 1) {
                throw new AppException(
                        "Für das Flurstück wurde nicht genau eine Beschreibung des betroffenen Rechts gefunden.",
                        List.of(new ErrorDetail(
                                "Anzahl gefundener Beschreibungen",
                                String.valueOf(beschreibungen.size())
                        ))
                );
            }
            return beschreibungen.getFirst();
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Beschreibung des betroffenen Rechts konnte nicht ermittelt werden.",
                    List.of(new ErrorDetail(
                            "XPath-Ausdruck",
                            BETROFFENES_RECHT_ANCESTOR_XPATH
                    )),
                    e
            );
        }
    }

    private List<Node> findBeschreibungen(Node fachdaten) throws AppException {
        try {
            return xPathReader.findNodes(fachdaten, BESCHREIBUNGEN_XPATH);
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Beschreibungen des betroffenen Rechts konnten nicht gelesen werden.",
                    List.of(new ErrorDetail("XPath-Ausdruck", BESCHREIBUNGEN_XPATH)),
                    e
            );
        }
    }

    private List<Node> findFlurstuecke(Document document) throws AppException {
        try {
            return xPathReader.findNodes(document, FLURSTUECKE_IM_DOKUMENT_XPATH);
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Flurstücke konnten nicht aus der Nachricht gelesen werden.",
                    List.of(new ErrorDetail("XPath-Ausdruck", FLURSTUECKE_IM_DOKUMENT_XPATH)),
                    e
            );
        }
    }

    private List<Node> findWeitereBeschreibungen(Document document) throws AppException {
        try {
            return xPathReader.findNodes(document, WEITERE_BESCHREIBUNGEN_XPATH);
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Beschreibungen des betroffenen Rechts konnten nicht gelesen werden.",
                    List.of(new ErrorDetail("XPath-Ausdruck", WEITERE_BESCHREIBUNGEN_XPATH)),
                    e
            );
        }
    }

    private List<Node> findFlurstueckeInBeschreibung(Node beschreibung) throws AppException {
        try {
            return xPathReader.findNodes(beschreibung, FLURSTUECKE_IN_BESCHREIBUNG_XPATH);
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Flurstücke konnten nicht aus der Nachricht gelesen werden.",
                    List.of(new ErrorDetail("XPath-Ausdruck", FLURSTUECKE_IN_BESCHREIBUNG_XPATH)),
                    e
            );
        }
    }
}
