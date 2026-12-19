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
package com.prowidesoftware.swift.model;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.prowidesoftware.swift.model.mx.*;
import jakarta.persistence.*;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import org.apache.commons.lang3.StringUtils;

/**
 * MX (ISO 20022) messages entity for JPA persistence.
 *
 * <p>The class holds the full xml content plus message identification metadata gathered from the application header.
 *
 * <p>Notice, the scope of Prowide MX model is the message payload (the actual message or body data) which is the fundamental
 * purpose of the transmission. The transmission wrappers (overhead data) are excluded and intentionally ignored if found.
 *
 * <p>MX messages are uniquely identify by their business process, message functionality, variant and version.<br>
 * Consider the following example: trea.001.001.02
 * <ul>
 * <li>trea refers to 'Treasury'</li>
 * <li>001 refers to 'NDF opening (notification)'</li>
 * <li>001 refers to the variant</li>
 * <li>02 refers to the version message format, in this case version 2 of 'NDF opening' type.</li>
 * </ul>
 *
 * <p>
 * <em>businessProcess</em>: Alphabetic code in four positions (fixed length) identifying the Business Process
 * <br>
 * <em>functionality</em>: Alphanumeric code in three positions (fixed length) identifying the Message Functionality
 * <br>
 * <em>variant</em>: Numeric code in three positions (fixed length) identifying a particular flavor (variant) of Message Functionality
 * <br>
 * <em>version</em>: Numeric code in two positions (fixed length) identifying the version.
 *
 * @since 7.0
 */
@Entity(name = "mx")
@DiscriminatorValue("mx")
public class MxSwiftMessage extends AbstractSwiftMessage {
    private static final long serialVersionUID = -4394356007627575831L;
    private static final transient java.util.logging.Logger log =
            java.util.logging.Logger.getLogger(MxSwiftMessage.class.getName());

    @Enumerated(EnumType.STRING)
    @Column(length = 4, name = "business_process")
    private MxBusinessProcess businessProcess;

    @Column(length = 3)
    private String functionality;

    @Column(length = 3)
    private String variant;

    @Column(length = 2)
    private String version;

    public MxSwiftMessage() {
        super();
    }

    /**
     * Calls {@link #MxSwiftMessage(String, MessageMetadataStrategy)} with the {@link DefaultMxMetadataStrategy}
     *
     * @param xml the plain ISO 20022 XML content
     */
    public MxSwiftMessage(final String xml) {
        this(xml, new DefaultMxMetadataStrategy());
    }

    /**
     * Creates a new message reading the message the content from a string.
     *
     * <p>Performs a fast parsing of the header to identify the message.
     * <p>
     * If the string contains several messages, the whole passed content will be save in the message attribute but
     * identification and metadata will be parser from the first one found only.
     *
     * @param xml              the plain ISO 20022 XML content, with or without the optional header
     * @param metadataStrategy a strategy for metadata extraction
     * @since 9.1.6
     */
    public MxSwiftMessage(final String xml, final MessageMetadataStrategy metadataStrategy) {
        super(xml, FileFormat.MX, metadataStrategy);
    }

    /**
     * Calls {@link #MxSwiftMessage(InputStream, MessageMetadataStrategy)} with the {@link DefaultMxMetadataStrategy}
     *
     * @param stream a stream containing the XML message
     * @throws IOException if an error occurs reading the stream
     * @since 7.7
     */
    public MxSwiftMessage(final InputStream stream) throws IOException {
        this(stream, new DefaultMxMetadataStrategy());
    }

    /**
     * Creates a new message reading the message the content from an input stream.
     *
     * @param stream           a stream containing the XML message
     * @param metadataStrategy a strategy for metadata extraction
     * @throws IOException if an error occurs reading the stream
     * @since 9.1.6
     */
    public MxSwiftMessage(final InputStream stream, final MessageMetadataStrategy metadataStrategy) throws IOException {
        super(stream, FileFormat.MX, metadataStrategy);
    }

    /**
     * Calls {@link #MxSwiftMessage(File, MessageMetadataStrategy)} with the {@link DefaultMxMetadataStrategy}
     *
     * @param file an existing file containing the XML
     * @throws IOException if an error occurs reading the file
     * @since 7.7
     */
    public MxSwiftMessage(final File file) throws IOException {
        this(file, new DefaultMxMetadataStrategy());
    }

