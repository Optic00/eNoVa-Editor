package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ErsuchenSachentscheidungCheckerTest {

    private static final File INPUT = new File(
            "demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml"
    );

    private final XmlLoader xmlLoader = new XmlLoader();
    private final XPathReader xpathReader = new XPathReader();
    private final ErsuchenSachentscheidungChecker checker = new ErsuchenSachentscheidungChecker();

    @Test
    void acceptsRequestWithOnlyErsuchen() throws Exception {
        Document input = xmlLoader.load(INPUT);

        assertDoesNotThrow(() -> checker.check(input));
    }

    @Test
    void rejectsRequestThatAlsoContainsDecision() throws Exception {
        Document input = xmlLoader.load(INPUT);
        Element decision = input.createElementNS("http://www.xjustiz.de", "tns:sachentscheidung");
        xpathReader.findNodes(input, "//tns:fachdaten/tns:auswahl_GegenstandDerNachricht")
                .getFirst().appendChild(decision);

        assertThrows(AppException.class, () -> checker.check(input));
    }

    @Test
    void rejectsDecisionOutsideOfSubject() throws Exception {
        Document input = xmlLoader.load(INPUT);
        Element decision = input.createElementNS("http://www.xjustiz.de", "tns:sachentscheidung");
        xpathReader.findNodes(input, "//tns:fachdaten").getFirst().appendChild(decision);

        assertThrows(AppException.class, () -> checker.check(input));
    }

    @Test
    void rejectsSecondSubject() throws Exception {
        Document input = xmlLoader.load(INPUT);
        Node subject = xpathReader.findNodes(input, "//tns:fachdaten/tns:auswahl_GegenstandDerNachricht").getFirst();
        subject.getParentNode().appendChild(subject.cloneNode(true));

        assertThrows(AppException.class, () -> checker.check(input));
    }
}
