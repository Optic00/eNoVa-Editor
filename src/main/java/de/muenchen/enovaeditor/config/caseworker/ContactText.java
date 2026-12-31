package de.muenchen.enovaeditor.config.caseworker;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.xml.XJustizText;
import de.muenchen.enovaeditor.xml.XJustizText.Type;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/** Prüft die Texte eines Kontakts auf Zeichen, die das XJustiz-Schema in dem jeweiligen Feld nicht zulässt. */
final class ContactText {

    // Datentypen laut Grunddatensatz 3.6; jedes andere Textfeld eines Beteiligten hat den Datentyp C.
    private static final Set<String> PERSON_NAMES = Set.of(
            "vorname", "rufname", "namensvorsatz", "nachname", "geburtsname", "vorname.alt", "nachname.alt",
            "namenszusatz", "geburtsnamensvorsatz", "weitererName", "geburtsname.mutter", "geburtsname.vater",
            "nachname.mutter", "nachname.vater", "vorname.mutter", "vorname.vater", "herausgeber");
    private static final Set<String> OTHER_NAMES = Set.of(
            "strasse", "hausnummer", "ort", "ortsteil", "bundesland.freitext", "zusatzinformation");
    private static final Set<String> ORGANISATION_NAMES = Set.of(
            "bezeichnung.aktuell", "bezeichnung.alt", "kurzbezeichnung", "sonstige", "bank", "kontoinhaber",
            "karteninhaber", "kreditkartenunternehmen", "verwendeteFirma", "wohnungsgeber");
    // Datentyp E: lässt mehr zu als D und kommt in Kontaktdaten einer Behörde nicht vor.
    private static final Set<String> UNCHECKED = Set.of(
            "registerbehoerde", "registerbezeichnung", "sterbestandesamtName");

    private static final Map<String, String> LABELS = Map.of(
            "vorname", "Vorname",
            "nachname", "Nachname",
            "titel", "Titel",
            "anschriftenzusatz", "Anschriftenzusatz",
            "strasse", "Straße",
            "hausnummer", "Hausnummer",
            "postleitzahl", "Postleitzahl",
            "ort", "Ort",
            "verbindung", "Verbindung",
            "bezeichnung.aktuell", "Bezeichnung"
    );

    private ContactText() {
    }

    /** @param context weitere Details, die im Fehler vor dem Feld stehen */
    static void requireValid(Element element, ErrorDetail... context) throws AppException {
        boolean leaf = true;

        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element childElement) {
                leaf = false;
                requireValid(childElement, context);
            }
        }

        String field = element.getLocalName() == null ? element.getNodeName() : element.getLocalName();

        if (!leaf || UNCHECKED.contains(field)) {
            return;
        }

        ErrorDetail[] details = Arrays.copyOf(context, context.length + 1);
        details[context.length] = new ErrorDetail("Feld", LABELS.getOrDefault(field, field));

        XJustizText.requireValid(element.getTextContent(), type(field),
                "Die Kontaktdaten enthalten ein Zeichen, das XJustiz nicht zulässt.", details);
    }

    private static Type type(String field) {
        if (PERSON_NAMES.contains(field)) {
            return Type.A;
        }

        if (OTHER_NAMES.contains(field)) {
            return Type.B;
        }

        return ORGANISATION_NAMES.contains(field) ? Type.D : Type.C;
    }
}
