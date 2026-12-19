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

import static org.junit.jupiter.api.Assertions.*;

import com.prowidesoftware.swift.model.mx.AbstractMX;
import com.prowidesoftware.swift.model.mx.BusinessAppHdrV02;
import com.prowidesoftware.swift.model.mx.DefaultMxMetadataStrategy;
import com.prowidesoftware.swift.model.mx.JaxbContextCache;
import com.prowidesoftware.swift.model.mx.JaxbContextLoader;
import com.prowidesoftware.swift.model.mx.MxWriteConfiguration;
import com.prowidesoftware.swift.utils.Lib;
import jakarta.xml.bind.JAXBContext;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 *
 */
public class MxSwiftMessageTest {

    /**
     * Building a message from XML parses the header once, for the sender, receiver and identification, and hands it
     * to the model given to the metadata strategy; it is not parsed again for the type identification nor when the
     * Document is parsed. Observed through the JAXB context requests of the header class.
     */
    @Test
    void headerIsParsedOncePerMessage() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<RequestPayload>"
                + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">"
                + "<Fr><FIId><FinInstnId><BICFI>AAAAUSXXXXX</BICFI></FinInstnId></FIId></Fr>"
                + "<To><FIId><FinInstnId><BICFI>BBBBUSXXXXX</BICFI></FinInstnId></FIId></To>"
                + "<BizMsgIdr>B1</BizMsgIdr><MsgDefIdr>pacs.008.001.08</MsgDefIdr><BizSvc>swift.cbprplus.02</BizSvc>"
                + "<CreDt>2024-01-01T10:00:00Z</CreDt>"
                + "</AppHdr>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\"><FIToFICstmrCdtTrf>"
                + "<GrpHdr><MsgId>M1</MsgId><CreDtTm>2024-01-01T10:00:00</CreDtTm><NbOfTxs>1</NbOfTxs></GrpHdr>"
                + "<CdtTrfTxInf><IntrBkSttlmAmt Ccy=\"USD\">1000.50</IntrBkSttlmAmt></CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf></Document>"
                + "</RequestPayload>";
        Map<Class<?>, Integer> contextRequests = new HashMap<>();
        JaxbContextCache counting = (messageClass, classes) -> {
            contextRequests.merge(messageClass, 1, Integer::sum);
            return JAXBContext.newInstance(classes);
        };

        // the counting cache replaces the process-wide JAXB context cache, so this test relies on the sequential
        // test execution of this module: a parallel parse on another thread would be counted here too
        JaxbContextCache previous = JaxbContextLoader.INSTANCE.getCacheImpl();
        JaxbContextLoader.INSTANCE.setCacheImpl(counting);
        MxSwiftMessage msg;
        try {
            msg = new MxSwiftMessage(xml);
        } finally {
            JaxbContextLoader.INSTANCE.setCacheImpl(previous);
        }

