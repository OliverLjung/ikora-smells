package lu.uni.serval.ikora.core.analytics.resolver;

import java.io.IOException;
import java.io.StringReader;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Inline, namespace-free XML with a bounded input and no external resolution. */
record ModeledXml(Element element) {
    private static final java.util.regex.Pattern STEP = java.util.regex.Pattern.compile(
            "([A-Za-z_][A-Za-z_0-9.-]*)(?:\\[@([A-Za-z_][A-Za-z_0-9.-]*)=(?:'([^'/]*)'|\"([^\"/]*)\")])?");
    static ModeledXml parse(String text) {
        if(text == null || text.length() > ModeledText.LIMIT || !text.stripLeading().startsWith("<")) return null;
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setNamespaceAware(true);
            var parser = factory.newDocumentBuilder();
            parser.setErrorHandler(new DefaultHandler());
            Element root = parser.parse(new InputSource(new StringReader(text))).getDocumentElement();
            return usesNamespaces(root) ? null : new ModeledXml(root);
        } catch(ParserConfigurationException | SAXException | IOException | IllegalArgumentException unsupported) {
            return null;
        }
    }

    private static boolean usesNamespaces(Element element) {
        if(element.getNamespaceURI() != null) return true;
        var attributes = element.getAttributes();
        for(int i = 0; i < attributes.getLength(); i++)
            if(attributes.item(i).getNamespaceURI() != null) return true;
        for(var child = element.getFirstChild(); child != null; child = child.getNextSibling())
            if(child instanceof Element node && usesNamespaces(node)) return true;
        return false;
    }

    Element select(String path) {
        if(path.equals(".")) return element;
        if(path.startsWith("./")) path = path.substring(2);
        java.util.List<Element> matches = java.util.List.of(element);
        for(String step : path.split("/", -1)) {
            var selector = STEP.matcher(step);
            if(!selector.matches()) return null;
            String name = selector.group(1), attribute = selector.group(2);
            String value = selector.group(3) != null ? selector.group(3) : selector.group(4);
            var next = new java.util.ArrayList<Element>();
            for(Element parent : matches)
                for(var child = parent.getFirstChild(); child != null; child = child.getNextSibling())
                    if(child instanceof Element node && node.getTagName().equals(name)
                            && (attribute == null || node.hasAttribute(attribute) && node.getAttribute(attribute).equals(value))) next.add(node);
            matches = next;
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }
}
