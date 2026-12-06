package de.muenchen.enovaeditor.xml;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FlurstueckSplitterTest {

    private static final File MIXED_INPUT = new File("demo-output/xjustiz_nachricht-Test2.xml");
    private static final File FLURSTUECK_ONLY_INPUT = new File(
            "demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml"
    );
    private static final String BESCHREIBUNGEN_XPATH =
            "/tns:nachricht.enova.entscheidung.2900003/tns:fachdaten/tns:beschreibungDesBetroffenenRechts";

    private final XmlLoader xmlLoader = new XmlLoader();
    private final XPathReader xpathReader = new XPathReader();
    private final FlurstueckSplitter splitter = new FlurstueckSplitter();

    @Test
    void keepsDescriptionsWithoutFlurstueckInAdditionalDocument() throws Exception {
        Document input = xmlLoader.load(MIXED_INPUT);

        assertEquals(3, splitter.countFlurstuecke(input));
        assertEquals(5, splitter.countWeitereBeschreibungen(input));

        List<Document> documents = splitter.split(input);

        assertEquals(4, documents.size());
        for (Document document : documents) {
            new ErsuchenSachentscheidungChecker().check(document);
        }
        for (Document document : documents.subList(0, 3)) {
            assertEquals(1, splitter.countFlurstuecke(document));
            assertEquals(1, xpathReader.findNodes(document, BESCHREIBUNGEN_XPATH).size());
        }

        Document weitereRechte = documents.getLast();
        assertEquals(0, splitter.countFlurstuecke(weitereRechte));
        assertEquals(
                serialized(beschreibungenOhneFlurstueck(input)),
                serialized(xpathReader.findNodes(weitereRechte, BESCHREIBUNGEN_XPATH))
        );
    }

    @Test
    void createsNoAdditionalDocumentWhenAllDescriptionsHaveFlurstuecke() throws Exception {
        Document input = xmlLoader.load(FLURSTUECK_ONLY_INPUT);

        assertEquals(0, splitter.countWeitereBeschreibungen(input));
        assertEquals(splitter.countFlurstuecke(input), splitter.split(input).size());
    }

    private List<Node> beschreibungenOhneFlurstueck(Document document) throws Exception {
        return xpathReader.findNodes(document, BESCHREIBUNGEN_XPATH + "[not(.//tns:flurstuecke)]");
    }

    private List<String> serialized(List<Node> nodes) {
        List<String> result = new ArrayList<>();
        for (Node node : nodes) {
            result.add(node.getTextContent().replaceAll("\\s+", " ").trim());
        }
        return result;
    }
}