    /**
     * Creates a new message reading the message the content from a file.
     *
     * @param file             an existing file containing the XML
     * @param metadataStrategy a strategy for metadata extraction
     * @throws IOException if an error occurs reading the file
     * @since 9.1.6
     */
    public MxSwiftMessage(final File file, final MessageMetadataStrategy metadataStrategy) throws IOException {
        super(file, FileFormat.MX, metadataStrategy);
    }

    /**
     * Calls {@link #MxSwiftMessage(AbstractMX, MessageMetadataStrategy)} with the {@link DefaultMxMetadataStrategy}
     *
     * @param mx a message object
     */
    public MxSwiftMessage(final AbstractMX mx) {
        this(mx, new DefaultMxMetadataStrategy());
    }

    /**
     * Creates a new message serializing to xml the parameter message object.
     *
     * <p>If the business header is present, the sender and receiver attributes will be set with content from the
     * header; also the internal raw XML will include both 'AppHdr' and 'Document' under a default root element tag
     * as returned by {@link AbstractMX#message()}
     *
     * <br>If the header is not present, sender and receiver will be left null and the raw internal XML will include
     * just the 'Document' element.
     *
     * <p>The given model itself is handed to the metadata strategy, it is not parsed back from its serialized XML;
     * the strategy must not modify it, since the caller still holds it.
     *
     * @param mx               a message object
     * @param metadataStrategy a strategy for metadata extraction
     * @since 9.1.6
     */
    public MxSwiftMessage(final AbstractMX mx, final MessageMetadataStrategy metadataStrategy) {
        // instead of reusing the constructor from XML with mx.message() as parameter
        // we update from the model directly to avoid parsing back what we already have
        Objects.requireNonNull(mx, "the message model cannot be null");
        Objects.requireNonNull(metadataStrategy, "the strategy for metadata extraction cannot be null");
        _updateFromModel(mx, metadataStrategy);
    }

    /**
     * Creates a new message reading the content from a string.
     * This is a static version of the constructor {@link #MxSwiftMessage(String)}
     *
     * @param xml the plain ISO 20022 XML content
     * @return new instance populated from the XML
     * @since 7.7
     */
    public static MxSwiftMessage parse(final String xml) {
        return new MxSwiftMessage(xml);
    }

    /**
     * Creates a new message reading the content from an input stream.
     * This is a static version of the constructor {@link #MxSwiftMessage(InputStream)}
     *
     * @param stream a stream containing the XML message
     * @return new instance populated from the stream content
     * @throws IOException if an error occurs reading the stream
     * @since 7.7
     */
    public static MxSwiftMessage parse(final InputStream stream) throws IOException {
        return new MxSwiftMessage(stream);
    }

    /**
     * Creates a new message reading the content from a file.
     * This is a static version of the constructor {@link #MxSwiftMessage(File)}
     *
     * @param file an existing file containing the XML
     * @return new instance populated from the file content
     * @throws IOException if an error occurs reading the file
     * @since 7.7
     */
    public static MxSwiftMessage parse(final File file) throws IOException {
        return new MxSwiftMessage(file);
    }

    /**
     * Deserializes the JSON data into an MxSwiftMessage object.
     *
     * <p>The deserializer is backward compatible with JSON produced by previous library versions:
     * payloads without a top-level {@code schemaVersion} marker are interpreted as the legacy
     * format (Java {@link Calendar} months stored 0-based, January=0). Payloads carrying
     * {@code schemaVersion >= }{@value #ONE_BASED_MONTH_MIN_VERSION} are interpreted with the
     * new 1-based month format produced by the current {@code toJson()}.
     *
     * <p>The created by and updated by attributes are taken from the status trail, not from the JSON, see
     * {@link AbstractSwiftMessage#setUsersFromStatusTrail()}.
     *
     * @param json the JSON representation of the message
     * @return deserialized message object
     * @see #toJson()
     * @since 7.10.3
     */
    public static MxSwiftMessage fromJson(String json) {
        JsonElement element = JsonParser.parseString(json);
        GsonBuilder builder = new GsonBuilder();
        if (element.isJsonObject() && hasNewCalendarFormat(element.getAsJsonObject())) {
            builder.registerTypeHierarchyAdapter(Calendar.class, CalendarTypeAdapter.INSTANCE);
        }
        final MxSwiftMessage message = builder.create().fromJson(element, MxSwiftMessage.class);
        if (message != null) {
            message.setUsersFromStatusTrail();
        }
        return message;
    }

