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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.prowidesoftware.swift.model.AbstractMessage;
import com.prowidesoftware.swift.model.MessageMetadataStrategy;
import com.prowidesoftware.swift.model.MessageParty;
import com.prowidesoftware.swift.model.Money;
import com.prowidesoftware.swift.model.MxSwiftMessage;
import com.prowidesoftware.swift.model.SwiftMessageUtils;
import java.time.OffsetDateTime;
import java.util.Calendar;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class DefaultMxMetadataStrategyTest {

    private static final String PACS008 = "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\">"
            + "<FIToFICstmrCdtTrf>"
            + "<GrpHdr><MsgId>M1</MsgId><CreDtTm>2024-01-01T10:00:00</CreDtTm><NbOfTxs>1</NbOfTxs></GrpHdr>"
            + "<CdtTrfTxInf><PmtId><EndToEndId>E1</EndToEndId></PmtId>"
            + "<IntrBkSttlmAmt Ccy=\"USD\">1000.50</IntrBkSttlmAmt>"
            + "</CdtTrfTxInf></FIToFICstmrCdtTrf></Document>";

    /** A subclass customizing the canonical form keeps driving both checksums, as before 10.4.1 */
    @Test
    void overriddenCanonicalizationStillAppliesToChecksums() {
        DefaultMxMetadataStrategy custom = new DefaultMxMetadataStrategy() {
            @Override
            protected String canonicalizeXml(String xml) {
                return xml.contains("AppHdr") ? "full" : "body";
            }
        };
        AbstractMX mx = AbstractMX.parse(PACS008);
        assertNotNull(mx);
        assertEquals(SwiftMessageUtils.md5("body"), custom.checksum(mx));
        assertEquals(SwiftMessageUtils.md5("body"), custom.checksumBody(mx));
    }

    /**
     * Inside a metadata scope the node tree of a message is built once and reused by every strategy call, so a
     * change to the model inside the scope is not seen; outside the scope every call reflects the model.
     */
    @Test
    void metadataScopeReusesTheTreeOfTheSameMessage() {
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy();
        MxPacs00800108 mx = (MxPacs00800108) AbstractMX.parse(PACS008);
        assertNotNull(mx);

        String outside = strategy.checksumBody(mx);
        mx.getFIToFICstmrCdtTrf().getGrpHdr().setMsgId("M2");
        assertNotEquals(outside, strategy.checksumBody(mx), "outside a scope every call reflects the model");

        try (MxMetadataScope scope = MxMetadataScope.open()) {
            String first = strategy.checksumBody(mx);
            assertEquals("M2", strategy.reference(mx).orElse(null));
            mx.getFIToFICstmrCdtTrf().getGrpHdr().setMsgId("M3");
            assertEquals(first, strategy.checksumBody(mx), "inside the scope the tree is reused");
            assertEquals("M2", strategy.reference(mx).orElse(null), "inside the scope the tree is reused");
        }
        assertEquals("M3", strategy.reference(mx).orElse(null), "after the scope the model is read again");
    }

    @Test
    void metadataScopeIsPerMessage() {
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy();
        AbstractMX one = AbstractMX.parse(PACS008);
        AbstractMX two = AbstractMX.parse(PACS008.replace("M1", "M2"));
        try (MxMetadataScope scope = MxMetadataScope.open()) {
            assertEquals("M1", strategy.reference(one).orElse(null));
            assertEquals("M2", strategy.reference(two).orElse(null));
            assertEquals("M1", strategy.reference(one).orElse(null));
        }
    }

    /**
     * MxSwiftMessage runs every strategy call of one message inside a single metadata scope, which is what lets
     * the default strategy build the node tree once instead of once per metadata.
     */
    @Test
    void mxSwiftMessageRunsTheStrategyInsideOneMetadataScope() {
        boolean[] seen = new boolean[2];
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy() {
            @Override
            public Optional<String> reference(AbstractMessage message) {
                seen[0] = MxMetadataScope.current() != null;
                return super.reference(message);
            }

            @Override
            public String checksumBody(AbstractMessage message) {
                seen[1] = MxMetadataScope.current() != null;
                return super.checksumBody(message);
            }
        };
        MxSwiftMessage msg = new MxSwiftMessage(PACS008, strategy);
        assertEquals("M1", msg.getReference());
        assertTrue(seen[0], "reference not called inside a metadata scope");
        assertTrue(seen[1], "checksumBody not called inside a metadata scope");
        assertEquals(null, MxMetadataScope.current(), "scope not closed after the extraction");
    }

    /**
     * A message built from a model hands that same model to the strategy, instead of serializing it and parsing it
     * back only to extract the metadata.
     */
    @Test
    void mxSwiftMessageFromModelHandsTheModelToTheStrategy() {
        AbstractMX[] seen = new AbstractMX[1];
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy() {
            @Override
            public Optional<String> reference(AbstractMessage message) {
                seen[0] = (AbstractMX) message;
                return super.reference(message);
            }
        };
        AbstractMX mx = AbstractMX.parse(PACS008);
        MxSwiftMessage msg = new MxSwiftMessage(mx, strategy);
        assertSame(mx, seen[0], "the strategy should receive the model the message was built from");
        assertEquals("M1", msg.getReference());

        AbstractMX other = AbstractMX.parse(PACS008.replace("M1", "M2"));
        msg.updateFromModel(other, strategy);
        assertSame(other, seen[0], "the strategy should receive the model the message was updated from");
        assertEquals("M2", msg.getReference());
    }

    @Test
    void defaultChecksumsMatchTheCanonicalFormOfTheSerializedMessage() {
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy();
        AbstractMX mx = AbstractMX.parse(PACS008);
        assertNotNull(mx);
        String expected = SwiftMessageUtils.md5(
                com.prowidesoftware.swift.model.MxNode.parse(mx.document()).toCanonicalString());
        assertEquals(expected, strategy.checksum(mx));
        assertEquals(expected, strategy.checksumBody(mx));
    }

    private static final String FEDWIRE_PACS008 = "<Envelope xmlns=\"urn:swift:xsd:envelope\">"
            + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.03\">"
            + "<Fr><FIId><FinInstnId><ClrSysMmbId><MmbId>DEMONY001</MmbId></ClrSysMmbId></FinInstnId></FIId></Fr>"
            + "<To><FIId><FinInstnId><ClrSysMmbId><MmbId>FRBFWFUND</MmbId></ClrSysMmbId></FinInstnId></FIId></To>"
            + "<BizMsgIdr>20260930DEMONY01062945</BizMsgIdr><MsgDefIdr>pacs.008.001.08</MsgDefIdr>"
            + "<BizSvc>TEST</BizSvc><CreDt>2026-09-30T20:31:20Z</CreDt></AppHdr>"
            + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\"><FIToFICstmrCdtTrf>"
            + "<GrpHdr><MsgId>20260930DEMONY01062945</MsgId><CreDtTm>2026-09-30T20:31:20Z</CreDtTm>"
            + "<NbOfTxs>1</NbOfTxs><SttlmInf><SttlmMtd>CLRG</SttlmMtd><ClrSys><Cd>FDW</Cd></ClrSys></SttlmInf></GrpHdr>"
            + "<CdtTrfTxInf><PmtId><EndToEndId>E2E1</EndToEndId></PmtId>"
            + "<IntrBkSttlmAmt Ccy=\"USD\">1265000.00</IntrBkSttlmAmt><IntrBkSttlmDt>2026-09-30</IntrBkSttlmDt>"
            + "<ChrgBr>SLEV</ChrgBr>"
            + "<InstgAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>026099817</MmbId>"
            + "</ClrSysMmbId></FinInstnId></InstgAgt>"
            + "<InstdAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>121099631</MmbId>"
            + "</ClrSysMmbId></FinInstnId></InstdAgt>"
            + "<Dbtr><Nm>Hudson Valley Apparel Co</Nm></Dbtr>"
            + "<DbtrAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>026099817</MmbId>"
            + "</ClrSysMmbId></FinInstnId></DbtrAgt>"
            + "<CdtrAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>121099631</MmbId>"
            + "</ClrSysMmbId></FinInstnId></CdtrAgt>"
            + "<Cdtr><Nm>Baypoint Semiconductor Corp</Nm></Cdtr>"
            + "</CdtTrfTxInf></FIToFICstmrCdtTrf></Document></Envelope>";

    private static String chipsPacs002(String fromMember, String toMember) {
        return "<Envelope xmlns=\"urn:swift:xsd:envelope\">"
                + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.03\">"
                + "<Fr><FIId><FinInstnId><ClrSysMmbId>" + fromMember + "</ClrSysMmbId></FinInstnId></FIId></Fr>"
                + "<To><FIId><FinInstnId><ClrSysMmbId>" + toMember + "</ClrSysMmbId></FinInstnId></FIId></To>"
                + "<BizMsgIdr>260930990100P0000001</BizMsgIdr><MsgDefIdr>pacs.002.001.10</MsgDefIdr>"
                + "<BizSvc>TEST.FV07.RC01.LN01</BizSvc><CreDt>2026-09-30T20:31:20Z</CreDt></AppHdr>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.002.001.10\"><FIToFIPmtStsRpt>"
                + "<GrpHdr><MsgId>260930990100P0000001</MsgId><CreDtTm>2026-09-30T20:31:20Z</CreDtTm></GrpHdr>"
                + "</FIToFIPmtStsRpt></Document></Envelope>";
    }

    private static final String BIC_PACS008 = "<Envelope xmlns=\"urn:swift:xsd:envelope\">"
            + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">"
            + "<Fr><FIId><FinInstnId><BICFI>DEMOUS33XXX</BICFI></FinInstnId></FIId></Fr>"
            + "<To><FIId><FinInstnId><BICFI>BARCGB22XXX</BICFI></FinInstnId></FIId></To>"
            + "<BizMsgIdr>REF1</BizMsgIdr><MsgDefIdr>pacs.008.001.08</MsgDefIdr>"
            + "<BizSvc>swift.cbprplus.02</BizSvc><CreDt>2026-09-30T20:31:20Z</CreDt></AppHdr>"
            + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\"><FIToFICstmrCdtTrf>"
            + "<GrpHdr><MsgId>REF1</MsgId><CreDtTm>2026-09-30T20:31:20Z</CreDtTm><NbOfTxs>1</NbOfTxs>"
            + "<SttlmInf><SttlmMtd>INDA</SttlmMtd></SttlmInf></GrpHdr>"
            + "<CdtTrfTxInf><PmtId><EndToEndId>E2E1</EndToEndId></PmtId>"
            + "<IntrBkSttlmAmt Ccy=\"USD\">100.00</IntrBkSttlmAmt><ChrgBr>SHAR</ChrgBr>"
            + "<InstgAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>026099817</MmbId>"
            + "</ClrSysMmbId></FinInstnId></InstgAgt>"
            + "<InstdAgt><FinInstnId><BICFI>BARCGB22XXX</BICFI></FinInstnId></InstdAgt>"
            + "<Dbtr><Nm>A</Nm></Dbtr><DbtrAgt><FinInstnId><BICFI>DEMOUS33XXX</BICFI></FinInstnId></DbtrAgt>"
            + "<CdtrAgt><FinInstnId><BICFI>BARCGB22XXX</BICFI></FinInstnId></CdtrAgt><Cdtr><Nm>B</Nm></Cdtr>"
            + "</CdtTrfTxInf></FIToFICstmrCdtTrf></Document></Envelope>";

    @Test
    void subTypeIsTheBusinessServiceOfTheHeader() {
        MxSwiftMessage mx = new MxSwiftMessage(BIC_PACS008);
        assertEquals("pacs.008.001.08", mx.getIdentifier());
        assertEquals("swift.cbprplus.02", mx.getSubType());

        // cleared when the message is updated to one without business service
        mx.updateFromXML(BIC_PACS008.replace("<BizSvc>swift.cbprplus.02</BizSvc>", ""));
        assertNull(mx.getSubType());

        // and null without header
        String documentOnly =
                BIC_PACS008.substring(BIC_PACS008.indexOf("<Document"), BIC_PACS008.indexOf("</Envelope>"));
        assertNull(new MxSwiftMessage(documentOnly).getSubType());
    }

    @Test
    void clearingMemberIdentificationIsDisabledByDefault() {
        MxSwiftMessage mx = new MxSwiftMessage(FEDWIRE_PACS008);
        assertNull(mx.getSender());
        assertNull(mx.getReceiver());
        assertNull(mx.getSenderScheme());
        assertNull(mx.getReceiverScheme());
        assertEquals("TEST", mx.getSubType());
    }

    @Test
    void clearingMemberIdentificationFromTheAgentsIsPreferredToTheHeader() {
        // Fedwire header parties are connection ids, and the receiver is always the Federal Reserve
        MxSwiftMessage mx = new MxSwiftMessage(
                FEDWIRE_PACS008, new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        assertEquals(MessageParty.of("USABA", "026099817"), mx.senderParty());
        assertEquals(MessageParty.of("USABA", "121099631"), mx.receiverParty());
    }

    @Test
    void clearingMemberIdentificationFromTheHeaderWhenTheDocumentHasNoAgents() {
        MxSwiftMessage mx = new MxSwiftMessage(
                chipsPacs002(
                        "<ClrSysId><Cd>USPID</Cd></ClrSysId><MmbId>9901</MmbId>",
                        "<ClrSysId><Prtry>CHIPSUID</Prtry></ClrSysId><MmbId>123456</MmbId>"),
                new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        assertEquals("9901", mx.getSender());
        assertEquals("USPID", mx.getSenderScheme());
        assertEquals("123456", mx.getReceiver());
        assertEquals("CHIPSUID", mx.getReceiverScheme());
    }

    @Test
    void clearingMemberIdentificationWithoutSchemeOrTooLongIsNotUsed() {
        MxSwiftMessage mx = new MxSwiftMessage(
                chipsPacs002("<MmbId>9901</MmbId>", "<ClrSysId><Cd>CNAPS</Cd></ClrSysId><MmbId>1234567890123</MmbId>"),
                new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        // no clearing system: a party without scheme is a BIC, so the bare member id is not kept
        assertNull(mx.getSender());
        assertNull(mx.getSenderScheme());
        // 13 characters do not fit the receiver attribute
        assertNull(mx.getReceiver());
        assertNull(mx.getReceiverScheme());
    }

    @Test
    void subTypeIsTakenFromTheHeaderWhenTheDocumentIsNotParsedIntoAModel() {
        // a version of the message with no model class
        String unknownVersion = BIC_PACS008.replace("pacs.008.001.08", "pacs.008.001.99");
        MxSwiftMessage mx = new MxSwiftMessage(unknownVersion);
        assertEquals("pacs.008.001.99", mx.getIdentifier());
        assertEquals("swift.cbprplus.02", mx.getSubType());

        // and it does not outlive an update to such a message
        MxSwiftMessage updated = new MxSwiftMessage(BIC_PACS008);
        updated.updateFromXML(unknownVersion.replace("<BizSvc>swift.cbprplus.02</BizSvc>", ""));
        assertEquals("pacs.008.001.99", updated.getIdentifier());
        assertNull(updated.getSubType());
    }

    @Test
    void clearingMemberIdentificationOfAnAgentWithBicIsNotUsed() {
        // no BIC in the header, and an instructing agent identified by both a BIC and a member identification
        String xml = FEDWIRE_PACS008.replace(
                "<InstgAgt><FinInstnId><ClrSysMmbId>", "<InstgAgt><FinInstnId><BICFI>CCCCUS33XXX</BICFI><ClrSysMmbId>");
        MxSwiftMessage mx =
                new MxSwiftMessage(xml, new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        // as without the option: the BIC of the agent is not replaced by its member identification
        assertEquals(new MxSwiftMessage(xml).getSender(), mx.getSender());
        assertNull(mx.getSenderScheme());
        // the instructed agent has no BIC
        assertEquals("121099631", mx.getReceiver());
        assertEquals("USABA", mx.getReceiverScheme());
    }

    @Test
    void bicExtractedFromTheDocumentIsKeptWhenClearingMemberIdentificationIsEnabled() {
        // no header: the sender is the BIC of the instructing agent of the group header
        String documentOnly = "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\"><FIToFICstmrCdtTrf>"
                + "<GrpHdr><MsgId>REF1</MsgId><CreDtTm>2026-09-30T20:31:20Z</CreDtTm><NbOfTxs>1</NbOfTxs>"
                + "<SttlmInf><SttlmMtd>CLRG</SttlmMtd></SttlmInf>"
                + "<InstgAgt><FinInstnId><BIC>AAAAUS33XXX</BIC><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId>"
                + "<MmbId>026099817</MmbId></ClrSysMmbId></FinInstnId></InstgAgt></GrpHdr>"
                + "</FIToFICstmrCdtTrf></Document>";
        MxSwiftMessage withoutOption = new MxSwiftMessage(documentOnly);
        MxSwiftMessage mx =
                new MxSwiftMessage(documentOnly, new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        assertEquals("AAAAUS33XXX", withoutOption.getSender());
        assertEquals("AAAAUS33XXX", mx.getSender());
        assertNull(mx.getSenderScheme());
    }

    @Test
    void clearingMemberIdentificationOnlyForThePartyWithoutHeaderBic() {
        // the header has a sender BIC and no receiver BIC
        String xml = FEDWIRE_PACS008.replace(
                "<Fr><FIId><FinInstnId><ClrSysMmbId><MmbId>DEMONY001</MmbId></ClrSysMmbId></FinInstnId></FIId></Fr>",
                "<Fr><FIId><FinInstnId><BICFI>AAAAUS33XXX</BICFI></FinInstnId></FIId></Fr>");
        MxSwiftMessage mx =
                new MxSwiftMessage(xml, new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        assertEquals("AAAAUS33XXX", mx.getSender());
        assertNull(mx.getSenderScheme());
        assertEquals("121099631", mx.getReceiver());
        assertEquals("USABA", mx.getReceiverScheme());
    }

    @Test
    void headerBicIsKeptWhenClearingMemberIdentificationIsEnabled() {
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy().setClearingMemberIdentification(true);
        MxSwiftMessage mx = new MxSwiftMessage(BIC_PACS008, strategy);
        assertEquals(MessageParty.bic("DEMOUS33XXX"), mx.senderParty());
        assertEquals(MessageParty.bic("BARCGB22XXX"), mx.receiverParty());

        // a message updated from a member identification to a BIC drops the scheme
        MxSwiftMessage updated = new MxSwiftMessage(FEDWIRE_PACS008, strategy);
        assertEquals("USABA", updated.getSenderScheme());
        updated.updateFromXML(BIC_PACS008, null, strategy);
        assertEquals("DEMOUS33XXX", updated.getSender());
        assertNull(updated.getSenderScheme());
        assertNull(updated.getReceiverScheme());
    }

    @Test
    void strategyOverridingSenderOnlyKeepsWorking() {
        // a strategy written before senderParty and receiverParty existed
        DefaultMxMetadataStrategy legacy = new DefaultMxMetadataStrategy() {
            @Override
            public Optional<String> sender(AbstractMessage message) {
                return Optional.of("LEGACYSENDER");
            }
        };
        MxSwiftMessage mx = new MxSwiftMessage(BIC_PACS008, legacy);
        assertEquals("LEGACYSENDER", mx.getSender());
        assertNull(mx.getSenderScheme());
        assertEquals("BARCGB22XXX", mx.getReceiver());
    }

    private static final String CAMT054_RELATED_AGENT = "<Envelope xmlns=\"urn:swift:xsd:envelope\">"
            + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">"
            + "<Fr><FIId><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USPID</Cd></ClrSysId><MmbId>9901</MmbId>"
            + "</ClrSysMmbId></FinInstnId></FIId></Fr>"
            + "<To><FIId><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USPID</Cd></ClrSysId><MmbId>9902</MmbId>"
            + "</ClrSysMmbId></FinInstnId></FIId></To>"
            + "<BizMsgIdr>NTF1</BizMsgIdr><MsgDefIdr>camt.054.001.08</MsgDefIdr>"
            + "<CreDt>2026-09-30T20:31:20Z</CreDt></AppHdr>"
            + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:camt.054.001.08\"><BkToCstmrDbtCdtNtfctn>"
            + "<GrpHdr><MsgId>NTF1</MsgId><CreDtTm>2026-09-30T20:31:20Z</CreDtTm></GrpHdr>"
            + "<Ntfctn><Id>N1</Id><Acct><Id><Othr><Id>123</Id></Othr></Id></Acct>"
            + "<Ntry><Amt Ccy=\"USD\">10.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts>"
            + "<BkTxCd><Prtry><Cd>X</Cd></Prtry></BkTxCd><NtryDtls><TxDtls><RltdAgts>"
            + "<InstgAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>026099817</MmbId>"
            + "</ClrSysMmbId></FinInstnId></InstgAgt>"
            + "<InstdAgt><FinInstnId><ClrSysMmbId><ClrSysId><Cd>USABA</Cd></ClrSysId><MmbId>121099631</MmbId>"
            + "</ClrSysMmbId></FinInstnId></InstdAgt>"
            + "</RltdAgts></TxDtls></NtryDtls></Ntry></Ntfctn></BkToCstmrDbtCdtNtfctn></Document></Envelope>";

    @Test
    void clearingMemberIdentificationIgnoresTheAgentsOfASingleTransaction() {
        // the related agents of a camt entry are counterparties of one booked transaction, not the message parties
        MxSwiftMessage mx = new MxSwiftMessage(
                CAMT054_RELATED_AGENT, new DefaultMxMetadataStrategy().setClearingMemberIdentification(true));
        assertEquals("camt.054.001.08", mx.getIdentifier());
        assertEquals(MessageParty.of("USPID", "9901"), mx.senderParty());
        assertEquals(MessageParty.of("USPID", "9902"), mx.receiverParty());
    }

    @Test
    void clearingMemberIdentificationDoesNotOutliveAnUpdate() {
        DefaultMxMetadataStrategy memberStrategy =
                new DefaultMxMetadataStrategy().setClearingMemberIdentification(true);

        // updated with the default strategy, which does not extract member identifications
        MxSwiftMessage mx = new MxSwiftMessage(FEDWIRE_PACS008, memberStrategy);
        assertEquals("USABA", mx.getSenderScheme());
        mx.updateFromXML(FEDWIRE_PACS008);
        assertNull(mx.getSender());
        assertNull(mx.getSenderScheme());
        assertNull(mx.getReceiver());
        assertNull(mx.getReceiverScheme());

        // updated to a message whose member identification is not usable
        mx = new MxSwiftMessage(FEDWIRE_PACS008, memberStrategy);
        mx.updateFromXML(FEDWIRE_PACS008.replace("026099817", "0260998170000"), null, memberStrategy);
        assertNull(mx.getSender());
        assertNull(mx.getSenderScheme());
        assertEquals(MessageParty.of("USABA", "121099631"), mx.receiverParty());

        // updated to a version with no model class, where the strategy cannot run
        mx = new MxSwiftMessage(FEDWIRE_PACS008, memberStrategy);
        mx.updateFromXML(FEDWIRE_PACS008.replace("pacs.008.001.08", "pacs.008.001.99"), null, memberStrategy);
        assertNull(mx.getSender());
        assertNull(mx.getSenderScheme());
        assertNull(mx.getReceiver());
        assertNull(mx.getReceiverScheme());

        // a BIC sender is replaced as before
        mx = new MxSwiftMessage(FEDWIRE_PACS008, memberStrategy);
        mx.updateFromXML(BIC_PACS008, null, memberStrategy);
        assertEquals(MessageParty.bic("DEMOUS33XXX"), mx.senderParty());
        assertEquals(MessageParty.bic("BARCGB22XXX"), mx.receiverParty());
    }

    @Test
    void subTypeOfACustomStrategyIsTheSameWithAndWithoutModel() {
        MessageMetadataStrategy custom = new MessageMetadataStrategy() {
            @Override
            public Optional<String> reference(AbstractMessage message) {
                return Optional.empty();
            }

            @Override
            public Optional<Money> amount(AbstractMessage message) {
                return Optional.empty();
            }

            @Override
            public Optional<Calendar> valueDate(AbstractMessage message) {
                return Optional.empty();
            }

            @Override
            public Optional<Calendar> tradeDate(AbstractMessage message) {
                return Optional.empty();
            }
        };
        assertNull(new MxSwiftMessage(BIC_PACS008, custom).getSubType());
        assertNull(new MxSwiftMessage(BIC_PACS008.replace("pacs.008.001.08", "pacs.008.001.99"), custom).getSubType());
    }

    @Test
    void clearingMemberIdentificationWithAHeaderThatCannotBeMarshalled() {
        AbstractMX mx = AbstractMX.parse(chipsPacs002(
                "<ClrSysId><Cd>USPID</Cd></ClrSysId><MmbId>9901</MmbId>",
                "<ClrSysId><Cd>USPID</Cd></ClrSysId><MmbId>9902</MmbId>"));
        assertNotNull(mx);
        mx.setAppHdr(new AppHdr() {
            public String from() {
                return null;
            }

            public String to() {
                return null;
            }

            public String reference() {
                return null;
            }

            public String messageName() {
                return null;
            }

            public String serviceName() {
                return null;
            }

            public boolean duplicate() {
                return false;
            }

            public OffsetDateTime creationDate() {
                return null;
            }

            public void setCreationDate(boolean overwrite) {}

            public String xml(MxWriteParams params) {
                // as AppHdr implementations do on an unexpected marshalling error
                return null;
            }

            public Element element() {
                return null;
            }
        });
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy().setClearingMemberIdentification(true);
        assertEquals(Optional.empty(), strategy.senderParty(mx));
        assertEquals(Optional.empty(), strategy.receiverParty(mx));
    }
}
