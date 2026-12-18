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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.prowidesoftware.JsonSerializable;
import com.prowidesoftware.deprecation.ProwideDeprecated;
import com.prowidesoftware.deprecation.TargetYear;
import com.prowidesoftware.swift.model.AbstractMessage;
import com.prowidesoftware.swift.model.MessageStandardType;
import com.prowidesoftware.swift.model.MxId;
import com.prowidesoftware.swift.model.mt.AbstractMT;
import com.prowidesoftware.swift.model.mx.adapters.*;
import com.prowidesoftware.swift.model.mx.adapters.v9.V9DateTimeJsonAdapter;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.annotation.XmlTransient;
import java.io.StringReader;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.xml.datatype.XMLGregorianCalendar;
import javax.xml.transform.Source;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.stream.StreamSource;
import org.apache.commons.lang3.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.ls.DOMImplementationLS;
import org.w3c.dom.ls.LSSerializer;

/**
 * Base class for specific MX messages.<br>
 * <p>
 * IMPORTANT: An MX message is conformed by a set of optional headers and a message payload or document with the actual
 * specific MX message. The name of the envelope element that binds a Header to the message to which it applies is
 * <b>implementation/network specific</b> and not part of the scope of this model.
 *
 * <p>This class provides the base container model for MX messages including an attribute for the header. Further it
 * supports both versions for the header; the SWIFT Application Header (legacy) and the ISO Business Application Header.
 *
 * <p>Serialization of this model into XML text can be done for the with or without the header portion. When the header
 * is set and included into the serialization, the container root element must be provided.
 *
 * @see AbstractMT
 * @since 7.6
 */
public abstract class AbstractMX extends AbstractMessage implements JsonSerializable {
    public static final String DOCUMENT_LOCALNAME = "Document";
    private static final Logger log = Logger.getLogger(AbstractMX.class.getName());

    // Gson is thread-safe and caches the adapters of each model class, creating one per call repeats all the reflection
    private static final Gson GSON =
            gsonBuilder(new OffsetDateTimeJsonAdapter()).create();
    private static final Gson GSON_V9 = gsonBuilder(new V9DateTimeJsonAdapter()).create();
    private static final Gson GSON_REPORTING = gsonBuilder(new OffsetDateTimeJsonAdapter())
            .registerTypeAdapterFactory(new MxJsonProblemReporter())
            .create();
    /**
     * @deprecated the default root element for the custom envelope is now defined in {@link EnvelopeType#CUSTOM}
     */
    @Deprecated
    @ProwideDeprecated(phase3 = TargetYear.SRU2026)
    public static String DEFAULT_ROOT_ELEMENT = "RequestPayload";

    /**
     * Header portion of the message payload, common to all specific MX subclasses.
     * This information is required before opening the actual message to process the content properly.
     *
     * @since 7.7 original field using BusinessHeader class
     * @since 9.0.1 changed to interface AppHdr
     */
    private AppHdr appHdr;

    protected AbstractMX() {
        super(MessageStandardType.MX);
        // prevent construction
    }

    protected AbstractMX(final AppHdr appHdr) {
        super(MessageStandardType.MX);
        this.appHdr = appHdr;
    }

    /**
     * Parses the XML string containing the Document and optional AppHdr into a specific instance of MX message object.
     * The message and header types and version is auto-detected.
     *
     * <p>The unmarshaller uses the default type adapters. For more parse options use {@link #parse(String, MxId, MxReadConfiguration)}.
     *
     * @param xml the XML content to parse
     * @return parsed message or null if string content could not be parsed into an Mx
     * @since 9.0.1
     */
    public static AbstractMX parse(final String xml) {
        return MxReadImpl.parse(xml, null, new MxReadParams());
    }

