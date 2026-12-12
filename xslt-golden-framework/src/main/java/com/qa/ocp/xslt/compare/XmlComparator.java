package com.qa.ocp.xslt.compare;

import com.qa.ocp.xslt.model.FlowDefinition;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import org.xmlunit.builder.DiffBuilder;
import org.xmlunit.builder.Input;
import org.xmlunit.diff.Diff;
import org.xmlunit.diff.Difference;
import org.xmlunit.diff.ElementSelectors;
import org.xmlunit.diff.DefaultNodeMatcher;

import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Golden-file comparison for XML output, built on XMLUnit 2:
 *
 * <pre>
 * DiffBuilder.compare(expected).withTest(actual)
 *     .ignoreWhitespace().checkForSimilar()
 *     .withNodeFilter(n -&gt; !masked(n)) ...
 * </pre>
 *
 * Masking (agreed with the SME, per flow in flow.properties):
 *   masked.elements   = Timestamp, MessageId          element local names, anywhere in the document
 *   masked.attributes = createdAt                     attribute local names
 *   masked.xpaths     = /Partner/Header/RunId ;; //Audit/@id   exact XPaths (namespace.* prefixes allowed)
 */
public final class XmlComparator {

    private static final int MAX_REPORTED = 50;

    public ComparisonResult compare(FlowDefinition flow, byte[] expected, byte[] actual) {
        if (actual == null || actual.length == 0 || new String(actual).isBlank()) {
            return ComparisonResult.fail("Actual output is EMPTY. If the input is well-formed this usually means "
                    + "the stylesheet's match patterns did not hit (wrong namespace / root element - see negative test N5).");
        }
        Document control;
        Document test;
        try {
            control = parse(expected);
        } catch (Exception e) {
            return ComparisonResult.fail("Golden file is not well-formed XML: " + describe(e));
        }
        try {
            test = parse(actual);
        } catch (Exception e) {
            return ComparisonResult.fail("Actual output is not well-formed XML: " + describe(e));
        }

        // XPath masks: remove the selected nodes from both documents before comparing.
        // (XMLUnit copies the documents when stripping whitespace, so node identity cannot be used.)
        for (String xp : flow.maskedXPaths()) {
            removeAll(select(control, xp, flow.namespaces()));
            removeAll(select(test, xp, flow.namespaces()));
        }

        DiffBuilder builder = DiffBuilder.compare(Input.fromDocument(control))
                .withTest(Input.fromDocument(test))
                .ignoreWhitespace()
                .checkForSimilar()
                .withNodeFilter(n -> !isMaskedNode(n, flow))
                .withAttributeFilter(a -> !flow.maskedAttributes().contains(localName(a)));
        if (flow.ignoreComments()) {
            builder = builder.ignoreComments();
        }
        if (flow.ignoreElementOrder()) {
            builder = builder.withNodeMatcher(new DefaultNodeMatcher(
                    ElementSelectors.or(ElementSelectors.byNameAndText, ElementSelectors.byName)));
        }
        Diff diff = builder.build();

        if (!diff.hasDifferences()) {
            return ComparisonResult.pass();
        }
        List<String> out = new ArrayList<>();
        int total = 0;
        Iterator<Difference> it = diff.getDifferences().iterator();
        while (it.hasNext()) {
            Difference d = it.next();
            total++;
            if (out.size() < MAX_REPORTED) {
                out.add(d.getComparison().toString());
            }
        }
        return ComparisonResult.fail(out, total);
    }

    private static boolean isMaskedNode(Node n, FlowDefinition flow) {
        return n.getNodeType() == Node.ELEMENT_NODE && flow.maskedElements().contains(localName(n));
    }

    private static void removeAll(List<Node> nodes) {
        for (Node n : nodes) {
            if (n instanceof Attr a) {
                if (a.getOwnerElement() != null) a.getOwnerElement().removeAttributeNode(a);
            } else if (n.getParentNode() != null) {
                n.getParentNode().removeChild(n);
            }
        }
    }

    private static String localName(Node n) {
        return n.getLocalName() != null ? n.getLocalName() : n.getNodeName();
    }

    private static List<Node> select(Document doc, String expression, Map<String, String> namespaces) {
        XPath xpath = XPathFactory.newDefaultInstance().newXPath();
        if (!namespaces.isEmpty()) {
            xpath.setNamespaceContext(new MapNamespaceContext(namespaces));
        }
        try {
            NodeList nl = (NodeList) xpath.evaluate(expression, doc, XPathConstants.NODESET);
            List<Node> nodes = new ArrayList<>(nl.getLength());
            for (int i = 0; i < nl.getLength(); i++) nodes.add(nl.item(i));
            return nodes;
        } catch (XPathExpressionException e) {
            throw new IllegalArgumentException("Invalid masked.xpaths entry '" + expression + "': " + e.getMessage(), e);
        }
    }

    static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultInstance();
        f.setNamespaceAware(true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        DocumentBuilder b = f.newDocumentBuilder();
        b.setErrorHandler(null);
        return b.parse(new InputSource(new ByteArrayInputStream(xml)));
    }

    private static String describe(Exception e) {
        if (e instanceof SAXParseException spe) {
            return "line " + spe.getLineNumber() + ", column " + spe.getColumnNumber() + ": " + spe.getMessage();
        }
        return e.getMessage();
    }

    private static final class MapNamespaceContext implements NamespaceContext {
        private final Map<String, String> map;

        MapNamespaceContext(Map<String, String> map) { this.map = map; }

        @Override public String getNamespaceURI(String prefix) {
            return map.getOrDefault(prefix, XMLConstants.NULL_NS_URI);
        }
        @Override public String getPrefix(String uri) {
            return map.entrySet().stream().filter(e -> e.getValue().equals(uri))
                    .map(Map.Entry::getKey).findFirst().orElse(null);
        }
        @Override public Iterator<String> getPrefixes(String uri) {
            String p = getPrefix(uri);
            return p == null ? Collections.emptyIterator() : List.of(p).iterator();
        }
    }
}
