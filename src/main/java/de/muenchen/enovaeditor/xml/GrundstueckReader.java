package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.xpath.XPathExpressionException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Liest die betroffenen Grundstücke (Beschreibungen des betroffenen Rechts) einer Nachricht und beschreibt sie
 * in einer Zeile, so dass eine Sachbearbeitung sie in einem Hinweis wiedererkennt.
 * <p>
 * Die Nummer eines Grundstücks ist seine Position in der Nachricht, ab 1. XJustiz kennt keinen eigenen Schlüssel
 * dafür; {@code buchungsstelle/lfdNummer} ist optional und muss nicht eindeutig sein.
 */
public class GrundstueckReader {

    private static final String XPATH =
            "/tns:nachricht.enova.entscheidung.2900003/tns:fachdaten/tns:beschreibungDesBetroffenenRechts";

    private static final String FLURSTUECKE_XPATH = ".//tns:identifikationFlurstueck";

    private static final String WEG_EINHEIT_XPATH =
            "tns:buchungsstelle/tns:auswahl_buchungsstelle/tns:wegEinheit";

    private static final Map<String, String> BUCHUNGSSTELLEN_ARTEN = Map.of(
            "grundstueck", "Grundstück",
            "erbbaurecht", "Erbbaurecht",
            "nutzungsrecht", "Nutzungsrecht",
            "wegEinheit", "Wohnungs- oder Teileigentum",
            "miteigentumP3GBO", "Miteigentumsanteil nach § 3 GBO"
    );

    private final XPathReader xpathReader = new XPathReader();

    /** Die Beschreibungen in der Reihenfolge der Nachricht. */
    public List<String> describe(Document document) throws AppException {
        String current = XPATH;

        try {
            List<String> descriptions = new ArrayList<>();

            for (Node beschreibung : xpathReader.findNodes(document, XPATH)) {
                current = FLURSTUECKE_XPATH;
                descriptions.add(describe(beschreibung));
            }

            return descriptions;
        } catch (XPathExpressionException exception) {
            throw new AppException(
                    "Die betroffenen Grundstücke konnten nicht aus der Nachricht gelesen werden.",
                    List.of(new ErrorDetail("XPath-Ausdruck", current)),
                    exception
            );
        }
    }

    private String describe(Node beschreibung) throws XPathExpressionException {
        List<String> parts = new ArrayList<>();

        String address = join(" ",
                value(beschreibung, "tns:anschrift/tns:strasse"),
                value(beschreibung, "tns:anschrift/tns:hausnummer"));
        String place = join(" ",
                value(beschreibung, "tns:anschrift/tns:postleitzahl"),
                value(beschreibung, "tns:anschrift/tns:ort"));
        String fullAddress = join(", ", address, place);

        if (!fullAddress.isEmpty()) {
            parts.add(fullAddress);
        }

        for (Node flurstueck : xpathReader.findNodes(beschreibung, FLURSTUECKE_XPATH)) {
            parts.add(describeFlurstueck(flurstueck));
        }

        // Alle Wohnungen eines Hauses teilen sich Anschrift und Flurstück; unterscheidbar macht sie erst die Einheit.
        if (parts.isEmpty() || !xpathReader.findNodes(beschreibung, WEG_EINHEIT_XPATH).isEmpty()) {
            parts.add(describeBuchungsstelle(beschreibung));
        }

        return String.join("; ", parts);
    }

    // Rechte ohne Anschrift und Flurstück (Erbbaurecht ...) und Wohnungseigentum werden über Art und lfd. Nummer benannt.
    private String describeBuchungsstelle(Node beschreibung) throws XPathExpressionException {
        List<String> parts = new ArrayList<>();
        String art = value(beschreibung, "local-name(tns:buchungsstelle/tns:auswahl_buchungsstelle/*)");

        if (!art.isEmpty()) {
            parts.add(BUCHUNGSSTELLEN_ARTEN.getOrDefault(art, art));
        }

        for (Node sondereigentum : xpathReader.findNodes(beschreibung, WEG_EINHEIT_XPATH + "/tns:sondereigentum")) {
            String nummer = value(sondereigentum, "tns:nummer");
            String einheit = join(" ", value(sondereigentum, "tns:bezeichnung"), nummer.isEmpty() ? "" : "Nr. " + nummer);

            if (!einheit.isEmpty()) {
                parts.add(einheit);
            }
        }

        addLabeled(parts, "lfd. Nr.", value(beschreibung, "tns:buchungsstelle/tns:lfdNummer"));

        String blatt = join(" Blatt ",
                value(beschreibung, "tns:bundeslandfremdesGrundbuchblatt/tns:grundbuchbezirk"),
                value(beschreibung, "tns:bundeslandfremdesGrundbuchblatt/tns:grundbuchblatt"));
        addLabeled(parts, "Grundbuch", blatt);

        return parts.isEmpty() ? "ohne nähere Angaben" : String.join(", ", parts);
    }

    private String describeFlurstueck(Node flurstueck) throws XPathExpressionException {
        String zaehler = value(flurstueck, "tns:flurstuecksnummer/tns:zaehler");
        String nenner = value(flurstueck, "tns:flurstuecksnummer/tns:nenner");
        String nummer = nenner.isEmpty() ? zaehler : zaehler + "/" + nenner;

        List<String> parts = new ArrayList<>();
        addLabeled(parts, "Gemarkung", value(flurstueck, "tns:gemarkungsschluessel"));
        addLabeled(parts, "Flur", value(flurstueck, "tns:flurnummer"));
        addLabeled(parts, "Flurstück", nummer);

        return String.join(", ", parts);
    }

    private String value(Node context, String xpath) throws XPathExpressionException {
        return xpathReader.readValue(context, xpath).strip();
    }

    private static void addLabeled(List<String> parts, String label, String value) {
        if (!value.isEmpty()) {
            parts.add(label + " " + value);
        }
    }

    private static String join(String separator, String first, String second) {
        if (first.isEmpty()) {
            return second;
        }

        return second.isEmpty() ? first : first + separator + second;
    }
}