    /**
     * Parses the XML string containing the Document and optional AppHdr into a specific instance of MX message object.
     * The header version, if present, is auto-detected from its namespace.
     *
     * <p>If the string is empty, does not contain an MX document, the message type cannot be detected or an error
     * occur reading and parsing the message content; this method returns null.
     *
     * <p>The implementation detects the message type and uses reflection to call the parser in the specific subclass.
     *
     * <p>The unmarshaller uses the default type adapters. For more parse options use {@link #parse(String, MxId, MxReadConfiguration)}.
     *
     * @param xml string a string containing the Document of an MX message in XML format
     * @param id  optional parameter to indicate the specific MX type to create; auto detected from namespace if null.
     * @return parsed message or null if string content could not be parsed into an Mx
     * @since 7.8.4
     */
    public static AbstractMX parse(final String xml, MxId id) {
        return MxReadImpl.parse(xml, id, new MxReadParams());
    }

    /**
     * Parses the XML Element into a specific MX object.
     * The Mx to create is detected from the namespace.
     *
     * @param e content to parse
     * @return specific Mx instance, for example, MxCamt0010101; or null if XML cannot be parsed or specific Mx cannot be detected
     * @since 9.0
     */
    public static AbstractMX parse(final Element e) {
        final String prefix = e.getPrefix();
        if (prefix != null) {
            NamedNodeMap attributes = e.getAttributes();
            List<Node> removables = new ArrayList<>();
            for (int i = 0; i < attributes.getLength(); i++) {
                Node attr = attributes.item(i);
                if (!StringUtils.equals(attr.getNodeName(), "xmlns:" + prefix)
                        && !StringUtils.equals(attr.getNodeName(), "xmlns:xsi")) {
                    removables.add(attr);
                }
            }
            for (Node attr : removables) {
                attributes.removeNamedItem(attr.getNodeName());
            }
        }
        DOMImplementationLS lsImpl =
                (DOMImplementationLS) e.getOwnerDocument().getImplementation().getFeature("LS", "3.0");
        LSSerializer serializer = lsImpl.createLSSerializer();
        serializer.getDomConfig().setParameter("xml-declaration", false);
        String xml = serializer.writeToString(e);
        if (e.getNamespaceURI() != null) {
            return AbstractMX.parse(xml, new MxId(e.getNamespaceURI()), new MxReadConfiguration());
        }
        return null;
    }

    /**
     * Parses the XML string containing the Document and optional AppHdr into a specific instance of MX message object.
     * The header version, if present, is auto detected from its namespace.
     *
     * <p>If the string is empty, does not contain an MX document, the message type cannot be detected or an error
     * occur reading and parsing the message content; this method returns null.
     *
     * <p>The implementation detects the message type and uses reflection to call the parser in the specific subclass.
     *
     * @param xml  string a string containing the Document of an MX message in XML format
     * @param id   optional parameter to indicate the specific MX type to create; auto detected from namespace if null.
     * @param conf specific options for the unmarshalling or null to use the default parameters
     * @return parsed message or null if string content could not be parsed into an Mx
     * @since 9.2.6
     */
    public static AbstractMX parse(final String xml, MxId id, final MxReadConfiguration conf) {
        return MxReadImpl.parse(xml, id, new MxReadParams(conf));
    }

    /**
     * Used by subclasses to implement JSON deserialization.
     *
     * @param <T>      the target MX message type
     * @param json     a JSON representation of an MX message
     * @param classOfT the specific MX subclass
     * @return a specific deserialized MX message object
     * @since 7.10.3
     */
    protected static <T> T fromJson(String json, Class<T> classOfT) {
        T parsed = GSON.fromJson(json, classOfT);
        WildcardElementRepair.repairJsonRead(parsed);
        return parsed;
    }

    /**
     * Creates an MX messages from its JSON representation.
     *
     * @param json a JSON representation of an MX message
     * @return a specific deserialized MX message object, for example MxPain00100108
     * @since 7.10.3
     */
    public static AbstractMX fromJson(String json) {
        AbstractMX mx = GSON.fromJson(json, AbstractMX.class);
        WildcardElementRepair.repairJsonRead(mx);
        return mx;
    }