        assertEquals("AAAAUSXXXXX", msg.getSender());
        assertEquals("BBBBUSXXXXX", msg.getReceiver());
        assertEquals("B1", msg.getReference());
        assertEquals("swift.cbprplus.02", msg.getMxId().getBusinessService().orElse(null));
        assertEquals(new BigDecimal("1000.50"), msg.getAmount());
        assertNotNull(msg.getChecksum());
        assertEquals(1, contextRequests.get(BusinessAppHdrV02.class), "header parses: " + contextRequests);
    }

    @Test
    void headerWithoutNamespaceAndInvalidXmlDeclarationStillDrivesTheMetadata() {
        String xml = "<?xml version=\"\"?>"
                + "<RequestPayload>"
                + "<AppHdr>"
                + "<Fr><FIId><FinInstnId><BICFI>AAAAUSXXXXX</BICFI></FinInstnId></FIId></Fr>"
                + "<To><FIId><FinInstnId><BICFI>BBBBUSXXXXX</BICFI></FinInstnId></FIId></To>"
                + "<BizMsgIdr>B1</BizMsgIdr><MsgDefIdr>pacs.008.001.08</MsgDefIdr>"
                + "<CreDt>2024-01-01T10:00:00Z</CreDt>"
                + "</AppHdr>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\"><FIToFICstmrCdtTrf>"
                + "<GrpHdr><MsgId>M1</MsgId><CreDtTm>2024-01-01T10:00:00</CreDtTm><NbOfTxs>1</NbOfTxs></GrpHdr>"
                + "<CdtTrfTxInf><IntrBkSttlmAmt Ccy=\"USD\">1000.50</IntrBkSttlmAmt></CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf></Document>"
                + "</RequestPayload>";

        MxSwiftMessage msg = new MxSwiftMessage(xml);

        assertEquals("B1", msg.getReference(), "reference comes from the header, not from the GrpHdr");
        assertEquals("AAAAUSXXXXX", msg.getSender());
        assertEquals("BBBBUSXXXXX", msg.getReceiver());
        assertNotEquals(msg.getChecksumBody(), msg.getChecksum(), "checksum covers the header too");
    }

    @Test
    public void testRead() throws IOException {
        File f = File.createTempFile("mx_", ".xml");
        MxSwiftMessage mx = new MxSwiftMessage(f);
        Assertions.assertEquals(mx.getMessage(), "");
        f.deleteOnExit();
    }

    @Test
    public void testConstructorFromFile() throws IOException {
        File f = File.createTempFile("mx_", ".xml");
        FileOutputStream fos = new FileOutputStream(f);
        fos.write("<?xml version=\"1.0\" ?>".getBytes(StandardCharsets.UTF_8));
        fos.write("<Document/>".getBytes(StandardCharsets.UTF_8));
        fos.close();
        MxSwiftMessage mx = new MxSwiftMessage(f);
        Assertions.assertTrue(StringUtils.contains(mx.getMessage(), "Document"));
        f.deleteOnExit();
    }

    @Test
    public void testMetadataFromGrpHr() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"http://www.six-interbank-clearing.com/de/pacs.008.001.02.ch.01 pacs.008.001.02.ch.01.xsd\">"
                + "<FIToFICstmrCdtTrf>"
                + "	<GrpHdr>"
                + "		<MsgId>MSGID-0001</MsgId>"
                + "		<CreDtTm>2001-12-17T09:30:47Z</CreDtTm>"
                + "		<NbOfTxs>1</NbOfTxs>"
                + "		<IntrBkSttlmDt>2012-01-25</IntrBkSttlmDt>"
                + "		<SttlmInf><SttlmMtd>INDA</SttlmMtd></SttlmInf>"
                + "		<InstgAgt><FinInstnId><BIC>KBBECH20DSZ</BIC></FinInstnId></InstgAgt>"
                + "		<InstdAgt><FinInstnId><BIC>DRESDEF0VNZ</BIC></FinInstnId></InstdAgt>"
                + "	</GrpHdr>"
                + "	<CdtTrfTxInf>"
                + " </CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf>"
                + "</Document>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);
        assertEquals("pacs.008.001.02", mx.getIdentifier());
        assertEquals("KBBECH20DSZ", mx.getSender());
        assertEquals("DRESDEF0VNZ", mx.getReceiver());
        assertEquals("MSGID-0001", mx.getReference());
    }

    @Test
    public void testMetadataFromAppHdr() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<message>"
                + "<AppHdr xmlns=\"urn:swift:xsd:$ahV10\">"
                + "<From>"
                + "	<Type>DN</Type>"
                + " <Id>cn=funds,o=abcdchzzwww,o=swift</Id>"
                + "</From>"
                + "<To>"
                + "	<Type>DN</Type>"
                + "	<Id>cn=funds,o=dcbadeff,o=swift</Id>"
                + "</To>"
                + "	<MsgRef>11308917</MsgRef>"
                + "	<CrDate>2013-12-23T15:50:00</CrDate>"
                + "</AppHdr>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"http://www.six-interbank-clearing.com/de/pacs.008.001.02.ch.01 pacs.008.001.02.ch.01.xsd\">"
                + "<FIToFICstmrCdtTrf>"
                + "	<GrpHdr>"
                + "		<MsgId>MSGID-0001</MsgId>"
                + "		<CreDtTm>2001-12-17T09:30:47Z</CreDtTm>"
                + "		<NbOfTxs>1</NbOfTxs>"
                + "		<IntrBkSttlmDt>2012-01-25</IntrBkSttlmDt>"
                + "		<SttlmInf><SttlmMtd>INDA</SttlmMtd></SttlmInf>"
                + "		<InstgAgt><FinInstnId><BIC>KBBECH20DSZ</BIC></FinInstnId></InstgAgt>"
                + "		<InstdAgt><FinInstnId><BIC>DRESDEF0VNZ</BIC></FinInstnId></InstdAgt>"
                + "	</GrpHdr>"
                + "	<CdtTrfTxInf>"
                + " </CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf>"
                + "</Document>"
                + "</message>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);
        assertEquals("pacs.008.001.02", mx.getIdentifier());
        assertEquals("ABCDCHZZWWW", mx.getSender());
        assertEquals("DCBADEFFXXX", mx.getReceiver());
        assertEquals("11308917", mx.getReference());
    }

    @Test
    public void testUpdateMetadata() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"http://www.six-interbank-clearing.com/de/pacs.008.001.02.ch.01 pacs.008.001.02.ch.01.xsd\">"
                + "<FIToFICstmrCdtTrf>"
                + "	<GrpHdr>"
                // missing reference field on purpose
                + "		<CreDtTm>2001-12-17T09:30:47Z</CreDtTm>"
                + "		<NbOfTxs>1</NbOfTxs>"
                + "		<IntrBkSttlmDt>2012-01-25</IntrBkSttlmDt>"
                + "		<SttlmInf><SttlmMtd>INDA</SttlmMtd></SttlmInf>"
                // missing sender on purpose
                + "		<InstdAgt><FinInstnId><BIC>DRESDEF0VNZ</BIC></FinInstnId></InstdAgt>"
                + "	</GrpHdr>"
                + "	<CdtTrfTxInf>"
                + " </CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf>"
                + "</Document>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);

        // default metadata from message
        assertEquals("pacs.008.001.02", mx.getIdentifier());
        assertNull(mx.getSender()); // not present in XML
        assertEquals("DRESDEF0VNZ", mx.getReceiver());
        assertNull(mx.getReference()); // not present in XML
        assertNull(mx.getCurrency()); // not present in XML and also not handled by default strategy
        assertNull(mx.getAmount()); // not present in XML and also not handled by default strategy

        // manually set some metadata
        mx.setReference("REFERENCE1");
        mx.setCurrency("USD");
        mx.setAmount(new BigDecimal("1"));
        mx.setSender("AAAAUSXXXXX");

        // update from the same XML
        mx.updateFromXML(xml);

        assertEquals("pacs.008.001.02", mx.getIdentifier());
        assertEquals("AAAAUSXXXXX", mx.getSender()); // preserved
        assertEquals("DRESDEF0VNZ", mx.getReceiver());
        assertEquals("REFERENCE1", mx.getReference()); // preserved
        assertEquals("USD", mx.getCurrency()); // preserved
        assertEquals(new BigDecimal("1"), mx.getAmount()); // preserved

        String xmlUpdate = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"http://www.six-interbank-clearing.com/de/pacs.008.001.02.ch.01 pacs.008.001.02.ch.01.xsd\">"
                + "<FIToFICstmrCdtTrf>"
                + "	<GrpHdr>"
                // added reference
                + "		<MsgId>MSGID-0001</MsgId>"
                + "		<CreDtTm>2001-12-17T09:30:47Z</CreDtTm>"
                + "		<NbOfTxs>1</NbOfTxs>"
                + "		<IntrBkSttlmDt>2012-01-25</IntrBkSttlmDt>"
                + "		<SttlmInf><SttlmMtd>INDA</SttlmMtd></SttlmInf>"
                // added sender
                + "		<InstgAgt><FinInstnId><BIC>KBBECH20DSZ</BIC></FinInstnId></InstgAgt>"
                + "		<InstdAgt><FinInstnId><BIC>DRESDEF0VNZ</BIC></FinInstnId></InstdAgt>"
                + "	</GrpHdr>"
                + "	<CdtTrfTxInf>"
                + " </CdtTrfTxInf>"
                + "</FIToFICstmrCdtTrf>"
                + "</Document>";

        // update from changed XML
        mx.updateFromXML(xmlUpdate);

        assertEquals("pacs.008.001.02", mx.getIdentifier());
        assertEquals("KBBECH20DSZ", mx.getSender()); // updated
        assertEquals("DRESDEF0VNZ", mx.getReceiver());
        assertEquals("MSGID-0001", mx.getReference()); // updated
        assertEquals("USD", mx.getCurrency());
        assertEquals(new BigDecimal("1"), mx.getAmount());
    }

    @Test
    public void testMetadataFromDocumentWithoutNamespace() {
        final String xml =
                "<Document><setr.015.001.02><RltdRef><Ref>24512SWI67-IT</Ref><MsgNm>setr.013.001.01</MsgNm></RltdRef><SwtchExctnDtls><DealRef>IT56/89/90</DealRef><OrdrRef>20042402090912</OrdrRef><InvstmtAcctDtls><AcctId><Prtry><Id>A67367Z32-67</Id></Prtry></AcctId></InvstmtAcctDtls><AddtlCshIn Ccy=\"EUR\">200</AddtlCshIn><RedLegDtls><LegId>1</LegId><FinInstrmDtls><Id><ISIN>IT1111111111</ISIN></Id></FinInstrmDtls><UnitsNb><Unit>25</Unit></UnitsNb><NetAmt Ccy=\"EUR\">500</NetAmt><TradDtTm><Dt>2005-11-10</Dt></TradDtTm><PricDtls><Tp><Strd>SWIC</Strd></Tp><Val><Amt Ccy=\"EUR\">20</Amt></Val></PricDtls><CumDvddInd>true</CumDvddInd><PhysDlvryInd>false</PhysDlvryInd></RedLegDtls><SbcptLegDtls><LegId>2</LegId><FinInstrmDtls><Id><ISIN>IT2222222222</ISIN></Id></FinInstrmDtls><UnitsNb><Unit>100</Unit></UnitsNb><NetAmt Ccy=\"EUR\">700</NetAmt><TradDtTm><Dt>2005-11-10</Dt></TradDtTm><PricDtls><Tp><Strd>SWIC</Strd></Tp><Val><Amt Ccy=\"EUR\">7</Amt></Val></PricDtls><CumDvddInd>true</CumDvddInd><PhysDlvryInd>false</PhysDlvryInd></SbcptLegDtls></SwtchExctnDtls></setr.015.001.02></Document>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);
    }

    @Test
    public void testMxId() {
        MxSwiftMessage m = new MxSwiftMessage();
        assertNull(m.getMxId().getBusinessProcess());
        assertNull(m.getMxId().getFunctionality());
        assertNull(m.getMxId().getVariant());
        assertNull(m.getMxId().getVersion());

        String xml =
                "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.02\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"http://www.six-interbank-clearing.com/de/pacs.008.001.02.ch.01 pacs.008.001.02.ch.01.xsd\"></Document>";
        m = new MxSwiftMessage(xml);

        assertEquals(new MxId(MxBusinessProcess.pacs, "008", "001", "02"), m.getMxId());
    }

    @Test
    public void category() {
        MxSwiftMessage mx = new MxSwiftMessage();
        assertEquals("", mx.getCategory());

        mx.setIdentifier("");
        assertEquals("", mx.getCategory());

        mx.setIdentifier("camt.002.002.01");
        assertEquals("camt", mx.getCategory());
    }

    /**
     * Tests the MxSwiftMessage can parse an XML, even if the corresponding AbstractMX subclass is missing
     */
    @Test
    public void testUnrecognizedMessage() {
        String xmlInput = "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:DRAFT6camt.077.001.01\">\n" + "<BllgRpt>\n"
                + "    <MsgHdr>\n"
                + "        <MsgId>12345</MsgId>\n"
                + "        <CreDtTm>2022-05-24T10:29:05+08:00</CreDtTm>\n"
                + "        <ReqTp>\n"
                + "            <Prtry>\n"
                + "                <Id>Tax Invoice for RTGS Billing</Id>\n"
                + "            </Prtry>\n"
                + "        </ReqTp>\n"
                + "    </MsgHdr>\n"
                + "    <BllgRptOrErr>\n"
                + "        <BllgRpt>\n"
                + "            <RgltryData>\n"
                + "                <Invcr>\n"
                + "                    <Nm>The Monetary Authority of Foobar</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <AdrLine>99 Foo Way, FOO Building 012345</AdrLine>\n"
                + "                    </PstlAdr>\n"
                + "                    <Id>\n"
                + "                        <OrgId>\n"
                + "                            <Othr>\n"
                + "                                <Id>M12343076J</Id>\n"
                + "                            </Othr>\n"
                + "                        </OrgId>\n"
                + "                    </Id>\n"
                + "                </Invcr>\n"
                + "                <Invcee>\n"
                + "                    <Nm>FOO BANK OF FOOBAR</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <AdrLine>44 Street Unit 27-01/08 Foobar Hub 012345</AdrLine>\n"
                + "                    </PstlAdr>\n"
                + "                </Invcee>\n"
                + "                <InvcLglStmt>See further information on the RTGS Billing Detail screen</InvcLglStmt>\n"
                + "            </RgltryData>\n"
                + "            <InvcDt>2022-05-24</InvcDt>\n"
                + "            <BllgId>I22/123/0123</BllgId>\n"
                + "            <BllgPrd>\n"
                + "                <FrDt>2022-05-25</FrDt>\n"
                + "                <ToDt>2022-05-25</ToDt>\n"
                + "            </BllgPrd>\n"
                + "            <InvcTtls>\n"
                + "                <Tax>\n"
                + "                    <Rate>7</Rate>\n"
                + "                    <TaxblAmt Ccy=\"SGD\">0.30</TaxblAmt>\n"
                + "                    <Amt Ccy=\"SGD\">0.02</Amt>\n"
                + "                </Tax>\n"
                + "                <TtlInvcAmt Ccy=\"SGD\">0.32</TtlInvcAmt>\n"
                + "                <PmtDueDt>2022-05-24</PmtDueDt>\n"
                + "            </InvcTtls>\n"
                + "            <SvcCtgyTtls>\n"
                + "                <AcctId>\n"
                + "                    <CshAcctId>\n"
                + "                        <Othr>\n"
                + "                            <Id>12340100</Id>\n"
                + "                        </Othr>\n"
                + "                    </CshAcctId>\n"
                + "                </AcctId>\n"
                + "                <TtlInvcAmt Ccy=\"SGD\">0.32</TtlInvcAmt>\n"
                + "                <SvcCtgy>CHAR</SvcCtgy>\n"
                + "            </SvcCtgyTtls>\n"
                + "        </BllgRpt>\n"
                + "    </BllgRptOrErr>\n"
                + "</BllgRpt>\n"
                + "</Document>\n";
        MxSwiftMessage mx = new MxSwiftMessage(xmlInput);
        assertNotNull(mx);
        assertEquals("camt.077.001.01", mx.getIdentifier());

        MxId id = mx.getMxId();
        assertNotNull(id);
        assertEquals(MxBusinessProcess.camt, id.getBusinessProcess());
        assertEquals("077", id.getFunctionality());
        assertEquals("001", id.getVariant());
        assertEquals("01", id.getVersion());
        assertFalse(id.getBusinessService().isPresent());
    }

    @Test
    public void testIdentifierFromAppHdr() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<message>"
                + "<AppHdr> \n"
                + "<Fr> \n"
                + "	<FIId>\n"
                + "		<FinInstnId>\n"
                + "			<BICFI>FOOCUS3NXXX</BICFI>\n"
                + "			<ClrSysMmbId>\n"
                + "				<ClrSysId>\n"
                + "					<Prtry>T2S</Prtry>\n"
                + "				</ClrSysId>\n"
                + "				<MmbId>ADMNUSERLUXCSDT1</MmbId>\n"
                + "			</ClrSysMmbId>\n"
                + "			<Othr>\n"
                + "				<Id>FOOTXE2SXXX</Id>\n"
                + "				</Othr> \n"
                + "		</FinInstnId> \n"
                + "	</FIId> \n"
                + "</Fr> \n"
                + "<To> \n"
                + "	<FIId>\n"
                + "		<FinInstnId>\n"
                + "			<BICFI>ABICUS33</BICFI>\n"
                + "			<Othr>\n"
                + "				<Id>AARBDE5W100</Id>\n"
                + "			</Othr>\n"
                + "		</FinInstnId> \n"
                + "	</FIId> \n"
                + "</To> \n"
                + "<BizMsgIdr>2012111915360885</BizMsgIdr>\n"
                + "<MsgDefIdr>pacs.004.001.02.ch.02</MsgDefIdr> \n"
                + "<BizSvc>CSD</BizSvc> \n"
                + "<CreDt>2015-08-27T08:59:00Z</CreDt>\n"
                + "</AppHdr>"
                + "<Document>"
                + "</Document>"
                + "</message>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);
        assertEquals("pacs.004.001.02", mx.getIdentifier());

        MxId id = mx.getMxId();
        assertNotNull(id);
        assertEquals(MxBusinessProcess.pacs, id.getBusinessProcess());
        assertEquals("004", id.getFunctionality());
        assertEquals("001", id.getVariant());
        assertEquals("02", id.getVersion());
        assertTrue(id.getBusinessService().isPresent());
        assertEquals("CSD", id.getBusinessService().get());
    }

    @Test
    void testUetrExtraction() {
        // pacs.008 message with UETR in PaymentIdentification
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<Envelope xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns=\"urn:swift:xsd:envelope\"\n"
                + "          xsi:schemaLocation=\"urn:swift:xsd:envelope ../../../../Schemas/Translator_envelope.xsd\">\n"
                + "    <AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">\n"
                + "        <Fr>\n"
                + "            <FIId>\n"
                + "                <FinInstnId>\n"
                + "                    <BICFI>FOOWUSXXXXX</BICFI>\n"
                + "                </FinInstnId>\n"
                + "            </FIId>\n"
                + "        </Fr>\n"
                + "        <To>\n"
                + "            <FIId>\n"
                + "                <FinInstnId>\n"
                + "                    <BICFI>FOOEUSXXXXX</BICFI>\n"
                + "                </FinInstnId>\n"
                + "            </FIId>\n"
                + "        </To>\n"
                + "        <BizMsgIdr>DE0007100000 05.08.2020</BizMsgIdr>\n"
                + "        <MsgDefIdr>pacs.008.001.08</MsgDefIdr>\n"
                + "        <BizSvc>swift.cbprplus.03</BizSvc>\n"
                + "        <CreDt>2021-06-28T14:13:21.183+02:00</CreDt>\n"
                + "    </AppHdr>\n"
                + "    <Document xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
                + "              xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\">\n"
                + "        <FIToFICstmrCdtTrf><!--Charges Information should be present-->\n"
                + "            <GrpHdr>\n"
                + "                <MsgId>1234567890</MsgId>\n"
                + "                <CreDtTm>2019-08-12T12:59:26+01:00</CreDtTm>\n"
                + "                <NbOfTxs>1</NbOfTxs>\n"
                + "                <SttlmInf>\n"
                + "                    <SttlmMtd>INGA</SttlmMtd>\n"
                + "                </SttlmInf>\n"
                + "            </GrpHdr>\n"
                + "            <CdtTrfTxInf>\n"
                + "                <PmtId>\n"
                + "                    <InstrId>wS4</InstrId>\n"
                + "                    <EndToEndId>tddt1wofdaT</EndToEndId>\n"
                + "                    <UETR>1f437d32-df83-41ef-b925-34418eb3a988</UETR>\n"
                + "                </PmtId>\n"
                + "                <IntrBkSttlmAmt Ccy=\"USD\">1000.00</IntrBkSttlmAmt>\n"
                + "                <IntrBkSttlmDt>2019-08-13</IntrBkSttlmDt>\n"
                + "                <InstdAmt Ccy=\"EUR\">10010.01</InstdAmt>\n"
                + "                <XchgRate>1000.00</XchgRate>\n"
                + "                <ChrgBr>CRED</ChrgBr>\n"
                + "                <ChrgsInf>\n"
                + "                    <Amt Ccy=\"USD\">10.01</Amt>\n"
                + "                    <Agt>\n"
                + "                        <FinInstnId>\n"
                + "                            <BICFI>FOOHUS33</BICFI>\n"
                + "                        </FinInstnId>\n"
                + "                    </Agt>\n"
                + "                </ChrgsInf>\n"
                + "                <PrvsInstgAgt1>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>ABCDUSXXXXX</BICFI>\n"
                + "                        <ClrSysMmbId>\n"
                + "                            <ClrSysId>\n"
                + "                                <Cd>stri</Cd>\n"
                + "                            </ClrSysId>\n"
                + "                            <MmbId>string</MmbId>\n"
                + "                        </ClrSysMmbId>\n"
                + "                        <LEI>AAAAAAAAAA8888888811</LEI>\n"
                + "                        <Nm>string</Nm>\n"
                + "                        <PstlAdr>\n"
                + "                            <Dept>string</Dept>\n"
                + "                            <SubDept>string</SubDept>\n"
                + "                            <StrtNm>string</StrtNm>\n"
                + "                            <BldgNb>string</BldgNb>\n"
                + "                            <BldgNm>string</BldgNm>\n"
                + "                            <Flr>string</Flr>\n"
                + "                            <PstBx>string</PstBx>\n"
                + "                            <Room>string</Room>\n"
                + "                            <PstCd>string</PstCd>\n"
                + "                            <TwnNm>string</TwnNm>\n"
                + "                            <TwnLctnNm>string</TwnLctnNm>\n"
                + "                            <DstrctNm>string</DstrctNm>\n"
                + "                            <CtrySubDvsn>US</CtrySubDvsn>\n"
                + "                            <Ctry>US</Ctry>\n"
                + "                        </PstlAdr>\n"
                + "                    </FinInstnId>\n"
                + "                </PrvsInstgAgt1>\n"
                + "                <PrvsInstgAgt1Acct>\n"
                + "                    <Id>\n"
                + "                        <IBAN>CH9300762011623852957</IBAN>\n"
                + "                    </Id>\n"
                + "                    <Tp>\n"
                + "                        <Prtry>string</Prtry>\n"
                + "                    </Tp>\n"
                + "                    <Ccy>USD</Ccy>\n"
                + "                    <Nm>string</Nm>\n"
                + "                    <Prxy>\n"
                + "                        <Tp>\n"
                + "                            <Cd>stri</Cd>\n"
                + "                        </Tp>\n"
                + "                        <Id>1234</Id>\n"
                + "                    </Prxy>\n"
                + "                </PrvsInstgAgt1Acct><!-- mandatory since release 2.0 -->\n"
                + "                <InstgAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOWUSXXXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </InstgAgt><!-- mandatory since release 2.0 -->\n"
                + "                <InstdAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOEUSXXXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </InstdAgt>\n"
                + "                <IntrmyAgt1>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOGDE2HXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </IntrmyAgt1>\n"
                + "                <IntrmyAgt2>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOMDEHHXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </IntrmyAgt2>\n"
                + "                <Dbtr>\n"
                + "                    <Nm>ABC Corporation</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <StrtNm>Times Square</StrtNm>\n"
                + "                        <BldgNb>7</BldgNb>\n"
                + "                        <PstCd>NY 10036</PstCd>\n"
                + "                        <TwnNm>New York</TwnNm>\n"
                + "                        <Ctry>US</Ctry>\n"
                + "                    </PstlAdr>\n"
                + "                </Dbtr>\n"
                + "                <DbtrAcct>\n"
                + "                    <Id>\n"
                + "                        <Othr>\n"
                + "                            <Id>1234568400</Id>\n"
                + "                        </Othr>\n"
                + "                    </Id>\n"
                + "                </DbtrAcct>\n"
                + "                <DbtrAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOHUS33</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </DbtrAgt>\n"
                + "                <CdtrAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOWGB21002</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </CdtrAgt>\n"
                + "                <Cdtr>\n"
                + "                    <Nm>QUENTIN</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <StrtNm>Mark Lane</StrtNm>\n"
                + "                        <BldgNb>55</BldgNb>\n"
                + "                        <PstCd>EC3R7NE</PstCd>\n"
                + "                        <TwnNm>London</TwnNm>\n"
                + "                        <Ctry>GB</Ctry>\n"
                + "                    </PstlAdr>\n"
                + "                </Cdtr>\n"
                + "                <CdtrAcct>\n"
                + "                    <Id>\n"
                + "                        <IBAN>GB29NWBK60161331926819</IBAN>\n"
                + "                    </Id>\n"
                + "                </CdtrAcct>\n"
                + "                <RmtInf>\n"
                + "                    <Strd>\n"
                + "                        <RfrdDocInf>\n"
                + "                            <Tp>\n"
                + "                                <CdOrPrtry>\n"
                + "                                    <Cd>CINV</Cd>\n"
                + "                                </CdOrPrtry>\n"
                + "                            </Tp>\n"
                + "                            <Nb>ABCD1234</Nb>\n"
                + "                        </RfrdDocInf>\n"
                + "                    </Strd>\n"
                + "                </RmtInf>\n"
                + "            </CdtTrfTxInf>\n"
                + "        </FIToFICstmrCdtTrf>\n"
                + "    </Document>\n"
                + "</Envelope>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertEquals("1f437d32-df83-41ef-b925-34418eb3a988", mx.getUetr());
    }

    @Test
    void testUetrExtractionMissing() {
        // pacs.008 message without UETR
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<Envelope xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns=\"urn:swift:xsd:envelope\"\n"
                + "          xsi:schemaLocation=\"urn:swift:xsd:envelope ../../../../Schemas/Translator_envelope.xsd\">\n"
                + "    <AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">\n"
                + "        <Fr>\n"
                + "            <FIId>\n"
                + "                <FinInstnId>\n"
                + "                    <BICFI>FOOWUSXXXXX</BICFI>\n"
                + "                </FinInstnId>\n"
                + "            </FIId>\n"
                + "        </Fr>\n"
                + "        <To>\n"
                + "            <FIId>\n"
                + "                <FinInstnId>\n"
                + "                    <BICFI>FOOEUSXXXXX</BICFI>\n"
                + "                </FinInstnId>\n"
                + "            </FIId>\n"
                + "        </To>\n"
                + "        <BizMsgIdr>DE0007100000 05.08.2020</BizMsgIdr>\n"
                + "        <MsgDefIdr>pacs.008.001.08</MsgDefIdr>\n"
                + "        <BizSvc>swift.cbprplus.03</BizSvc>\n"
                + "        <CreDt>2021-06-28T14:13:21.183+02:00</CreDt>\n"
                + "    </AppHdr>\n"
                + "    <Document xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
                + "              xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\">\n"
                + "        <FIToFICstmrCdtTrf><!--Charges Information should be present-->\n"
                + "            <GrpHdr>\n"
                + "                <MsgId>1234567890</MsgId>\n"
                + "                <CreDtTm>2019-08-12T12:59:26+01:00</CreDtTm>\n"
                + "                <NbOfTxs>1</NbOfTxs>\n"
                + "                <SttlmInf>\n"
                + "                    <SttlmMtd>INGA</SttlmMtd>\n"
                + "                </SttlmInf>\n"
                + "            </GrpHdr>\n"
                + "            <CdtTrfTxInf>\n"
                + "                <PmtId>\n"
                + "                    <InstrId>wS4</InstrId>\n"
                + "                    <EndToEndId>tddt1wofdaT</EndToEndId>\n"
                + "                </PmtId>\n"
                + "                <IntrBkSttlmAmt Ccy=\"USD\">1000.00</IntrBkSttlmAmt>\n"
                + "                <IntrBkSttlmDt>2019-08-13</IntrBkSttlmDt>\n"
                + "                <InstdAmt Ccy=\"EUR\">10010.01</InstdAmt>\n"
                + "                <XchgRate>1000.00</XchgRate>\n"
                + "                <ChrgBr>CRED</ChrgBr>\n"
                + "                <ChrgsInf>\n"
                + "                    <Amt Ccy=\"USD\">10.01</Amt>\n"
                + "                    <Agt>\n"
                + "                        <FinInstnId>\n"
                + "                            <BICFI>FOOHUS33</BICFI>\n"
                + "                        </FinInstnId>\n"
                + "                    </Agt>\n"
                + "                </ChrgsInf>\n"
                + "                <PrvsInstgAgt1>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>ABCDUSXXXXX</BICFI>\n"
                + "                        <ClrSysMmbId>\n"
                + "                            <ClrSysId>\n"
                + "                                <Cd>stri</Cd>\n"
                + "                            </ClrSysId>\n"
                + "                            <MmbId>string</MmbId>\n"
                + "                        </ClrSysMmbId>\n"
                + "                        <LEI>AAAAAAAAAA8888888811</LEI>\n"
                + "                        <Nm>string</Nm>\n"
                + "                        <PstlAdr>\n"
                + "                            <Dept>string</Dept>\n"
                + "                            <SubDept>string</SubDept>\n"
                + "                            <StrtNm>string</StrtNm>\n"
                + "                            <BldgNb>string</BldgNb>\n"
                + "                            <BldgNm>string</BldgNm>\n"
                + "                            <Flr>string</Flr>\n"
                + "                            <PstBx>string</PstBx>\n"
                + "                            <Room>string</Room>\n"
                + "                            <PstCd>string</PstCd>\n"
                + "                            <TwnNm>string</TwnNm>\n"
                + "                            <TwnLctnNm>string</TwnLctnNm>\n"
                + "                            <DstrctNm>string</DstrctNm>\n"
                + "                            <CtrySubDvsn>US</CtrySubDvsn>\n"
                + "                            <Ctry>US</Ctry>\n"
                + "                        </PstlAdr>\n"
                + "                    </FinInstnId>\n"
                + "                </PrvsInstgAgt1>\n"
                + "                <PrvsInstgAgt1Acct>\n"
                + "                    <Id>\n"
                + "                        <IBAN>CH9300762011623852957</IBAN>\n"
                + "                    </Id>\n"
                + "                    <Tp>\n"
                + "                        <Prtry>string</Prtry>\n"
                + "                    </Tp>\n"
                + "                    <Ccy>USD</Ccy>\n"
                + "                    <Nm>string</Nm>\n"
                + "                    <Prxy>\n"
                + "                        <Tp>\n"
                + "                            <Cd>stri</Cd>\n"
                + "                        </Tp>\n"
                + "                        <Id>1234</Id>\n"
                + "                    </Prxy>\n"
                + "                </PrvsInstgAgt1Acct><!-- mandatory since release 2.0 -->\n"
                + "                <InstgAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOWUSXXXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </InstgAgt><!-- mandatory since release 2.0 -->\n"
                + "                <InstdAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOEUSXXXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </InstdAgt>\n"
                + "                <IntrmyAgt1>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOGDE2HXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </IntrmyAgt1>\n"
                + "                <IntrmyAgt2>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOMDEHHXXX</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </IntrmyAgt2>\n"
                + "                <Dbtr>\n"
                + "                    <Nm>ABC Corporation</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <StrtNm>Times Square</StrtNm>\n"
                + "                        <BldgNb>7</BldgNb>\n"
                + "                        <PstCd>NY 10036</PstCd>\n"
                + "                        <TwnNm>New York</TwnNm>\n"
                + "                        <Ctry>US</Ctry>\n"
                + "                    </PstlAdr>\n"
                + "                </Dbtr>\n"
                + "                <DbtrAcct>\n"
                + "                    <Id>\n"
                + "                        <Othr>\n"
                + "                            <Id>1234568400</Id>\n"
                + "                        </Othr>\n"
                + "                    </Id>\n"
                + "                </DbtrAcct>\n"
                + "                <DbtrAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOHUS33</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </DbtrAgt>\n"
                + "                <CdtrAgt>\n"
                + "                    <FinInstnId>\n"
                + "                        <BICFI>FOOWGB21002</BICFI>\n"
                + "                    </FinInstnId>\n"
                + "                </CdtrAgt>\n"
                + "                <Cdtr>\n"
                + "                    <Nm>QUENTIN</Nm>\n"
                + "                    <PstlAdr>\n"
                + "                        <StrtNm>Mark Lane</StrtNm>\n"
                + "                        <BldgNb>55</BldgNb>\n"
                + "                        <PstCd>EC3R7NE</PstCd>\n"
                + "                        <TwnNm>London</TwnNm>\n"
                + "                        <Ctry>GB</Ctry>\n"
                + "                    </PstlAdr>\n"
                + "                </Cdtr>\n"
                + "                <CdtrAcct>\n"
                + "                    <Id>\n"
                + "                        <IBAN>GB29NWBK60161331926819</IBAN>\n"
                + "                    </Id>\n"
                + "                </CdtrAcct>\n"
                + "                <RmtInf>\n"
                + "                    <Strd>\n"
                + "                        <RfrdDocInf>\n"
                + "                            <Tp>\n"
                + "                                <CdOrPrtry>\n"
                + "                                    <Cd>CINV</Cd>\n"
                + "                                </CdOrPrtry>\n"
                + "                            </Tp>\n"
                + "                            <Nb>ABCD1234</Nb>\n"
                + "                        </RfrdDocInf>\n"
                + "                    </Strd>\n"
                + "                </RmtInf>\n"
                + "            </CdtTrfTxInf>\n"
                + "        </FIToFICstmrCdtTrf>\n"
                + "    </Document>\n"
                + "</Envelope>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNull(mx.getUetr());
    }

    @Test
    public void testMetadataFromXsysRequestHeader() {
        // xsys.012.001.01 delivery notification — no AppHdr, sender/receiver in RequestHeader DN
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\" ?>"
                + "<xsys:Document xmlns:xsys=\"urn:swift:xsd:xsys.012.001.01\" xmlns:Sw=\"urn:swift:snl:ns.Sw\" xmlns:SwInt=\"urn:swift:snl:ns.SwInt\">"
                + "    <xsys:xsys.012.001.01>"
                + "        <xsys:DlvryNtfctn>"
                + "            <Sw:SnFRef>NOTPROVIDED</Sw:SnFRef>"
                + "            <Sw:SnFRefType>INTERACT</Sw:SnFRefType>"
                + "            <Sw:AcceptStatus>Failed</Sw:AcceptStatus>"
                + "            <Sw:AckDescription>Validation Failure</Sw:AckDescription>"
                + "            <Sw:AckInfo>Message failed Prowide syntactic validation</Sw:AckInfo>"
                + "            <SwInt:RequestHeader>"
                + "                <SwInt:Requestor>ou=xxx,o=rcmcdeff,o=swift</SwInt:Requestor>"
                + "                <SwInt:Responder>ou=ecl,o=mgtcbebe,o=swift</SwInt:Responder>"
                + "                <SwInt:Service>swift.cbprplus.03</SwInt:Service>"
                + "                <SwInt:RequestType>pacs.008.001.08</SwInt:RequestType>"
                + "                <SwInt:Priority>Normal</SwInt:Priority>"
                + "                <SwInt:RequestRef>TEST_PYMNT</SwInt:RequestRef>"
                + "            </SwInt:RequestHeader>"
                + "        </xsys:DlvryNtfctn>"
                + "    </xsys:xsys.012.001.01>"
                + "</xsys:Document>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx);
        assertEquals("xsys.012.001.01", mx.getIdentifier());
        // branch must come from the ou= component of the DN, not default XXX
        assertEquals("RCMCDEFFXXX", mx.getSender());
        assertEquals("MGTCBEBEECL", mx.getReceiver());
    }

    @Test
    void testUetrExtractionWithUpdateMetadata() {
        // Test that UETR is extracted when updateMetadata() is called
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\">\n"
                + "    <FIToFICstmrCdtTrf>\n"
                + "        <GrpHdr>\n"
                + "            <MsgId>1234567890</MsgId>\n"
                + "            <CreDtTm>2019-08-12T12:59:26+01:00</CreDtTm>\n"
                + "            <NbOfTxs>1</NbOfTxs>\n"
                + "            <SttlmInf>\n"
                + "                <SttlmMtd>INGA</SttlmMtd>\n"
                + "            </SttlmInf>\n"
                + "        </GrpHdr>\n"
                + "        <CdtTrfTxInf>\n"
                + "            <PmtId>\n"
                + "                <InstrId>wS4</InstrId>\n"
                + "                <EndToEndId>tddt1wofdaT</EndToEndId>\n"
                + "                <UETR>a1b2c3d4-e5f6-7890-abcd-ef1234567890</UETR>\n"
                + "            </PmtId>\n"
                + "            <IntrBkSttlmAmt Ccy=\"USD\">1000.00</IntrBkSttlmAmt>\n"
                + "            <IntrBkSttlmDt>2019-08-13</IntrBkSttlmDt>\n"
                + "        </CdtTrfTxInf>\n"
                + "    </FIToFICstmrCdtTrf>\n"
                + "</Document>";
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", mx.getUetr());

        // Now clear UETR and call updateMetadata - UETR should be re-extracted
        mx.setUetr(null);
        assertNull(mx.getUetr());
        mx.updateMetadata(new DefaultMxMetadataStrategy());
        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", mx.getUetr());
    }

    @Test
    void testChecksumPopulatedOnParse() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        MxSwiftMessage mx = new MxSwiftMessage(xml);
        assertNotNull(mx.getChecksum(), "checksum should be populated after parsing");
        assertNotNull(mx.getChecksumBody(), "checksumBody should be populated after parsing");
        assertNotEquals(mx.getChecksum(), mx.getChecksumBody(), "full checksum and body checksum should differ");
    }

    @Test
    void testChecksumDeterministic() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        MxSwiftMessage mx1 = new MxSwiftMessage(xml);
        MxSwiftMessage mx2 = new MxSwiftMessage(xml);
        assertEquals(mx1.getChecksum(), mx2.getChecksum());
        assertEquals(mx1.getChecksumBody(), mx2.getChecksumBody());
    }

    @Test
    void testChecksumDifferentFormattingSameResult() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        // Remove all formatting whitespace between elements
        String compact = xml.replaceAll(">\\s+<", "><").trim();
        assertNotEquals(xml, compact, "compact and original should differ in formatting");

        MxSwiftMessage mx1 = new MxSwiftMessage(xml);
        MxSwiftMessage mx2 = new MxSwiftMessage(compact);
        assertEquals(mx1.getChecksum(), mx2.getChecksum());
        assertEquals(mx1.getChecksumBody(), mx2.getChecksumBody());
    }

    @Test
    void testChecksumHeaderChangeDiffersFullButNotBody() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        // Modify only the header: change sender BIC
        String modified = xml.replace("MLCOUS33XXX", "CHASUS33XXX");

        MxSwiftMessage original = new MxSwiftMessage(xml);
        MxSwiftMessage changed = new MxSwiftMessage(modified);

        // Full checksum must differ because header changed
        assertNotEquals(original.getChecksum(), changed.getChecksum());
        // Body checksum must remain the same since Document is untouched
        assertEquals(original.getChecksumBody(), changed.getChecksumBody());
    }

    @Test
    void testChecksumDocumentChangeDiffersBoth() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        // Modify the Document section: change amount
        String modified = xml.replace(
                "<IntrBkSttlmAmt Ccy='USD'>5000</IntrBkSttlmAmt>", "<IntrBkSttlmAmt Ccy='USD'>9999</IntrBkSttlmAmt>");

        MxSwiftMessage original = new MxSwiftMessage(xml);
        MxSwiftMessage changed = new MxSwiftMessage(modified);

        // Both checksums must differ since Document changed
        assertNotEquals(original.getChecksum(), changed.getChecksum());
        assertNotEquals(original.getChecksumBody(), changed.getChecksumBody());
    }

    /**
     * PW-3591: supplementary data holding a supl Document that declares its own namespaces (supl and xsi) used to
     * serialize as malformed XML, so the checksum canonicalization failed and the parse ended with an NPE
     */
    @Test
    void testChecksumWithNestedXsiDocument() {
        String xml = "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:camt.056.001.08\">"
                + "<FIToFIPmtCxlReq><Assgnmt><Id>ID-1</Id><CreDtTm>2024-01-01T10:00:00</CreDtTm></Assgnmt>"
                + "<SplmtryData><Envlp>"
                + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:supl.011.001.11\""
                + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><Ext><Txt>foo</Txt></Ext></Document>"
                + "</Envlp></SplmtryData></FIToFIPmtCxlReq></Document>";
        MxSwiftMessage mx = MxSwiftMessage.parse(xml);
        assertEquals("camt.056.001.08", mx.getIdentifier());
        assertNotNull(mx.getChecksum());
        assertNotNull(mx.getChecksumBody());
        // the serialized message must be well-formed again
        AbstractMX model = AbstractMX.parse(xml);
        assertNotNull(model);
        assertNotNull(MxNode.parse(model.message()));
    }

    @Test
    void testChecksumNotComputableReturnsNull() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy() {
            @Override
            protected String canonicalizeXml(String xml) {
                return null;
            }
        };
        AbstractMX mx = AbstractMX.parse(xml);
        assertNotNull(mx);
        assertNull(strategy.checksum(mx));
        assertNull(strategy.checksumBody(mx));
    }

    @Test
    void testChecksumFailureDoesNotFailParse() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy() {
            @Override
            public String checksum(AbstractMessage message) {
                throw new IllegalStateException("test");
            }

            @Override
            public String checksumBody(AbstractMessage message) {
                throw new IllegalStateException("test");
            }
        };
        MxSwiftMessage mx = new MxSwiftMessage(xml, strategy);
        assertEquals("pacs.008.001.07", mx.getIdentifier());
        assertNotNull(mx.getReference());
        assertNull(mx.getChecksum());
        assertNull(mx.getChecksumBody());
    }

    @Test
    void testChecksumFailureDoesNotSkipBodyChecksum() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        DefaultMxMetadataStrategy strategy = new DefaultMxMetadataStrategy() {
            @Override
            public String checksum(AbstractMessage message) {
                throw new IllegalStateException("test");
            }
        };
        MxSwiftMessage mx = new MxSwiftMessage(xml, strategy);
        assertNull(mx.getChecksum());
        assertNotNull(mx.getChecksumBody());
    }

    /** PW-3591: the canonical form includes attributes, so messages differing only in a currency are not duplicates */
    @Test
    void testChecksumDiffersWhenOnlyAnAttributeDiffers() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        java.util.regex.Matcher ccy =
                java.util.regex.Pattern.compile("Ccy=['\"]([A-Z]{3})['\"]").matcher(xml);
        assertTrue(ccy.find());
        String otherCcy = "XXX".equals(ccy.group(1)) ? "YYY" : "XXX";
        MxSwiftMessage original = MxSwiftMessage.parse(xml);
        MxSwiftMessage changed = MxSwiftMessage.parse(xml.replace(ccy.group(), "Ccy='" + otherCcy + "'"));
        assertNotNull(original.getChecksum());
        assertNotEquals(original.getChecksum(), changed.getChecksum());
        assertNotEquals(original.getChecksumBody(), changed.getChecksumBody());
    }

    @Test
    void testChecksumSameForFormattingAndPrefixVariants() throws IOException {
        String xml = Lib.readResource("pacs.008.001.07.xml");
        AbstractMX model = AbstractMX.parse(xml);
        assertNotNull(model);
        MxWriteConfiguration noPrefix = new MxWriteConfiguration();
        noPrefix.documentPrefix = null;
        noPrefix.indent = "";
        MxWriteConfiguration otherPrefix = new MxWriteConfiguration();
        otherPrefix.documentPrefix = "x";

        MxSwiftMessage original = MxSwiftMessage.parse(xml);
        MxSwiftMessage compact = MxSwiftMessage.parse(model.message(noPrefix));
        MxSwiftMessage prefixed = MxSwiftMessage.parse(model.message(otherPrefix));
        assertNotNull(original.getChecksum());
        assertEquals(original.getChecksum(), compact.getChecksum());
        assertEquals(original.getChecksum(), prefixed.getChecksum());
        assertEquals(original.getChecksumBody(), compact.getChecksumBody());
        assertEquals(original.getChecksumBody(), prefixed.getChecksumBody());
    }
}
