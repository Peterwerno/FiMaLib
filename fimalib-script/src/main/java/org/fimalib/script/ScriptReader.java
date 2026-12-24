/*
 * Copyright (C) 2026 Peter Werno.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301  USA
 */
package org.fimalib.script;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads the XML of a script and checks it against the schema. Document type
 * definitions are rejected, so a script cannot refer to files or addresses.
 * 
 * @author Peter Werno
 */
final class ScriptReader {
    private static final String BLOCKS_MARKER = "<!-- building blocks -->";

    private ScriptReader() {
    }

    static String createSchemaText(String blockDefinitions) {
        try (InputStream in = ScriptReader.class.getResourceAsStream("script.xsd")) {
            String core = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return core.replace(BLOCKS_MARKER, blockDefinitions);
        }
        catch (IOException ex) {
            throw new IllegalStateException("Schema cannot be read", ex);
        }
    }

    static Schema createSchema(String text) {
        try {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newSchema(new StreamSource(new StringReader(text)));
        }
        catch (SAXException ex) {
            throw new IllegalArgumentException("Schema of a building block is invalid: " + ex.getMessage(), ex);
        }
    }

    static ScriptElement read(byte[] source, Schema schema, ScriptLimits limits) {
        if (source.length > limits.maxSourceBytes()) {
            throw new ScriptException("Script is larger than " + limits.maxSourceBytes() + " bytes");
        }

        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setXIncludeAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setSchema(schema);
            SAXParser parser = factory.newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            Handler handler = new Handler(limits);
            parser.parse(new InputSource(new ByteArrayInputStream(source)), handler);
            return handler.root;
        }
        catch (SAXParseException ex) {
            throw new ScriptException(ex.getMessage(), ex.getLineNumber(), ex);
        }
        catch (SAXException | IOException ex) {
            throw new ScriptException("Script cannot be read: " + ex.getMessage(), 0, ex);
        }
        catch (ParserConfigurationException ex) {
            throw new IllegalStateException("XML parser does not support the security settings", ex);
        }
    }

    private static final class Handler extends DefaultHandler {
        private final ScriptLimits limits;
        private final Deque<ScriptElement> open = new ArrayDeque<>();
        private Locator locator;
        private ScriptElement root;
        private int count;

        Handler(ScriptLimits limits) {
            this.limits = limits;
        }

        @Override
        public void setDocumentLocator(Locator locator) {
            this.locator = locator;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            int line = this.locator.getLineNumber();
            if (++this.count > this.limits.maxElements()) {
                throw new ScriptException("Script has more than " + this.limits.maxElements() + " elements", line);
            }
            if (this.open.size() >= ScriptLimits.MAX_ELEMENT_DEPTH) {
                throw new ScriptException("Elements are nested too deeply", line);
            }

            Map<String, String> values = new HashMap<>();
            for (int i = 0; i < attributes.getLength(); i++) {
                if (attributes.getURI(i).isEmpty()) values.put(attributes.getLocalName(i), attributes.getValue(i));
            }
            ScriptElement element = new ScriptElement(localName, values, line);
            if (this.open.isEmpty()) this.root = element;
            else this.open.element().add(element);
            this.open.push(element);
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            this.open.pop();
        }

        @Override
        public void error(SAXParseException ex) throws SAXException {
            throw ex;
        }
    }
}
