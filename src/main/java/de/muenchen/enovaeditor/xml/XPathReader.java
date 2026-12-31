package de.muenchen.enovaeditor.xml;

import net.sf.saxon.xpath.XPathEvaluator;
import net.sf.saxon.xpath.XPathFactoryImpl;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathExpressionException;
import java.util.ArrayList;
import java.util.List;

public class XPathReader {

    public List<Node> findNodes(Node context, String xpathExpression)
            throws XPathExpressionException {

        return nodes(createXPath().compile(xpathExpression), context);
    }

    public String readValue(Node context, String xpathExpression)
            throws XPathExpressionException {

        return createXPath().evaluate(xpathExpression, context);
    }

    public static List<Node> nodes(XPathExpression expression, Node context) throws XPathExpressionException {
        NodeList nodeList = (NodeList) expression.evaluate(context, XPathConstants.NODESET);

        List<Node> nodes = new ArrayList<>(nodeList.getLength());

        for (int i = 0; i < nodeList.getLength(); i++) {
            nodes.add(nodeList.item(i));
        }

        return nodes;
    }

    /**
     * Saxon wertet direkt auf dem DOM aus. Das XPath des JDK geht für jeden Ausdruck vom Anfang der Nachricht bis zum
     * Kontextknoten; große Nachrichten dauern damit Sekunden. Ausdrücke gelten weiter nach den Regeln von XPath 1.0.
     */
    public static XPath createXPath() {
        XPathEvaluator xpath = (XPathEvaluator) new XPathFactoryImpl().newXPath();
        xpath.getStaticContext().setBackwardsCompatibilityMode(true);
        xpath.setNamespaceContext(new XJustizNamespaceContext());

        return xpath;
    }
}