    /**
     * Minimum {@code schemaVersion} that indicates the 1-based month Calendar format introduced
     * in 10.3.13. Kept as a literal (independent of {@link AbstractSwiftMessage#JSON_SCHEMA_VERSION})
     * so that future schema bumps for unrelated reasons do not silently misclassify v4 payloads
     * as legacy on read.
     */
    private static final int ONE_BASED_MONTH_MIN_VERSION = 4;

    private static boolean hasNewCalendarFormat(JsonObject obj) {
        JsonElement v = obj.get("schemaVersion");
        if (v == null
                || v.isJsonNull()
                || !v.isJsonPrimitive()
                || !v.getAsJsonPrimitive().isNumber()) {
            return false;
        }
        return v.getAsInt() >= ONE_BASED_MONTH_MIN_VERSION;
    }

    /**
     * Calls {@link #updateFromMessage(MessageMetadataStrategy)} with {@link DefaultMxMetadataStrategy}
     *
     * @since 7.7
     */
    @Override
    protected void updateFromMessage() {
        _updateFromMessage(null, new DefaultMxMetadataStrategy());
    }

    /**
     * Updates the object attributes with metadata parsed from the message raw content using the provided strategy
     * implementation for several of the metadata fields. The method is called during message creation or update.
     *
     * @since 9.1.6
     */
    @Override
    protected void updateFromMessage(final MessageMetadataStrategy metadataStrategy) {
        Objects.requireNonNull(metadataStrategy, "the strategy for metadata extraction cannot be null");
        _updateFromMessage(null, metadataStrategy);
    }

    private void _updateFromMessage(final MxId id, final MessageMetadataStrategy metadataStrategy) {
        if (message() != null && !message().isEmpty()) {
            // single lenient copy of the message, reused for identification and metadata extraction
            final String lenientXml = lenientMessage();

            MxId identifier =
                    id != null ? id : MxParseUtils.identifyMessage(lenientXml).orElse(null);

            // the identifyMessage above will also attempt the header but with a generic parsing, so we try again
            // with a specific header parsing if the identifier is still null
            AppHdr header = getAppHdr();
            if (identifier == null && header != null && header.messageName() != null) {
                identifier = new MxId(header.messageName());
                identifier.setBusinessService(header.serviceName());
            }

            extractMetadata(identifier, header, metadataStrategy, lenientXml);
        }
    }

    /**
     * Returns the message content with the XML declaration fixed for lenient parsing: when parsing the message just
     * for the metadata extraction, we want to avoid underlying error logs since this MxSwiftMessage is lenient on
     * the constraints of the parsed XML payload. The structural normalizations (synthetic wrapper for sibling
     * AppHdr and Document roots, undeclared prefix stripping) are applied internally by the parser boundaries
     * ({@link MxParseUtils#identifyMessage(String)}, {@link MxNode#parse(String)}, MxReadImpl and AppHdrParser)
     * without materializing a copy of the payload.
     */
    private String lenientMessage() {
        return MxParseUtils.makeXmlLenient(this.message());
    }

    /**
     * Updates the attributes with the raw message and its metadata from the given raw (XML) message content.
     *
     * @param mx the new message content
     * @see #updateFromMessage()
     * @since 7.8.4
     */
    public void updateFromModel(final AbstractMX mx) {
        updateFromModel(mx, new DefaultMxMetadataStrategy());
    }

    /**
     * Updates the attributes with the raw message and its metadata from the given message model. The model itself
     * is handed to the strategy, it is not parsed back from its serialized XML; the strategy must not modify it, since
     * the caller still holds it.
     *
     * @param mx               the new message content
     * @param metadataStrategy the strategy implementation to use for metadata extraction
     * @since 9.1.6
     */
    public void updateFromModel(final AbstractMX mx, final MessageMetadataStrategy metadataStrategy) {
        Objects.requireNonNull(mx, "the mx parameter cannot be null");
        Objects.requireNonNull(metadataStrategy, "the strategy for metadata extraction cannot be null");
        _updateFromModel(mx, metadataStrategy);
    }

    /**
     * Shared by the model constructor and {@link #updateFromModel(AbstractMX, MessageMetadataStrategy)}, private so
     * the constructor does not call an overridable method.
     */
    private void _updateFromModel(final AbstractMX mx, final MessageMetadataStrategy metadataStrategy) {
        setMessage(mx.message());
        setFileFormat(FileFormat.MX);
        MxNode parsedMessage = MxNode.parse(lenientMessage());
        extractMetadata(mx.getMxId(), mx.getAppHdr(), parsedMessage);
        applyStrategy(mx, metadataStrategy);
        extractUetr(parsedMessage);
    }