    /**
     * Creates an MX message from its JSON representation, reporting the content that does not fit the message model.
     *
     * <p>{@link #fromJson(String)} drops the invalid codes, the unknown properties and the malformed date-times without
     * notice, and throws an exception on other invalid values, such as a text in an amount. This method reads as much of
     * the message as possible and adds a problem to the list for each piece of content that does not fit the model, in
     * the order of the JSON and for both the header and the document. If no problem was added, nothing was dropped.
     *
     * <p>When {@link #fromJson(String)} can read the JSON, both methods return the same message. When it would throw an
     * exception because of an invalid value, this method reports the value, leaves the element unset and continues.
     * The only difference is the content of an {@code xsd:any} element that is not an XML element, such as an empty text or
     * a number: {@link #fromJson(String)} may keep it in the message, while this method reports it and leaves it unset.
     *
     * <p>An exception is still thrown when there is no message to return: the JSON syntax is malformed, or the
     * {@code identifier} is missing or is not a supported message type.
     *
     * <p>An item of a list that is reported is left out of the list, as {@link #fromJson(String)} does with an invalid
     * code.
     *
     * <p>A JSON {@code null} is not reported since there is no content to lose. If a property is repeated in the same
     * object the last one is used and the others are not reported.
     *
     * <p>The message is an instance of the class for the {@code identifier} in this package, so it can be cast to it:
     * <pre>{@code
     * List<MxJsonProblem> problems = new ArrayList<>();
     * MxCamt00400110 mx = (MxCamt00400110) AbstractMX.fromJson(json, problems);
     * }</pre>
     * The restricted models in other packages, such as CBPR+, share the identifier with the ISO message and are never
     * returned.
     *
     * <p>This only checks that the content fits the model. It does not replace the validation of the message.
     *
     * <p>It takes about twice as long as {@link #fromJson(String)}, which is not affected by this report.
     *
     * @param json     a JSON representation of an MX message
     * @param problems the list where the problems are added, it is never cleared
     * @return a specific deserialized MX message object, for example MxPain00100108
     * @throws NullPointerException if the list is null
     * @see MxJsonProblem
     * @since 10.4.2
     */
    public static AbstractMX fromJson(String json, List<MxJsonProblem> problems) {
        Objects.requireNonNull(problems, "The list of problems cannot be null");
        return MxJsonProblemReporter.reporting(problems, () -> GSON_REPORTING.fromJson(json, AbstractMX.class));
    }

    /**
     * Deserializes the given JSON string into an object of the specified class, using version 9 (Java 8) adapters.
     *
     * <p>This method ensures compatibility by checking for date-time fields stored in JSON as
     * {@link XMLGregorianCalendar} based json elements and converting them into {@link OffsetDateTime}. The Gson
     * adapters (version 9) manage both Java 8 and Java 11 formats.
     *
     * @param <T> the type of the object to be deserialized
     * @param json a JSON representation of the object
     * @param classOfT the class of the object to be deserialized
     * @return a deserialized instance of the specified class, or null if the JSON string cannot be parsed.
     * @since 10.1.8
     */
    protected static <T> T fromJsonV9(String json, Class<T> classOfT) {
        T parsed = GSON_V9.fromJson(json, classOfT);
        WildcardElementRepair.repairJsonRead(parsed);
        return parsed;
    }

    /**
     * Deserializes the given JSON string into a specific MX message object, using version 9 (Java 8) adapters.
     *
     * <p>This method ensures compatibility with older versions by converting
     * {@link XMLGregorianCalendar} based json elements in JSON to {@link OffsetDateTime} if needed. The
     * deserialization uses custom adapters (version 9) that handle both formats for date-time fields.
     *
     * @param json a JSON representation of an MX message
     * @return a deserialized instance of {@link AbstractMX}, or null if the JSON string cannot be parsed.
     * @since 10.1.8
     */
    public static AbstractMX fromJsonV9(String json) {
        AbstractMX mx = GSON_V9.fromJson(json, AbstractMX.class);
        WildcardElementRepair.repairJsonRead(mx);
        return mx;
    }

