package io.github.filipeantonio.wfa.flowtemplates.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Minimal reader/writer for the IS {@code <Values version="2.0">} XML format used by
 * {@code node.ndf}, {@code manifest.v3} and {@code java.frag}.
 *
 * Uses only the JDK DOM API with external entities disabled.
 */
public final class ValuesXml {

    private final Document doc;

    private ValuesXml(Document doc) {
        this.doc = doc;
    }

    public static ValuesXml parse(File file) throws Exception {
        return parse(Files.readAllBytes(file.toPath()));
    }

    public static ValuesXml parse(byte[] content) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        f.setExpandEntityReferences(false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        trySetFeature(f, "http://apache.org/xml/features/disallow-doctype-decl", true);
        trySetFeature(f, "http://xml.org/sax/features/external-general-entities", false);
        trySetFeature(f, "http://xml.org/sax/features/external-parameter-entities", false);
        DocumentBuilder b = f.newDocumentBuilder();
        return new ValuesXml(b.parse(new java.io.ByteArrayInputStream(content)));
    }

    private static void trySetFeature(DocumentBuilderFactory f, String name, boolean value) {
        try {
            f.setFeature(name, value);
        } catch (Exception ignore) {
            // feature not supported by this parser
        }
    }

    public Element root() {
        return doc.getDocumentElement();
    }

    // ------------------------------------------------------------- reading

    /** Text of {@code <value name="...">} that is a direct child of {@code parent}, or null. */
    public static String value(Element parent, String name) {
        Element e = child(parent, "value", name);
        return e == null ? null : e.getTextContent();
    }

    public String value(String name) {
        return value(root(), name);
    }

    /** Direct child element with the given tag and {@code name} attribute, or null. */
    public static Element child(Element parent, String tag, String name) {
        if (parent == null) {
            return null;
        }
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element && tag.equals(n.getNodeName())
                    && name.equals(((Element) n).getAttribute("name"))) {
                return (Element) n;
            }
        }
        return null;
    }

    /** Direct child elements with the given tag (any name). */
    public static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<Element>();
        if (parent == null) {
            return out;
        }
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element && tag.equals(n.getNodeName())) {
                out.add((Element) n);
            }
        }
        return out;
    }

    // ------------------------------------------------------------- writing

    /** Sets (or creates as last child) a top-level {@code <value name="...">}. */
    public void setValue(String name, String text) {
        Element e = child(root(), "value", name);
        if (e == null) {
            e = doc.createElement("value");
            e.setAttribute("name", name);
            root().appendChild(e);
        }
        e.setTextContent(text);
    }

    /** Removes top-level children (value/record/array) whose name matches the predicate. */
    public int removeTopLevel(java.util.regex.Pattern namePattern) {
        int removed = 0;
        NodeList nl = root().getChildNodes();
        for (int i = nl.getLength() - 1; i >= 0; i--) {
            Node n = nl.item(i);
            if (n instanceof Element) {
                String name = ((Element) n).getAttribute("name");
                if (name != null && namePattern.matcher(name).matches()) {
                    root().removeChild(n);
                    removed++;
                }
            }
        }
        return removed;
    }

    public byte[] toBytes() throws Exception {
        Transformer t = TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        t.setOutputProperty(OutputKeys.INDENT, "no");
        t.setOutputProperty(OutputKeys.STANDALONE, "no");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        t.transform(new DOMSource(doc), new StreamResult(out));
        return out.toByteArray();
    }

    public String toXmlString() throws Exception {
        return new String(toBytes(), StandardCharsets.UTF_8);
    }
}
