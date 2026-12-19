/*
 * Copyright 2006 Prowide
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.prowidesoftware.swift.model.mx;

import com.prowidesoftware.swift.utils.SafeXmlUtils;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.transform.Transformer;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * The SupplementaryDataUtils class provides utility methods for extracting "SplmtryData" elements
 * from an XML string.
 *
 * <p>This class offers methods to convert an XML string into an XML Document, extract the "SplmtryData"
 * elements recursively, and convert individual "SplmtryData" elements back to XML strings. The extracted
 * "SplmtryData" elements are returned as a list of strings.
 *
 * <p>Example usage:
 * <pre>{@code
 * String xmlData = "<root><SplmtryData>...</SplmtryData><SplmtryData>...</SplmtryData></root>";
 * List<String> extractedData = SupplementaryDataUtils.extract(xmlData);
 * }</pre>
 */
public class SupplementaryDataUtils {

    /**
     * Extracts all {@code SplmtryData} elements from the given XML string and returns them as a
     * list of serialized XML strings.
     *
     * @param sourceXml the XML source to extract supplementary data from
     * @return a list of XML strings, one per found {@code SplmtryData} element; never {@code null}
     */
    public static List<String> extract(final String sourceXml) {
        List<String> result = new ArrayList<>();
        try {
            // Create an XML document from the string
            DocumentBuilder builder = SafeXmlUtils.documentBuilder();
            Document document = builder.parse(new InputSource(new StringReader(sourceXml)));

            // Extract the "SplmtryData" elements recursively
            NodeList splmtryDataList = extractSplmtryData(document.getDocumentElement());

            // Process the extracted "SplmtryData" elements
            for (int i = 0; i < splmtryDataList.getLength(); i++) {
                Node splmtryData = splmtryDataList.item(i);
                // Convert the "SplmtryData" element to XML string
                String splmtryDataXml = nodeToString(splmtryData);
                // Add the "SplmtryData" XML string to the result list
                result.add(splmtryDataXml);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return result;
    }

    private static NodeList extractSplmtryData(Element element) {
        NodeList splmtryDataList = element.getElementsByTagName("SplmtryData");
        for (int i = 0; i < element.getChildNodes().getLength(); i++) {
            Node childNode = element.getChildNodes().item(i);
            if (childNode instanceof Element) {
                NodeList childSplmtryDataList = extractSplmtryData((Element) childNode);
                appendNodeList(splmtryDataList, childSplmtryDataList);
            }
        }
        return splmtryDataList;
    }

    private static void appendNodeList(NodeList destination, NodeList source) {
        for (int i = 0; i < source.getLength(); i++) {
            destination.item(0).getParentNode().appendChild(source.item(i));
        }
    }

    private static String nodeToString(Node node) throws Exception {
        Transformer transformer = SafeXmlUtils.transformer();
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(node), new StreamResult(writer));
        return writer.toString();
    }
}