    /**
     * Get this message as an XML string.
     *
     * <p>If the business header is set, the created XML will include both the 'AppHdr' and the 'Document' elements,
     * under the configured root element. If the header is not present, the created XMl will only include the
     * 'Document'. Both 'AppHdr' and 'Document' are generated with namespace declaration and optional with prefixes as
     * indicated in the configuration.
     * <p>The configuration options enables customization of the XML serialization, including the root element name and
     * prefixes. And it also provides default configurations for SWIFT and ISO 20022 envelopes.
     *
     * @param conf specific options for the serialization or null to use the default parameters
     * @return the XML content or null if errors occur during serialization
     */
    public String message(MxWriteConfiguration conf) {
        MxWriteConfiguration usableConf = conf != null ? conf : new MxWriteConfiguration();
        MxWriteParams params = new MxWriteParams(usableConf);

        // handle manually at this method level
        params.includeXMLDeclaration = false;

        EnvelopeType envelopeType = usableConf.envelopeType;
        String envelopeElement =
                envelopeType == EnvelopeType.CUSTOM ? usableConf.rootElement : envelopeType.rootElement();

        StringBuilder xml = new StringBuilder();
        if (usableConf.includeXMLDeclaration) {
            xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n");
        }

        params.prefix = usableConf.headerPrefix;
        final String header = header(headerParams(params));
        if (header != null) {
            // open envelope element
            xml.append("<");
            if (envelopeType.prefix() != null) {
                xml.append(envelopeType.prefix()).append(":");
            }
            xml.append(envelopeElement);

            if (envelopeType != EnvelopeType.CUSTOM) {
                xml.append(" xmlns");
                if (envelopeType.prefix() != null) {
                    xml.append(":").append(envelopeType.prefix());
                }
                xml.append("=\"")
                        .append(usableConf.envelopeType.namespace())
                        .append("\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"");
            }
            xml.append(">\n");

            // for ISO envelopes we have to add an extra element wrapping the header
            if (envelopeType.name().startsWith("BME")) {
                xml.append("<").append(envelopeType.prefix()).append(":Hdr>\n");
            }

            // write AppHdr
            xml.append(header).append("\n");

            // for ISO envelopes we have to close the extra element wrapping the header
            if (envelopeType.name().startsWith("BME")) {
                xml.append("</").append(envelopeType.prefix()).append(":Hdr>\n");
            }
        }

        // for ISO envelopes we have to wrap the Document in an extra element
        if (envelopeType.name().startsWith("BME")) {
            xml.append("<").append(envelopeType.prefix()).append(":Doc>\n");
        }

        // write Document
        if (usableConf.documentPrefix != null && usableConf.useCategoryAsDocumentPrefix) {
            params.prefix = getBusinessProcess();
        } else {
            params.prefix = usableConf.documentPrefix;
        }
        xml.append(document(params)).append("\n");

        // for ISO envelopes we have to close the extra element wrapping the Document
        if (envelopeType.name().startsWith("BME")) {
            xml.append("</").append(envelopeType.prefix()).append(":Doc>\n");
        }

        if (header != null) {
            // close the envelope element
            xml.append("</");
            if (envelopeType.prefix() != null) {
                xml.append(envelopeType.prefix()).append(":");
            }
            xml.append(envelopeElement).append(">");
        }
        return xml.toString();
    }

    /**
     * Parameters for the header: a configured context is a Document context, which does not know the header classes,
     * so the header obtains its own context from the {@link JaxbContextLoader}.
     */
    private static MxWriteParams headerParams(final MxWriteParams params) {
        if (params.context == null) {
            return params;
        }
        final MxWriteParams headerParams = new MxWriteParams(params);
        headerParams.context = null;
        return headerParams;
    }

    /**
     * Get this message AppHdr as an XML string.
     *
     * @param params not null marshalling parameters
     * @return the serialized header or null if header is not set
     * @since 9.2.6
     */
    public String header(final MxWriteParams params) {
        if (this.appHdr != null) {
            return this.appHdr.xml(params);
        } else {
            return null;
        }
    }

    /**
     * Get this message Document as an XML string.
     *
     * @param params not null marshalling parameters
     * @return the serialized document XML
     * @since 9.2.6
     */
    public String document(MxWriteParams params) {
        Objects.requireNonNull(params, "marshalling params cannot be null");
        return MxWriteImpl.write(getNamespace(), this, getClasses(), params);
    }

    /**
     * Get the classes associated with this message
     *
     * @return array of JAXB classes used for marshalling/unmarshalling this message type
     * @since 7.7
     */
    @SuppressWarnings("rawtypes")
    public abstract Class[] getClasses();

    /**
     * Get the XML namespace of the message
     *
     * @return the namespace URI for this message type
     * @since 7.7
     */
    public abstract String getNamespace();

    /**
     * Get this message AppHdr as an XML string.
     *
     * <p>The XML will not include the XML declaration, will bind the namespace to all elements without prefix and will
     * use the default escape handler and content adapters.
     * <p>
     * For more serialization options use {@link #header(MxWriteParams)}
     *
     * @return the serialized header or null if header is not set or errors occur during serialization
     * @since 7.8
     */
    public String header() {
        return header(new MxWriteParams());
    }

    /**
     * Get this message Document as an XML string.
     *
     * <p>The XML will not include the XML declaration, will bind the namespace to all elements using "doc" as default
     * prefix and will use the default escape handler. For more serialization options use {@link #document(MxWriteParams)}
     *
     * @return document serialized into XML string or null if errors occur during serialization
     * @since 7.8
     */
    public String document() {
        MxWriteConfiguration conf = new MxWriteConfiguration();
        MxWriteParams params = new MxWriteParams(conf);
        params.prefix = conf.documentPrefix;
        return document(params);
    }

    /**
     * Convenience method to get this message XML as javax.xml.transform.Source.
     *
     * @return null if message() returns null or StreamSource in other case
     * @see #message()
     * @since 7.7
     */
    public Source xmlSource() {
        final String xml = message();
        log.fine("XML: " + xml);
        if (xml != null) {
            return new StreamSource(new StringReader(xml));
        }
        return null;
    }

    /**
     * Get this message as an XML string.
     *
     * <p>If the header is present, then 'AppHdr' and 'Document' elements will be wrapped under a default root element
     * 'RequestPayload'. Both header and document are generated with the corresponding namespaces and by default the
     * prefix 'head' is used for the header and the message category is used as prefix for the document.
     * <br>For more serialization options see {@link #message(MxWriteConfiguration)}
     * <br>To serialize only the header or the document (without header) see {@link #header()} and {@link #document()}
     *
     * @return the XML content or null if errors occur during serialization
     * @since 7.7
     */
    @Override
    public String message() {
        return message(new MxWriteConfiguration());
    }

    /**
     * @return the business header or null if not set
     * @since 9.0.1
     */
    @XmlTransient
    public AppHdr getAppHdr() {
        return this.appHdr;
    }

    /**
     * @param appHdr the header to set
     * @since 9.0.1
     */
    public void setAppHdr(final AppHdr appHdr) {
        this.appHdr = appHdr;
    }

    /**
     * Returns the MX message identification.<br>
     * Composed by the business process, functionality, variant and version.
     *
     * @return the constructed message id
     * @since 7.7
     */
    public MxId getMxId() {
        MxId mxId = new MxId(
                getBusinessProcess(),
                StringUtils.leftPad(Integer.toString(getFunctionality()), 3, "0"),
                StringUtils.leftPad(Integer.toString(getVariant()), 3, "0"),
                StringUtils.leftPad(Integer.toString(getVersion()), 2, "0"));
        if (this.appHdr != null) {
            mxId.setBusinessService(this.appHdr.serviceName());
        }
        return mxId;
    }

    /**
     * get the Alphabetic code in four positions (fixed length) identifying the Business Process
     *
     * @return the business process of the implementing class
     * @since 7.7
     */
    public abstract String getBusinessProcess();

    /**
     * Get the code identifying the Message Functionality
     *
     * @return the set functionality or null if not set
     * @since 7.7
     */
    public abstract int getFunctionality();

    /**
     * Get the Message variant
     *
     * @return the set variant or null if not set
     * @since 7.7
     */
    public abstract int getVariant();

    /**
     * Get the message version
     *
     * @return the set vesion or null if not set
     * @since 7.7
     */
    public abstract int getVersion();

    public Element element() {
        return element(null);
    }

    public Element element(JAXBContext inputContext) {
        // it didn't work as expected
        // properties.put(JAXBRIContext.DEFAULT_NAMESPACE_REMAP, namespace);
        try {
            JAXBContext context;
            if (inputContext != null) {
                context = inputContext;
            } else {
                context = JaxbContextLoader.INSTANCE.get(this.getClass(), getClasses());
            }

            final JAXBContext ctx = context;
            return WildcardElementRepair.retryRepaired(this, () -> {
                DOMResult res = new DOMResult();
                ctx.createMarshaller().marshal(this, res);
                Document doc = (Document) res.getNode();
                return (Element) doc.getFirstChild();
            });
        } catch (Exception e) {
            log.log(Level.WARNING, "Error creating XML Document for MX", e);
            return null;
        }
    }

    /**
     * Get a JSON representation of this MX	message.
     *
     * @since 7.10.3
     */
    @Override
    public String toJson() {
        // we use AbstractMX and not this.getClass() in order to force usage of the adapter
        return GSON.toJson(this, AbstractMX.class);
    }

    /**
     * Serializes this MX message into its JSON representation, using version 9 (Java 8) adapters.
     *
     * <p>This method ensures that when serializing to JSON, {@link OffsetDateTime} fields can be converted
     * back into {@link XMLGregorianCalendar} based json element format for compatibility with older systems that still use the Java 8 format.
     *
     * @return a JSON representation of the MX message, compatible with Java 8
     * @since 10.1.8
     */
    public String toJsonV9() {
        return GSON_V9.toJson(this, AbstractMX.class);
    }

    private static GsonBuilder gsonBuilder(final Object dateTimeAdapter) {
        return new GsonBuilder()
                .setPrettyPrinting()
                .registerTypeAdapter(OffsetDateTime.class, dateTimeAdapter)
                .registerTypeAdapter(AbstractMX.class, new AbstractMXAdapter())
                .registerTypeAdapter(OffsetTime.class, new OffsetTimeJsonAdapter())
                .registerTypeAdapter(LocalDate.class, new LocalDateJsonAdapter())
                .registerTypeAdapter(Year.class, new YearJsonAdapter())
                .registerTypeAdapter(YearMonth.class, new YearMonthJsonAdapter())
                .registerTypeAdapter(AppHdr.class, new AppHdrAdapter())
                // serialize xsd:any wildcard content (e.g. SupplementaryData/Envlp, signature
                // envelopes) as raw XML instead of an empty object; hierarchy registration is
                // required because the runtime value is a concrete DOM impl, not Element itself
                .registerTypeHierarchyAdapter(Element.class, new ElementJsonAdapter());
    }

    /**
     * @return same as {@link #getNamespace()}
     * @since 9.1.2
     */
    public String targetNamespace() {
        return getNamespace();
    }
}