    private void extractMetadata(
            MxId identifier, AppHdr headerModel, MessageMetadataStrategy metadataStrategy, String lenientXml) {
        MxNode parsedMessage = MxNode.parse(lenientXml);
        extractMetadata(identifier, headerModel, parsedMessage);
        applyStrategy(lenientXml, headerModel, metadataStrategy);
        extractUetr(parsedMessage);
    }

    /**
     * Updates sender and receiver from the header, or from the parsed message when the header is absent or does
     * not have them, and the identification attributes from the identifier.
     */
    private void extractMetadata(MxId identifier, AppHdr headerModel, MxNode parsedMessage) {
        clearMemberIdentifiedParties();
        if (headerModel == null || !extractMetadata(headerModel)) {
            extractMetadata(parsedMessage);
        }

        if (identifier != null) {
            this.identifier = identifier.id();
            this.businessProcess = identifier.getBusinessProcess();
            this.functionality = identifier.getFunctionality();
            this.variant = identifier.getVariant();
            this.version = identifier.getVersion();
        }
    }

    /**
     * Updates sender, receiver and reference from parameter header
     *
     * @return true if at least some property was updated
     */
    private boolean extractMetadata(AppHdr h) {
        boolean updated = false;
        if (h != null) {
            final String from = h.from();
            if (from != null) {
                super.sender = bic11(from);
                setSenderScheme(null);
                updated = true;
            }

            final String to = h.to();
            if (to != null) {
                super.receiver = bic11(to);
                setReceiverScheme(null);
                updated = true;
            }
        }
        return updated;
    }

    /**
     * Updates sender and receiver from the group header element (only present in a subset of Mx messages)
     *
     * @return true if at least some property was updated
     */
    private boolean extractMetadata(MxNode n) {
        boolean updated = false;
        final MxNode groupHeader = n != null ? n.findFirstByName("GrpHdr") : null;
        if (groupHeader != null) {
            MxNode senderBic = groupHeader.findFirst("./InstgAgt/FinInstnId/BIC");
            if (senderBic != null) {
                sender = bic11(senderBic.getValue());
                setSenderScheme(null);
                updated = true;
            }
            MxNode receiverBic = groupHeader.findFirst("./InstdAgt/FinInstnId/BIC");
            if (receiverBic != null) {
                receiver = bic11(receiverBic.getValue());
                setReceiverScheme(null);
                updated = true;
            }
        }
        if (!updated) {
            // Sender
            MxNode requestHeader = n != null ? n.findFirstByName("RequestHeader") : null;
            if (requestHeader != null) {
                MxNode requestor = requestHeader.findFirstByName("Requestor");
                if (requestor != null && requestor.getValue() != null) {
                    String requestorBicString = MxParseUtils.getBICFromDN(requestor.getValue());
                    if (requestorBicString != null) {
                        BIC requestorBic = new BIC(requestorBicString);
                        sender = requestorBic.getBic11();
                        setSenderScheme(null);
                        updated = true;
                    }
                }
                // Receiver
                MxNode responder = requestHeader.findFirstByName("Responder");
                if (responder != null && responder.getValue() != null) {
                    String responderBICString = MxParseUtils.getBICFromDN(responder.getValue());
                    if (responderBICString != null) {
                        BIC responderBIC = new BIC(responderBICString);
                        receiver = responderBIC.getBic11();
                        setReceiverScheme(null);
                        updated = true;
                    }
                }
            }
        }
        return updated;
    }

    /**
     * Extracts UETR from the parsed MX message if present.
     * The UETR is typically found in payment identification structures.
     *
     * <p>Note: UETR extraction could be added to the MessageMetadataStrategy interface in Prowide Core
     * to enable custom extraction logic per message type.
     *
     * @param n the parsed message node
     * @since 10.3.4
     */
    private void extractUetr(MxNode n) {
        if (n != null) {
            MxNode uetrNode = n.findFirstByName("UETR");
            if (uetrNode != null && StringUtils.isNotBlank(uetrNode.getValue())) {
                setUetr(uetrNode.getValue());
            }
        }
    }

