package org.btdtoolbox.editor.core;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.xml.sax.InputSource;

/** Safe, conservative formatting for editable UTF-8 files other than JSON. */
public final class TextFormatter {
    private TextFormatter() {}

    public static String format(String path, String text) throws IOException {
        String lower = path.toLowerCase(Locale.ROOT);
        String formatted;
        if (lower.endsWith(".xml") || lower.endsWith(".rxml")) {
            formatted = formatXml(text);
        } else {
            // There is no universal formatter for arbitrary text formats. Normalize
            // platform line endings without altering indentation or content whitespace.
            formatted = text.replace("\r\n", "\n").replace('\r', '\n');
        }
        if (formatted.getBytes(StandardCharsets.UTF_8).length > Project.MAX_TEXT) {
            throw new IOException("Formatted file would be too large to edit.");
        }
        return formatted;
    }

    private static String formatXml(String text) throws IOException {
        try {
            DocumentBuilderFactory documents = DocumentBuilderFactory.newInstance();
            documents.setNamespaceAware(true);
            try {
                documents.setXIncludeAware(false);
            } catch (UnsupportedOperationException ignored) {
                // External entity and DOCTYPE features below are the security boundary.
            }
            documents.setExpandEntityReferences(false);
            documents.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            documents.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            documents.setFeature("http://xml.org/sax/features/external-general-entities", false);
            documents.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            try {
                documents.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                documents.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            } catch (RuntimeException ignored) {
                // Disallowing DOCTYPE and external entity resolution above remains mandatory.
            }

            org.w3c.dom.Document document = documents.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(text)));
            TransformerFactory transformers = TransformerFactory.newInstance();
            try {
                transformers.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            } catch (javax.xml.transform.TransformerConfigurationException ignored) {
                // The input is a DOM, not a stylesheet; no external source is transformed.
            }
            Transformer transformer = transformers.newTransformer();
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,
                    hasXmlDeclaration(text) ? "no" : "yes");
            StringWriter output = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(output));
            return output.toString().replace("\r\n", "\n").replace('\r', '\n');
        } catch (Exception e) {
            throw new IOException("Could not format malformed or unsupported XML/RXML.", e);
        }
    }

    private static boolean hasXmlDeclaration(String text) {
        int start = 0;
        while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
        return text.startsWith("<?xml", start);
    }
}
