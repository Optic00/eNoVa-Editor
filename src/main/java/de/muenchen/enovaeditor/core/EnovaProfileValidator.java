package de.muenchen.enovaeditor.core;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Prüft Regeln, die das XJustiz-Schema nicht abdeckt, die eine eNoVA-Nachricht aber erfüllen muss:
 * Urkundendaten sind vorhanden, Rollen- und Beteiligtennummern sind eindeutig, und jede Referenz auf
 * eine Rollennummer zeigt auf eine vorhandene Rolle.
 * <p>
 * Bei doppelten Rollennummern sind auch die Adressaten der Sachentscheidungen nicht eindeutig,
 * denn die Antwort verweist über die Rollennummer auf sie.
 */
public final class EnovaProfileValidator implements MessageValidator {

    /** Die Nachricht enthält keine Urkundendaten. */
    public static final String DOCUMENT_MISSING = "DOCUMENT_MISSING";
    /** Eine Rollennummer ist mehrfach vergeben. */
    public static final String ROLE_NUMBER_DUPLICATE = "ROLE_NUMBER_DUPLICATE";
    /** Eine Beteiligtennummer ist mehrfach vergeben. */
    public static final String PARTICIPANT_NUMBER_DUPLICATE = "PARTICIPANT_NUMBER_DUPLICATE";
    /** Eine Referenz zeigt auf eine Rollennummer, die es nicht gibt. */
    public static final String ROLE_REFERENCE_UNKNOWN = "ROLE_REFERENCE_UNKNOWN";

    private static final String XJUSTIZ = "http://www.xjustiz.de";

    /**
     * Name dieser Prüfung im Ergebnis. Ohne {@code @Override}, damit die Klasse auch ohne
     * {@code MessageValidator#name()} übersetzbar bleibt; mit ihr wird die Prüfung als „profile“ ausgewiesen.
     */
    public String name() {
        return "profile";
    }

    @Override
    public List<ValidationFinding> validate(Document document, MessageKind kind) {
        List<ValidationFinding> findings = new ArrayList<>();

        if (elements(document, "datenDerUrkunde").isEmpty()) {
            findings.add(ValidationFinding.coded(DOCUMENT_MISSING,
                    "Die Nachricht enthält keine Urkundendaten (datenDerUrkunde)."));
        }

        List<String> roleNumbers = numbers(document, "rollennummer", "rolle");

        for (String duplicate : duplicates(roleNumbers)) {
            findings.add(ValidationFinding.coded(ROLE_NUMBER_DUPLICATE,
                    "Die Rollennummer " + duplicate + " ist mehrfach vergeben; "
                            + "Verweise auf diese Rolle sind nicht eindeutig."));
        }

        for (String duplicate : duplicates(numbers(document, "beteiligtennummer", "beteiligter"))) {
            findings.add(ValidationFinding.coded(PARTICIPANT_NUMBER_DUPLICATE,
                    "Die Beteiligtennummer " + duplicate + " ist mehrfach vergeben."));
        }

        Set<String> unknown = new LinkedHashSet<>();

        // Der Typ einer Referenz enthält selbst ein Element ref.rollennummer; gezählt wird nur das innerste.
        for (Element reference : elements(document, "ref.rollennummer")) {
            if (!hasChildElements(reference)) {
                String value = reference.getTextContent().strip();

                if (!roleNumbers.contains(value)) {
                    unknown.add(value);
                }
            }
        }

        for (String value : unknown) {
            findings.add(ValidationFinding.coded(ROLE_REFERENCE_UNKNOWN,
                    "Die Nachricht verweist auf die Rollennummer " + value + ", die es nicht gibt."));
        }

        return findings;
    }

    private static List<String> numbers(Document document, String name, String parentName) {
        List<String> numbers = new ArrayList<>();

        for (Element element : elements(document, name)) {
            Node parent = element.getParentNode();

            if (parent != null && parentName.equals(parent.getLocalName()) && XJUSTIZ.equals(parent.getNamespaceURI())) {
                numbers.add(element.getTextContent().strip());
            }
        }

        return numbers;
    }

    private static Set<String> duplicates(List<String> values) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        values.forEach(value -> counts.merge(value, 1, Integer::sum));

        Set<String> duplicates = new LinkedHashSet<>();
        counts.forEach((value, count) -> {
            if (count > 1) {
                duplicates.add(value);
            }
        });

        return duplicates;
    }

    private static List<Element> elements(Document document, String localName) {
        NodeList nodes = document.getElementsByTagNameNS(XJUSTIZ, localName);
        List<Element> elements = new ArrayList<>(nodes.getLength());

        for (int i = 0; i < nodes.getLength(); i++) {
            elements.add((Element) nodes.item(i));
        }

        return elements;
    }

    private static boolean hasChildElements(Element element) {
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                return true;
            }
        }

        return false;
    }
}