    /**
     * Calls {@link #updateFromXML(String, MxId, MessageMetadataStrategy)} with {@link DefaultMxMetadataStrategy}
     *
     * @param xml the XML content of an MX message
     * @since 7.8.4
     */
    public void updateFromXML(final String xml) {
        updateFromXML(xml, null);
    }

    /**
     * Calls {@link #updateFromXML(String, MxId, MessageMetadataStrategy)} with {@link DefaultMxMetadataStrategy}
     *
     * @param xml the XML content of an MX message
     * @param id  the specific MX type identification or null if unknown
     * @since 7.8.4
     */
    public void updateFromXML(final String xml, final MxId id) {
        updateFromXML(xml, id, new DefaultMxMetadataStrategy());
    }

    /**
     * Updates the the attributes with the raw message and its metadata from the given raw (XML) message content.
     * Wrapper around AppHdr/Document, if present, are preserved and ignored.
     *
     * @param xml              the XML content of an MX message containing the Document and optional AppHdr elements
     * @param id               the specific Mx type identification or null if message is unknown
     * @param metadataStrategy the strategy implementation to use for metadata extraction
     * @since 9.1.6
     */
    public void updateFromXML(final String xml, final MxId id, final MessageMetadataStrategy metadataStrategy) {
        Objects.requireNonNull(xml, "the xml message parameter cannot be null");
        Objects.requireNonNull(metadataStrategy, "the strategy for metadata extraction cannot be null");
        setMessage(xml);
        setFileFormat(FileFormat.MX);
        _updateFromMessage(id, metadataStrategy);
    }

    public MxBusinessProcess getBusinessProcess() {
        return businessProcess;
    }

    public void setBusinessProcess(MxBusinessProcess businessProcess) {
        this.businessProcess = businessProcess;
    }

    public String getFunctionality() {
        return functionality;
    }

    public void setFunctionality(String functionality) {
        this.functionality = functionality;
    }

    public String getVariant() {
        return variant;
    }

