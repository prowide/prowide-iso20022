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

import com.prowidesoftware.swift.model.AbstractMessage;
import com.prowidesoftware.swift.model.MessageMetadataStrategy;
import com.prowidesoftware.swift.model.MessageParty;
import com.prowidesoftware.swift.model.Money;
import com.prowidesoftware.swift.model.MxNode;
import com.prowidesoftware.swift.model.SwiftMessageUtils;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import org.apache.commons.lang3.StringUtils;

/**
 * Default implementation of MX messages metadata extraction.
 *
 * @since 9.1.6
 */
public class DefaultMxMetadataStrategy implements MessageMetadataStrategy {
    private static final transient Logger log = Logger.getLogger(DefaultMxMetadataStrategy.class.getName());

    /**
     * Whether a (sub)class keeps the default canonical form, i.e. does not override {@link #canonicalizeXml(String)}.
     * Computed once per class; a subclass customizing the canonical form keeps the serialized XML path so its
     * customization still drives the checksums.
     */
    private static final ClassValue<Boolean> DEFAULT_CANONICALIZATION = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != DefaultMxMetadataStrategy.class; c = c.getSuperclass()) {
                try {
                    c.getDeclaredMethod("canonicalizeXml", String.class);
                    return false;
                } catch (NoSuchMethodException ignored) {
                    // not overridden at this level
                }
            }
            return true;
        }
    };

    /** Maximum length of a party identifier, the size of the sender and receiver attributes of the entity */
    private static final int PARTY_IDENTIFIER_MAX_LENGTH = 12;

    /** Maximum length of a party scheme, the size of the sender and receiver scheme attributes of the entity */
    private static final int PARTY_SCHEME_MAX_LENGTH = 10;

    private boolean clearingMemberIdentification = false;

    /**
     * @return true if the sender and receiver are taken from the clearing system member identification when the
     * header has no BIC, false by default
     * @since 10.4.2
     */
    public boolean isClearingMemberIdentification() {
        return clearingMemberIdentification;
    }

    /**
     * Enables taking the sender and receiver from the clearing system member identification (ClrSysMmbId) when
     * the business header has no BIC for that party, as in domestic clearings such as Fedwire Funds or CHIPS.
     *
     * <p>It is disabled by default, so the sender and receiver of such messages stay empty as in previous
     * versions. An application enabling it gets non-BIC values in the sender and receiver, qualified by the
     * clearing system code in the sender and receiver scheme, and must be prepared for them wherever it
     * assumes a BIC.
     *
     * @param clearingMemberIdentification true to enable the member identification as sender and receiver
     * @return this strategy
     * @see #senderParty(AbstractMessage)
     * @since 10.4.2
     */
    public DefaultMxMetadataStrategy setClearingMemberIdentification(boolean clearingMemberIdentification) {
        this.clearingMemberIdentification = clearingMemberIdentification;
        return this;
    }

    /**
     * Extracts the business service of the header (BizSvc in the BAH, SvcName in the AH), if any.
     * @since 10.4.2
     */
    @Override
    public Optional<String> subType(AbstractMessage message) {
        if (message.isMX()) {
            AppHdr header = ((AbstractMX) message).getAppHdr();
            if (header != null) {
                return Optional.ofNullable(StringUtils.trimToNull(header.serviceName()));
            }
        }
        return Optional.empty();
    }

    /**
     * Extracts the sender as a clearing system member identification, only when
     * {@link #setClearingMemberIdentification(boolean) enabled} and the header has no sender BIC; otherwise
     * returns the {@link #sender(AbstractMessage)} as a BIC, empty by default so the header BIC is kept.
     *
     * <p>The member identification is taken from the instructing agent of the Document and then from the From of
     * the header. The agent is preferred because in some clearings the header party is the clearing operator
     * itself. The scheme is the clearing system code (ClrSysId Cd, or Prtry), for example USABA or USPID. An
     * identification without a clearing system, or not fitting the sender attribute, is not returned. Neither is
     * the member identification of an agent that also carries a BIC: a party is a BIC whenever one is known.
     *
     * @since 10.4.2
     */
    @Override
    public Optional<MessageParty> senderParty(AbstractMessage message) {
        Optional<MessageParty> member = clearingMember(message, true);
        return member.isPresent() ? member : MessageMetadataStrategy.super.senderParty(message);
    }

    /**
     * Extracts the receiver as a clearing system member identification, from the instructed agent of the
     * Document and then from the To of the header, under the same conditions as
     * {@link #senderParty(AbstractMessage)}.
     *
     * @since 10.4.2
     */
    @Override
    public Optional<MessageParty> receiverParty(AbstractMessage message) {
        Optional<MessageParty> member = clearingMember(message, false);
        return member.isPresent() ? member : MessageMetadataStrategy.super.receiverParty(message);
    }

    private Optional<MessageParty> clearingMember(AbstractMessage message, boolean sender) {
        if (!clearingMemberIdentification || !message.isMX()) {
            return Optional.empty();
        }
        AbstractMX mx = (AbstractMX) message;
        AppHdr header = mx.getAppHdr();
        if (header != null && StringUtils.isNotBlank(sender ? header.from() : header.to())) {
            // the header has a BIC, it is kept
            return Optional.empty();
        }
        MxNode agent = firstIdentifiedAgent(documentNode(mx), sender ? "InstgAgt" : "InstdAgt");
        if (hasBic(agent)) {
            // a party is a BIC whenever one is known: the member identification of such an agent is not used, and
            // the sender or receiver is left as extracted without this option
            return Optional.empty();
        }
        MessageParty member = clearingMember(agent);
        if (member == null && header != null) {
            // xml() returns null when the header cannot be marshalled, the member identification is then not used
            String headerXml = header.xml();
            MxNode headerNode = headerXml != null ? MxNode.parse(headerXml) : null;
            MxNode party = headerNode != null ? headerNode.findFirst(sender ? "./Fr/FIId" : "./To/FIId") : null;
            member = clearingMember(party);
        }
        return Optional.ofNullable(member);
    }

    /**
     * First agent element with the given name that is identified, by a BIC or by a usable member identification,
     * searched only at message level: as a direct child of the group header or of a top-level block of the message,
     * such as the transaction of a pacs message. Agents nested deeper, such as the related agents of a camt entry,
     * belong to a single transaction and never identify the sender or receiver of the message.
     */
    private static MxNode firstIdentifiedAgent(MxNode node, String agentName) {
        // the tree is rooted at the Document, or above it when parsed from the serialized message
        MxNode document = node != null ? node.findFirstByName("Document") : null;
        if (document == null) {
            return null;
        }
        for (MxNode message : children(document)) {
            // the message element, such as FIToFICstmrCdtTrf, holding the group header and the transactions
            for (MxNode block : children(message)) {
                for (MxNode agent : children(block)) {
                    if (agentName.equals(agent.getLocalName()) && (hasBic(agent) || clearingMember(agent) != null)) {
                        return agent;
                    }
                }
            }
        }
        return null;
    }

    private static List<MxNode> children(MxNode node) {
        return node.getChildren() != null ? node.getChildren() : Collections.emptyList();
    }

    /**
     * @param agent a financial institution identification parent, such as InstgAgt
     * @return true if the agent carries a BIC, in the BICFI element or in the BIC element of earlier versions
     */
    private static boolean hasBic(MxNode agent) {
        return agent != null
                && (StringUtils.isNotBlank(agent.singlePathValue("./FinInstnId/BICFI"))
                        || StringUtils.isNotBlank(agent.singlePathValue("./FinInstnId/BIC")));
    }

    /**
     * @param agent a financial institution identification parent, such as InstgAgt or the FIId of the header
     * @return the member identification with its clearing system code, or null if absent or not storable
     */
    private static MessageParty clearingMember(MxNode agent) {
        MxNode member = agent != null ? agent.findFirst("./FinInstnId/ClrSysMmbId") : null;
        if (member == null) {
            return null;
        }
        String id = StringUtils.trimToNull(member.singlePathValue("./MmbId"));
        String scheme = StringUtils.trimToNull(member.singlePathValue("./ClrSysId/Cd"));
        if (scheme == null) {
            scheme = StringUtils.trimToNull(member.singlePathValue("./ClrSysId/Prtry"));
        }
        if (id == null) {
            return null;
        }
        if (scheme == null || scheme.length() > PARTY_SCHEME_MAX_LENGTH || id.length() > PARTY_IDENTIFIER_MAX_LENGTH) {
            // a party without scheme is a BIC by definition, so a member identification is never kept without one
            log.fine("Clearing system member identification not used as party identifier, scheme=" + scheme + " length="
                    + id.length());
            return null;
        }
        return MessageParty.of(scheme, id);
    }

    @Override
    public Optional<String> reference(AbstractMessage message) {
        if (message.isMX()) {
            AbstractMX mx = (AbstractMX) message;
            if (mx.getAppHdr() != null) {
                String reference = mx.getAppHdr().reference();
                if (StringUtils.isNotBlank(reference)) {
                    return Optional.of(reference);
                }
            }
            // we use the generic node tree to extract the reference from the group header, available in many MX
            MxNode document = documentNode(mx);
            final MxNode groupHeader = document != null ? document.findFirstByName("GrpHdr") : null;
            if (groupHeader != null) {
                MxNode reference = groupHeader.findFirst("./MsgId");
                if (reference != null && StringUtils.isNotBlank(reference.getValue())) {
                    return Optional.of(reference.getValue());
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<Money> amount(AbstractMessage message) {
        Money money = null;
        if (message.isMX()) {
            AbstractMX mx = (AbstractMX) message;
            MxNode document = documentNode(mx);
            if (isPacs004(mx)) {
                money = getPacs004Amount(document);
            } else if (isPacs(mx)) {
                // catch-all attempt for other pacs messages
                money = getPacsAmount(document);
            } else if (isCamt(mx)) {
                if (mx.getFunctionality() == 29) {
                    money = getCamt29Amount(document);
                } else if (mx.getFunctionality() == 52) {
                    money = getCamt52Amount(document);
                } else if (mx.getFunctionality() == 53) {
                    money = getCamt53Amount(document);
                } else if (mx.getFunctionality() == 54) {
                    money = getCamt54Amount(document);
                } else if (mx.getFunctionality() == 56) {
                    money = getCamt56Amount(document);
                } else if (mx.getFunctionality() == 57) {
                    money = getCamt57Amount(document);
                }
            }
        }
        return Optional.ofNullable(money);
    }

    private Money getCamt29Amount(MxNode document) {
        MxNode amount = document.findFirst("./RsltnOfInvstgtn/CxlDtls/OrgnlPmtInfAndSts/TxInfAndSts/OrgnlInstdAmt");
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    private Money getCamt52Amount(MxNode document) {
        MxNode amount = document.findFirst("./BkToCstmrAcctRpt/Rpt/Bal/Amt");
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    private Money getCamt53Amount(MxNode document) {
        MxNode amount = document.findFirst("./BkToCstmrStmt/Stmt/Bal/Amt");
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    private Money getCamt54Amount(MxNode document) {
        MxNode amount = document.findFirst("./BkToCstmrDbtCdtNtfctn/Ntfctn/Ntry/Amt");
        if (amount == null) {
            amount = document.findFirst("./BkToCstmrDbtCdtNtfctn/Ntfctn/Ntry/NtryDtls/Amt");
        }
        if (amount == null) {
            amount = document.findFirst("./BkToCstmrDbtCdtNtfctn/Ntfctn/Ntry/NtryDtls/TxDtls/Amt");
        }
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    private Money getCamt56Amount(MxNode document) {
        MxNode amount = document.findFirst("./FIToFIPmtCxlReq/Undrlyg/TxInf/OrgnlIntrBkSttlmAmt");
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    private Money getCamt57Amount(MxNode document) {
        MxNode amount = document.findFirst("./NtfctnToRcv/Ntfctn/TtlAmt");
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        if (amount == null) {
            amount = document.findFirst("./NtfctnToRcv/Ntfctn/Itm/Amt");
            if (amount != null && amount.getValue() != null) {
                return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
            }
        }
        return null;
    }

    private Money getPacs004Amount(MxNode document) {
        MxNode amount = document.findFirst("./PmtRtr/GrpHdr/TtlRtrdIntrBkSttlmAmt");
        if (amount == null) {
            amount = document.findFirst("./PmtRtr/TxInf/RtrdIntrBkSttlmAmt");
        }
        if (amount != null && amount.getValue() != null) {
            return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
        }
        return null;
    }

    /**
     * This method can be used to extract the amount from both pacs.008 and pacs.009 messages.
     */
    /*
        pacs 008
            ./FIToFICstmrCdtTrf/GrpHdr/TtlIntrBkSttlmAmt
            ./FIToFICstmrCdtTrf/CdtTrfTxInf/IntrBkSttlmAmt
        new versions pacs 009
            ./FICdtTrf/GrpHdr/TtlIntrBkSttlmAmt
            ./FICdtTrf/CdtTrfTxInf/IntrBkSttlmAmt
        older versions of pacs 009
            ./FinInstnCdtTrf/GrpHdr/TtlIntrBkSttlmAmt
            ./FinInstnCdtTrf/CdtTrfTxInf/IntrBkSttlmAmt
    */
    private Money getPacsAmount(MxNode document) {
        // group header attempt first
        MxNode grpHdrNode = document.findFirstByName("GrpHdr");
        if (grpHdrNode != null) {
            MxNode amount = grpHdrNode.findFirst("./TtlIntrBkSttlmAmt");
            if (amount != null && amount.getValue() != null) {
                return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
            }
        }
        // credit transfer attempt
        MxNode cdtTrfNode = document.findFirstByName("CdtTrfTxInf");
        if (cdtTrfNode != null) {
            MxNode amount = cdtTrfNode.findFirst("./IntrBkSttlmAmt");
            if (amount != null && amount.getValue() != null) {
                return new Money(amount.getAttribute("Ccy"), new BigDecimal(amount.getValue()));
            }
        }
        return null;
    }

    private boolean isPacs004(AbstractMX mx) {
        return StringUtils.equals(mx.getBusinessProcess(), "pacs") && mx.getFunctionality() == 4;
    }

    private boolean isPacs(AbstractMX mx) {
        return StringUtils.equals(mx.getBusinessProcess(), "pacs");
    }

    private boolean isCamt(AbstractMX mx) {
        return StringUtils.equals(mx.getBusinessProcess(), "camt");
    }

    @Override
    public Optional<Calendar> valueDate(AbstractMessage message) {
        Calendar valueDate = null;
        if (message.isMX()) {
            AbstractMX mx = (AbstractMX) message;
            MxNode document = documentNode(mx);
            if (document != null) {
                if (isPacs(mx)) {
                    // catch-all attempt for other pacs messages
                    valueDate = getPacsValueDate(document);
                } else if (isCamt(mx)) {
                    if (mx.getFunctionality() == 52) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt52ValueDate(document);
                    } else if (mx.getFunctionality() == 53) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt53ValueDate(document);
                    } else if (mx.getFunctionality() == 54) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt54ValueDate(document);
                    } else if (mx.getFunctionality() == 56) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt56ValueDate(document);
                    } else if (mx.getFunctionality() == 57) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt57ValueDate(document);
                    } else if (mx.getFunctionality() == 60) {
                        // catch-all attempt for other pacs messages
                        valueDate = getCamt60ValueDate(document);
                    }
                }
            }
        }
        return Optional.ofNullable(valueDate);
    }

    /**
     * This method can be used to extract the value date from both pacs.004, pacs.008 and pacs.009 messages.
     */
    /*
       pacs.004
           ./PmtRtr/GrpHdr/IntrBkSttlmDt
           ./PmtRtr/TxInf/IntrBkSttlmDt
       pacs.008
           ./FIToFICstmrCdtTrf/GrpHdr/IntrBkSttlmDt
           ./FIToFICstmrCdtTrf/CdtTrfTxInf/IntrBkSttlmDt
       new versions pacs 009
           ./FICdtTrf/GrpHdr/SttlmDt
           ./FICdtTrf/CdtTrfTxInf/SttlmDt
       older versions pacs 009
           ./FinInstnCdtTrf/GrpHdr/IntrBkSttlmDt
           ./FinInstnCdtTrf/CdtTrfTxInf/IntrBkSttlmDt
    */
    private Calendar getPacsValueDate(MxNode document) {
        MxNode date = document.findFirstByName("IntrBkSttlmDt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCalendar(MxNode date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        try {
            Date parsedDate = sdf.parse(date.getValue());
            Calendar cal = Calendar.getInstance();
            cal.setTime(parsedDate);
            return cal;
        } catch (ParseException e) {
            log.fine("Error parsing MX date: " + e.getMessage());
            return null;
        }
    }

    private Calendar getCamt52ValueDate(MxNode document) {
        MxNode date = document.findFirst("./BkToCstmrAcctRpt/Rpt/Bal/Dt/Dt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCamt53ValueDate(MxNode document) {
        MxNode date = document.findFirst("./BkToCstmrStmt/Stmt/Bal/Dt/Dt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCamt54ValueDate(MxNode document) {
        MxNode date = document.findFirst("./BkToCstmrDbtCdtNtfctn/Ntfctn/Ntry/NtryDtls/TxDtls/RltdDts/IntrBkSttlmDt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCamt56ValueDate(MxNode document) {
        MxNode date = document.findFirst("./FIToFIPmtCxlReq/Undrlyg/TxInf/OrgnlIntrBkSttlmDt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCamt57ValueDate(MxNode document) {
        MxNode date = document.findFirst("./NtfctnToRcv/Ntfctn/XpctdValDt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    private Calendar getCamt60ValueDate(MxNode document) {
        MxNode date = document.findFirst("./FIToFIPmtCxlReq/Undrlyg/TxInf/OrgnlIntrBkSttlmDt");
        if (date != null) {
            return getCalendar(date);
        }
        return null;
    }

    @Override
    public Optional<Calendar> tradeDate(AbstractMessage message) {
        return Optional.empty();
    }

    /**
     * Computes an MD5 checksum of the full MX message XML content after canonicalization.
     *
     * <p>Since 10.4.1 the canonical form is built straight from the message model, without serializing and parsing
     * the XML again, unless {@link #canonicalizeXml(String)} is overridden. The result is the same.
     *
     * <p>Canonicalization normalizes whitespace and line endings to ensure consistent checksums
     * for logically equivalent XML regardless of formatting differences.
     *
     * @param message the MX message to compute the checksum for
     * @return the MD5 checksum string, or null if the message is not MX or has no content
     * @since 10.3.5
     */
    @Override
    public String checksum(AbstractMessage message) {
        if (!message.isMX()) {
            return null;
        }
        AbstractMX mx = (AbstractMX) message;
        if (DEFAULT_CANONICALIZATION.get(getClass())) {
            String canonical = MxNodeBuilder.messageCanonicalString(mx);
            if (canonical != null) {
                return SwiftMessageUtils.md5(canonical);
            }
        }
        // customized canonical form, or the model could not be marshalled: go through the serialized XML
        String xml = mx.message();
        if (StringUtils.isBlank(xml)) {
            return null;
        }
        String canonicalized = canonicalizeXml(xml);
        return canonicalized != null ? SwiftMessageUtils.md5(canonicalized) : null;
    }

    /**
     * Computes an MD5 checksum of the MX Document element only (excluding AppHdr) after canonicalization.
     *
     * <p>Since 10.4.1 the canonical form is built straight from the message model, without serializing and parsing
     * the XML again, unless {@link #canonicalizeXml(String)} is overridden. The result is the same.
     *
     * <p>Canonicalization normalizes whitespace and line endings to ensure consistent checksums
     * for logically equivalent XML regardless of formatting differences.
     *
     * @param message the MX message to compute the checksum for
     * @return the MD5 checksum string, or null if the message is not MX or has no Document content
     * @since 10.3.5
     */
    @Override
    public String checksumBody(AbstractMessage message) {
        if (!message.isMX()) {
            return null;
        }
        AbstractMX mx = (AbstractMX) message;
        if (DEFAULT_CANONICALIZATION.get(getClass())) {
            MxNode root = MxNodeBuilder.documentNode(mx);
            if (root != null) {
                return SwiftMessageUtils.md5(root.toCanonicalString());
            }
        }
        // customized canonical form, or the model could not be marshalled: go through the serialized XML
        String document = mx.document();
        if (StringUtils.isBlank(document)) {
            return null;
        }
        String canonicalized = canonicalizeXml(document);
        return canonicalized != null ? SwiftMessageUtils.md5(canonicalized) : null;
    }

    /**
     * Generic node tree of the message Document, built straight from the model and reused within an open
     * {@link MxMetadataScope}; falls back to parsing the serialized Document when the model cannot be marshalled.
     */
    private static MxNode documentNode(AbstractMX mx) {
        MxNode document = MxNodeBuilder.documentNode(mx);
        return document != null ? document : MxNode.parse(mx.document());
    }

    /**
     * Builds a canonical string representation of the XML by parsing it into an {@link MxNode} tree
     * and serializing element local names, attributes sorted by name and text values without whitespace,
     * namespace prefixes or namespace declarations. This produces a consistent checksum for semantically
     * equivalent XML documents regardless of formatting, namespace prefix choices, or attribute ordering.
     *
     * <p>This is not full W3C C14N canonicalization, but sufficient for duplicate detection purposes.
     *
     * <p>Since 10.4.1 the default checksums do not go through this method: the same canonical form is produced from
     * the model directly. A subclass overriding this method keeps the serialized XML path, so the override applies.
     *
     * @param xml the XML string to canonicalize
     * @return the canonical string representation, or null if the XML cannot be parsed
     * @see MxNode#toCanonicalString()
     */
    protected String canonicalizeXml(String xml) {
        if (xml == null) {
            return null;
        }
        MxNode root = MxNode.parse(xml);
        if (root == null) {
            return null;
        }
        return root.toCanonicalString();
    }
}
