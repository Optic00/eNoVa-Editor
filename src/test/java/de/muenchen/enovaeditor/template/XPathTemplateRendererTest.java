package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XPathTemplateRendererTest {

    private final XPathTemplateRenderer renderer = new XPathTemplateRenderer();

    private static final List<String> PLACEHOLDERS_AS_TEXT = List.of(
            "{{xpath:/list/secret}}",
            "{{xpath: siehe Anlage}}",
            "{{codelist:unbekannt xpath:1}}",
            "{{#each xpath://*}}",
            "{{/each}}",
            // Lief vor der Korrektur minutenlang.
            "{{xpath:count(//*[count(//*[count(//*[count(//*[count(//*)=0])=0])=0])=0])}}"
    );

    @Test
    void neverEvaluatesPlaceholdersFromTheMessage() throws Exception {
        for (String value : PLACEHOLDERS_AS_TEXT) {
            String html = render("{{#each xpath:/list/group}}{{#each xpath:item}}[{{xpath:.}}]{{/each}}{{/each}}"
                    + "{{xpath:/list/group/item}}", document(value));

            assertEquals("[" + value + "]" + value, html);
        }
    }

    @Test
    void escapesHtmlInValues() throws Exception {
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", render("{{xpath:/list/group/item}}", document("<b>&\"'")));
    }

    @Test
    void keepsTheContextOfNestedBlocks() throws Exception {
        String html = render("a{{#each xpath:/list/group}}({{#each xpath:item}}{{xpath:.}}{{/each}}"
                + "{{xpath:../secret}}){{/each}}b{{/each}}", document("x"));

        assertEquals("a(xgeheim)b{{/each}}", html);
    }

    @Test
    void namesTheUnclosedBlockAndItsPosition() {
        AppException exception = assertThrows(AppException.class,
                () -> render("\n {{#each xpath:/list}}{{#each xpath:item}}{{/each}}", document("x")));

        assertEquals("Im Template fehlt das zugehörige {{/each}}.", exception.getMessage());
        assertTrue(exception.details().contains(new ErrorDetail("XPath-Ausdruck", "/list")));
        assertTrue(exception.details().contains(new ErrorDetail("Template-Position", "Zeile 2, Spalte 2")));
    }

    @Test
    void namesAnInvalidExpressionOfTheTemplateAndItsPosition() {
        AppException exception = assertThrows(AppException.class,
                () -> render("ab{{xpath:(}}", document("x")));

        assertEquals("Das Template enthält einen ungültigen XPath-Ausdruck.", exception.getMessage());
        assertTrue(exception.details().contains(new ErrorDetail("Template-Position", "Zeile 1, Spalte 3")));
    }

    // Ein Code, den die mitgelieferten Listen nicht kennen, darf die Ansicht nicht verhindern.
    @Test
    void showsUnknownCodesThemselves() throws Exception {
        String template = "[{{codelist:ersuchenSachentscheidung xpath:/list/group/item}}]";

        assertEquals("[385 (unbekannter Code)]", render(template, document("385")));
        assertEquals("[]", render(template, document("")));
    }

    @Test
    void readsTheCodelistVersionThatTheMessageNames() throws Exception {
        Document document = document("017");
        Element parent = (Element) document.getElementsByTagName("item").item(0).getParentNode();
        String template = "{{codelist:ersuchenSachentscheidung xpath:/list/group/item}}";

        parent.setAttribute("listVersionID", "1.0");
        assertEquals("Bitte um Erteilung der Unbedenklichkeitsentscheidung", render(template, document));

        // Nicht mitgelieferte Versionen und Pfade fallen auf die eingerichtete Liste zurück.
        for (String version : List.of("1.1", "9.9", "../1.0", "")) {
            parent.setAttribute("listVersionID", version);
            assertEquals("Bitte um Erteilung der Unbedenklichkeitsbescheinigung gemäß § 22 GrEStG",
                    render(template, document));
        }
    }

    private String render(String template, Document document) throws AppException {
        return renderer.render(new TemplateSource(Path.of("Test.htm"), template), document);
    }

    private static Document document(String value) throws Exception {
        Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        Element list = document.createElement("list");
        document.appendChild(list);
        Element group = document.createElement("group");
        list.appendChild(group);
        Element item = document.createElement("item");
        item.setTextContent(value);
        group.appendChild(item);
        Element secret = document.createElement("secret");
        secret.setTextContent("geheim");
        list.appendChild(secret);
        return document;
    }
}