    public void setVariant(String variant) {
        this.variant = variant;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        if (!super.equals(o)) return false;
        MxSwiftMessage that = (MxSwiftMessage) o;
        return businessProcess == that.businessProcess
                && Objects.equals(functionality, that.functionality)
                && Objects.equals(variant, that.variant)
                && Objects.equals(version, that.version);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), businessProcess, functionality, variant, version);
    }

    /**
     * If present in the message content, returns the business header (SWIFT or ISO version)
     * Notice this header is optional and may not be present.
     *
     * @return found header or null if not present or cannot be parsed into a header object
     * @see AppHdrParser#parse(String)
     * @since 9.0.1
     */
    public AppHdr getAppHdr() {
        if (this.message() == null) {
            return null;
        }
        return AppHdrParser.parse(this.message()).orElse(null);
    }

    /**
     * Creates a full copy of the current message object into another message.
     *
     * @param msg target message
     * @see AbstractSwiftMessage#copyTo(AbstractSwiftMessage)
     * @since 7.7
     */
    public void copyTo(MxSwiftMessage msg) {
        super.copyTo(msg);
        msg.setBusinessProcess(getBusinessProcess());
        msg.setFunctionality(getFunctionality());
        msg.setVariant(getVariant());
        msg.setVersion(getVersion());
    }

    /**
     * @since 7.8.6
     */
    @Override
    public String toString() {
        final StringBuilder sb = new StringBuilder();
        sb.append("MxSwiftMessage id=").append(getId()).append(" message=").append(getMessage());
        return sb.toString();
    }

    /**
     * Returns this message MX identification
     *
     * @return the identification object for this message
     * @since 7.10.4
     */
    public MxId getMxId() {
        MxId mxId = new MxId(this.businessProcess, this.functionality, this.variant, this.version);
        AppHdr header = getAppHdr();
        if (header != null) {
            mxId.setBusinessService(header.serviceName());
        }
        return mxId;
    }

    /**
     * For MT messages returns the category number and for MX messages return the business process.
     * For example for MT103 returns 1 and for pacs.004.001.06 returns pacs
     *
     * @return a string with the category or empty if the identifier is invalid or not present
     * @since 7.10.4
     */
    @Override
    public String getCategory() {
        if (this.businessProcess != null) {
            return this.businessProcess.name();
        }
        if (!StringUtils.isBlank(this.identifier)) {
            MxBusinessProcess proc = (new MxId(this.identifier)).getBusinessProcess();
            if (proc != null) {
                return proc.name();
            }
        }
        return "";
    }

    /**
     * Enables injecting your own implementation for the entity metadata extraction, to set the generic properties
     * shared by all message types: main reference, main amount and currency, value date, trade date.
     *
     * @param strategy the strategy implementation to use for metadata extraction
     * @since 9.1.6
     */
    public void updateMetadata(MessageMetadataStrategy strategy) {
        Objects.requireNonNull(strategy, "the strategy for metadata extraction cannot be null");
        final String lenientXml = lenientMessage();
        MxNode parsedMessage = MxNode.parse(lenientXml);
        extractUetr(parsedMessage);
        clearMemberIdentifiedParties();
        applyStrategy(lenientXml, getAppHdr(), strategy);
    }

    /**
     * Clears the sender and the receiver identified by a scheme, that is by a clearing system member identification
     * that only a strategy sets, so it never outlives a change of the message or of the strategy: it is set again
     * when the strategy still finds it. A BIC sender or receiver is kept, as in previous versions.
     */
    private void clearMemberIdentifiedParties() {
        if (getSenderScheme() != null) {
            updateSender(null);
        }
        if (getReceiverScheme() != null) {
            updateReceiver(null);
        }
    }

    /**
     * Parses the Document into the message model, with the header already parsed by the caller, and applies the
     * strategy to the model.
     *
     * @param header the header of the message, already parsed, or null if the message has none
     */
    private void applyStrategy(String lenientXml, AppHdr header, MessageMetadataStrategy strategy) {
        boolean isKnownType = this.businessProcess != null
                && this.functionality != null
                && this.variant != null
                && this.version != null;
        MxId mxId = null;
        if (isKnownType) {
            mxId = new MxId(this.businessProcess, this.functionality, this.variant, this.version);
            if (header != null) {
                mxId.setBusinessService(header.serviceName());
            }
        }

        MxReadParams params = new MxReadParams();
        params.verbose = false;
        AbstractMX mx = MxReadImpl.parseDocument(lenientXml, mxId, params);

        if (mx == null) {
            // could not parse the XML into a message model, so the strategy cannot run. The sub-type is the one the
            // default strategy extracts, the business service of the header, and cleared for a custom strategy as when
            // its subType returns empty, so both paths agree and it never outlives a change of the message
            setSubType(
                    strategy instanceof DefaultMxMetadataStrategy && header != null
                            ? StringUtils.trimToNull(header.serviceName())
                            : null);
            return;
        }
        mx.setAppHdr(header);
        applyStrategy(mx, strategy);
    }

    private void applyStrategy(AbstractMX mx, MessageMetadataStrategy strategy) {
        // the default strategy builds the node tree of the message once for every metadata extracted below
        try (MxMetadataScope scope = MxMetadataScope.open()) {
            String reference = strategy.reference(mx).orElse(null);
            if (StringUtils.isNotBlank(reference)) {
                setReference(reference);
            }

            Optional<Money> money = strategy.amount(mx);
            if (money.isPresent()) {
                setCurrency(money.get().getCurrency());
                setAmount(money.get().getAmount());
            }

            strategy.valueDate(mx).ifPresent(this::setValueDate);
            strategy.tradeDate(mx).ifPresent(this::setTradeDate);
            strategy.senderParty(mx).ifPresent(this::updateSender);
            strategy.receiverParty(mx).ifPresent(this::updateReceiver);
            strategy.identifier(mx).ifPresent(this::setIdentifier);
            // cleared when the message has none, so it never outlives a change of the message
            setSubType(strategy.subType(mx).orElse(null));

            // Compute checksums for duplicate detection, optional metadata that must not fail the message processing
            try {
                String checksum = strategy.checksum(mx);
                if (StringUtils.isNotBlank(checksum)) {
                    setChecksum(checksum);
                }
            } catch (RuntimeException e) {
                logChecksumError("checksum", e);
            }
            try {
                String checksumBody = strategy.checksumBody(mx);
                if (StringUtils.isNotBlank(checksumBody)) {
                    setChecksumBody(checksumBody);
                }
            } catch (RuntimeException e) {
                logChecksumError("body checksum", e);
            }
        }
    }

    private static void logChecksumError(final String checksum, final RuntimeException e) {
        log.warning("Could not compute the message " + checksum
                + ", duplicate detection is not available for this message: "
                + e.getClass().getName());
        log.log(Level.FINE, "Error computing the message " + checksum, e);
    }
}
