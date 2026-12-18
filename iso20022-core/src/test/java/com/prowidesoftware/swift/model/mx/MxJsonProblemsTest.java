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

import static com.prowidesoftware.swift.model.mx.MxJsonProblem.Kind.INVALID_CODE;
import static com.prowidesoftware.swift.model.mx.MxJsonProblem.Kind.INVALID_VALUE;
import static com.prowidesoftware.swift.model.mx.MxJsonProblem.Kind.UNKNOWN_PROPERTY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.prowidesoftware.swift.model.mx.dic.InvestigationStatus2Choice;
import com.prowidesoftware.swift.model.mx.dic.ModificationRejection2Code;
import com.prowidesoftware.swift.model.mx.dic.ResolutionOfInvestigationV03;
import com.prowidesoftware.swift.utils.Lib;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

/**
 * Tests for the report of JSON content that does not fit the model, see {@link AbstractMX#fromJson(String, List)}.
 */
class MxJsonProblemsTest {

    private static final String BALANCE = "$.rtrAcct.rptOrErr.acctRpt[0].acctOrErr.acct.mulBal[0]";

    private static final String CAMT_004 = "<RequestPayload>"
            + "<AppHdr xmlns=\"urn:iso:std:iso:20022:tech:xsd:head.001.001.02\">"
            + "<Fr><FIId><FinInstnId><BICFI>AAAAUSXX</BICFI></FinInstnId></FIId></Fr>"
            + "<To><FIId><FinInstnId><BICFI>BBBBUSXX</BICFI></FinInstnId></FIId></To>"
            + "<BizMsgIdr>REF1</BizMsgIdr><MsgDefIdr>camt.004.001.10</MsgDefIdr>"
            + "<CreDt>2026-01-01T10:00:00Z</CreDt><CpyDplct>COPY</CpyDplct></AppHdr>"
            + "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:camt.004.001.10\"><RtrAcct>"
            + "<MsgHdr><MsgId>M1</MsgId><CreDtTm>2026-01-01T10:00:00Z</CreDtTm></MsgHdr>"
            + "<RptOrErr><AcctRpt><AcctId><Othr><Id>1</Id></Othr></AcctId><AcctOrErr><Acct>"
            + "<MulBal><Amt>10.5</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts>PDNG</Sts>"
            + "<ValDt><Dt>2026-01-02</Dt></ValDt></MulBal>"
            + "<MulBal><Amt>20</Amt><CdtDbtInd>DBIT</CdtDbtInd><Sts>STLD</Sts></MulBal>"
            + "</Acct></AcctOrErr></AcctRpt></RptOrErr></RtrAcct></Document></RequestPayload>";

    private static final String PACS_008_TX = "$.fiToFICstmrCdtTrf.cdtTrfTxInf[0]";

    private static final String PACS_002 = "issues/11/samplemsg.002.001.08-SplmtryData_with_namespace.xml";

    private final List<MxJsonProblem> problems = new ArrayList<>();

    @Test
    void validMessage_hasNoProblems() {
        String json = camt004().toString();
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).isEmpty();
        assertThat(mx).isInstanceOf(MxCamt00400110.class);
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json).message());
    }

    @Test
    void invalidCode_isReported() {
        JsonObject json = camt004();
        at(json, BALANCE).addProperty("sts", "DONE");
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_CODE, BALANCE + ".sts", "\"DONE\"", "BalanceStatus1Code");
        assertThat(problems.get(0).getAllowedValues()).containsExactly("PDNG", "STLD");
        assertThat(problems.get(0))
                .hasToString("INVALID_CODE at " + BALANCE
                        + ".sts: \"DONE\" for type BalanceStatus1Code, allowed values [PDNG, STLD]");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json.toString()).message());
    }

    @Test
    void allowedValues_areTheNamesAcceptedInTheJson() {
        // the ISO code is MM23 but the enum constant, and therefore the JSON value, is MM_23
        String json = "{\"identifier\":\"camt.008.002.02\",\"camt00800202\":{\"justfn\":{\"cxlRsn\":\"MM23\"}}}";
        AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(1);
        assertThat(problems.get(0).getKind()).isEqualTo(INVALID_CODE);
        assertThat(problems.get(0).getAllowedValues()).contains("MM_23").doesNotContain("MM23");
        problems.clear();
        AbstractMX.fromJson(json.replace("MM23", "MM_23"), problems);
        assertThat(problems).isEmpty();
    }

    @Test
    void unknownProperty_isReported() {
        JsonObject json = camt004();
        at(json, BALANCE).addProperty("stts", "PDNG");
        at(json, "$.rtrAcct").add("my-field", JsonParser.parseString("{\"a\": [1, 2]}"));
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(2);
        assertProblem(0, UNKNOWN_PROPERTY, BALANCE + ".stts", "\"PDNG\"", "CashBalance13");
        assertProblem(1, UNKNOWN_PROPERTY, "$.rtrAcct['my-field']", "{\"a\":[1,2]}", "ReturnAccountV10");
        assertThat(problems.get(0).getAllowedValues()).isEmpty();
    }

    @Test
    void unknownPropertyAtTheRoot_isReported() {
        JsonObject json = camt004();
        json.addProperty("foo", 1);
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, UNKNOWN_PROPERTY, "$.foo", "1", "MxCamt00400110");
    }

    @Test
    void malformedNumber_isReportedAndTheRestIsRead() {
        JsonObject json = camt004();
        at(json, BALANCE).addProperty("amt", "abc");
        MxCamt00400110 mx = (MxCamt00400110) AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE + ".amt", "\"abc\"", "BigDecimal");
        assertThat(mx.message()).contains("PDNG").contains("STLD").contains("AAAAUSXX");
    }

    @Test
    void textWhereObjectIsExpected_isReported() {
        JsonObject json = camt004();
        at(json, BALANCE).addProperty("valDt", "2026-01-02");
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE + ".valDt", "\"2026-01-02\"", "DateAndDateTime2Choice");
    }

    @Test
    void objectWhereListIsExpected_isReported() {
        JsonObject json = camt004();
        at(json, "$.rtrAcct.rptOrErr.acctRpt[0].acctOrErr.acct").add("mulBal", new JsonObject());
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(
                0, INVALID_VALUE, "$.rtrAcct.rptOrErr.acctRpt[0].acctOrErr.acct.mulBal", "{}", "List<CashBalance13>");
    }

    @Test
    void textInsideListOfObjects_isReported() {
        JsonObject json = camt004();
        at(json, "$.rtrAcct.rptOrErr.acctRpt[0].acctOrErr.acct")
                .getAsJsonArray("mulBal")
                .set(0, new JsonPrimitive("x"));
        MxCamt00400110 mx = (MxCamt00400110) AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE, "\"x\"", "CashBalance13");
        assertThat(mx.message()).contains("STLD");
    }

    @Test
    void objectWhereCodeIsExpected_isReported() {
        JsonObject json = camt004();
        at(json, BALANCE).add("sts", new JsonObject());
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE + ".sts", "{}", "BalanceStatus1Code");
    }

    @Test
    void malformedDates_areReported() {
        JsonObject json = camt004();
        at(json, "$.rtrAcct.msgHdr").addProperty("creDtTm", "2026-01-01T10:00:00Z");
        at(json, BALANCE + ".valDt.dt").addProperty("month", 13);
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(2);
        assertProblem(0, INVALID_VALUE, "$.rtrAcct.msgHdr.creDtTm", "\"2026-01-01T10:00:00Z\"", "OffsetDateTime");
        assertProblem(1, INVALID_VALUE, BALANCE + ".valDt.dt", "{\"year\":2026,\"month\":13,\"day\":2}", "LocalDate");
    }

    @Test
    void dateWithMissingMonth_isReported() {
        JsonObject json = camt004();
        at(json, BALANCE + ".valDt.dt").remove("month");
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE + ".valDt.dt", "{\"year\":2026,\"day\":2}", "LocalDate");
    }

    @Test
    void unknownPropertiesInsideDates_areReported() {
        JsonObject json = camt004();
        JsonObject dateTime = at(json, "$.rtrAcct.msgHdr.creDtTm.dateTime");
        dateTime.add("tme", dateTime.remove("time"));
        at(json, BALANCE + ".valDt.dt").addProperty("foo", 1);
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(2);
        assertProblem(
                0,
                UNKNOWN_PROPERTY,
                "$.rtrAcct.msgHdr.creDtTm.dateTime.tme",
                "{\"hour\":10,\"minute\":0,\"second\":0,\"nano\":0}",
                "OffsetDateTime");
        assertProblem(1, UNKNOWN_PROPERTY, BALANCE + ".valDt.dt.foo", "1", "LocalDate");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json.toString()).message());
    }

    @Test
    void decimalsInsideDates_areReported() {
        JsonObject json = camt004();
        at(json, BALANCE + ".valDt.dt").addProperty("day", 2.5);
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, BALANCE + ".valDt.dt.day", "2.5", "Integer");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json.toString()).message());
    }

    @Test
    void legacyDateTimeFormat_hasNoProblems() {
        JsonObject json = camt004();
        at(json, "$.rtrAcct.msgHdr")
                .add(
                        "creDtTm",
                        JsonParser.parseString("{\"year\":2020,\"month\":12,\"day\":14,\"timezone\":-240,"
                                + "\"hour\":9,\"minute\":12,\"second\":54,\"fractionalSecond\":0.412}"));
        MxCamt00400110 mx = (MxCamt00400110) AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).isEmpty();
        assertThat(mx.getRtrAcct().getMsgHdr().getCreDtTm()).isNotNull();
    }

    @Test
    void legacyDateFormat_hasNoProblems() {
        JsonObject json = camt004();
        // a date written from an XMLGregorianCalendar carries its undefined time fields
        at(json, BALANCE + ".valDt")
                .add(
                        "dt",
                        JsonParser.parseString("{\"year\":2020,\"month\":12,\"day\":14,\"timezone\":-2147483648,"
                                + "\"hour\":-2147483648,\"minute\":-2147483648,\"second\":-2147483648}"));
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).isEmpty();
        assertThat(mx.message()).contains("<camt:Dt>2020-12-14</camt:Dt>");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json.toString()).message());
    }

    @Test
    void legacyDateFormat_reportsTheFieldsWithContent() {
        JsonObject json = camt004();
        at(json, BALANCE + ".valDt")
                .add(
                        "dt",
                        JsonParser.parseString("{\"year\":2020,\"month\":12,\"day\":14,\"timezone\":-240,"
                                + "\"hour\":-2147483648,\"minute\":-2147483648,\"second\":-2147483648}"));
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, UNKNOWN_PROPERTY, BALANCE + ".valDt.dt.timezone", "-240", "LocalDate");
    }

    @Test
    void invalidCodeInsideList_isReported() {
        String json = "{\"identifier\":\"camt.029.001.03\",\"rsltnOfInvstgtn\":{\"sts\":{\"rjctdMod\":"
                + "[\"UM_01\",\"BAD\",\"UM_02\"]}}}";
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_CODE, "$.rsltnOfInvstgtn.sts.rjctdMod[1]", "\"BAD\"", "ModificationRejection2Code");
        assertThat(problems.get(0).getAllowedValues()).contains("UM_01", "UM_02");
        // the valid codes are kept and the invalid one is not written
        assertThat(mx.message())
                .contains("<camt:RjctdMod>UM01</camt:RjctdMod>")
                .contains("<camt:RjctdMod>UM02</camt:RjctdMod>");
        assertThat(mx.message().split("<camt:RjctdMod>")).hasSize(3);
        assertThat(rejectedModifications(mx))
                .containsExactly(ModificationRejection2Code.UM_01, ModificationRejection2Code.UM_02);
    }

    @Test
    void invalidCodeInsideList_isLeftOutByBothReads() {
        String json = "{\"identifier\":\"camt.029.001.03\",\"rsltnOfInvstgtn\":{\"sts\":{\"rjctdMod\":"
                + "[\"UM_01\",\"BAD\",\"UM_02\"]}}}";
        // the read without report used to fail with a NullPointerException
        AbstractMX plain = AbstractMX.fromJson(json);
        assertThat(rejectedModifications(plain))
                .containsExactly(ModificationRejection2Code.UM_01, ModificationRejection2Code.UM_02);
        assertThat(rejectedModifications(AbstractMX.fromJsonV9(json))).hasSize(2);
        assertThat(AbstractMX.fromJson(json, problems).message()).isEqualTo(plain.message());
    }

    @Test
    void nullInsideList_isLeftOutByBothReads() {
        String json = "{\"identifier\":\"camt.029.001.03\",\"rsltnOfInvstgtn\":{\"sts\":{\"rjctdMod\":"
                + "[null,\"UM_01\",null]},\"cxlDtls\":[null,{},null]}}";
        MxCamt02900103 plain = (MxCamt02900103) AbstractMX.fromJson(json);
        MxCamt02900103 reported = (MxCamt02900103) AbstractMX.fromJson(json, problems);
        assertThat(problems).isEmpty();
        assertThat(rejectedModifications(plain)).containsExactly(ModificationRejection2Code.UM_01);
        assertThat(rejectedModifications(reported)).containsExactly(ModificationRejection2Code.UM_01);
        assertThat(plain.getRsltnOfInvstgtn().getCxlDtls()).hasSize(1).doesNotContainNull();
        assertThat(reported.getRsltnOfInvstgtn().getCxlDtls()).hasSize(1).doesNotContainNull();
        assertThat(reported.message()).isEqualTo(plain.message());
    }

    @Test
    void invalidCodeInsideList_isLeftOutByTheReadOfTheMessageClass() {
        String json = "{\"identifier\":\"camt.029.001.03\",\"rsltnOfInvstgtn\":{\"sts\":{\"rjctdMod\":"
                + "[\"UM_01\",\"BAD\",null]}}}";
        assertThat(rejectedModifications(MxCamt02900103.fromJson(json)))
                .containsExactly(ModificationRejection2Code.UM_01);
    }

    @Test
    void nullInsideListOfMessageBuiltByTheCaller_isKept() {
        MxCamt02900103 mx = new MxCamt02900103()
                .setRsltnOfInvstgtn(new ResolutionOfInvestigationV03().setSts(new InvestigationStatus2Choice()));
        rejectedModifications(mx).add(ModificationRejection2Code.UM_01);
        rejectedModifications(mx).add(null);
        // the repair that runs when the serialization fails must not change the lists of the caller
        WildcardElementRepair.repair(mx);
        assertThat(rejectedModifications(mx)).containsExactly(ModificationRejection2Code.UM_01, null);
        WildcardElementRepair.repairJsonRead(mx);
        assertThat(rejectedModifications(mx)).containsExactly(ModificationRejection2Code.UM_01);
    }

    @Test
    void decimalsInsideBinaryContent_areReported() {
        String json = "{\"identifier\":\"admi.014.001.02\",\"dlvryStsNtfctn\":{\"orgnlMsgCntt\":[1.9,2,\"3\",-7.5]}}";
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(2);
        assertProblem(0, INVALID_VALUE, "$.dlvryStsNtfctn.orgnlMsgCntt[0]", "1.9", "byte");
        assertProblem(1, INVALID_VALUE, "$.dlvryStsNtfctn.orgnlMsgCntt[3]", "-7.5", "byte");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json).message());
    }

    @Test
    void binaryContentThatDoesNotFit_isReported() {
        String json = "{\"identifier\":\"admi.014.001.02\",\"dlvryStsNtfctn\":{\"orgnlMsgCntt\":[1,300]}}";
        AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, "$.dlvryStsNtfctn.orgnlMsgCntt", "[1,300]", "byte[]");
    }

    @Test
    void concurrentReads_reportTheirOwnProblems() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                String code = "BAD" + i;
                JsonObject json = camt004();
                at(json, BALANCE).addProperty("sts", code);
                String text = json.toString();
                results.add(executor.submit(() -> {
                    List<MxJsonProblem> own = new ArrayList<>();
                    AbstractMX.fromJson(text, own);
                    // a read without report in the same thread must not use the report of the previous one
                    AbstractMX.fromJson(text);
                    return own.size() + " " + own.get(0).getValue();
                }));
            }
            for (int i = 0; i < results.size(); i++) {
                assertThat(results.get(i).get(30, TimeUnit.SECONDS)).isEqualTo("1 \"BAD" + i + "\"");
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void time_problemsAreReported() {
        String json = pacs008("\"sttlmTmReq\":{\"clsTm\":\"10:05:00\","
                + "\"tillTm\":{\"time\":{\"hour\":25,\"minute\":5,\"second\":0,\"nano\":0},\"offset\":{\"totalSeconds\":0}},"
                + "\"frTm\":{\"tme\":{\"hour\":10},\"offset\":{\"totalSeconds\":0}}}");
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(3);
        assertProblem(0, INVALID_VALUE, PACS_008_TX + ".sttlmTmReq.clsTm", "\"10:05:00\"", "OffsetTime");
        assertProblem(
                1,
                INVALID_VALUE,
                PACS_008_TX + ".sttlmTmReq.tillTm",
                "{\"time\":{\"hour\":25,\"minute\":5,\"second\":0,\"nano\":0},\"offset\":{\"totalSeconds\":0}}",
                "OffsetTime");
        assertProblem(2, UNKNOWN_PROPERTY, PACS_008_TX + ".sttlmTmReq.frTm.tme", "{\"hour\":10}", "OffsetTime");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json).message());
    }

    @Test
    void legacyTimeFormat_reportsTheTimeThatIsNotRead() {
        // the time adapter does not read the legacy format, the time would be 00:00:00
        String json = pacs008("\"sttlmTmReq\":{\"clsTm\":{\"year\":-2147483648,\"month\":-2147483648,"
                + "\"day\":-2147483648,\"timezone\":0,\"hour\":10,\"minute\":5,\"second\":0}}");
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(paths())
                .containsExactly(
                        PACS_008_TX + ".sttlmTmReq.clsTm.timezone",
                        PACS_008_TX + ".sttlmTmReq.clsTm.hour",
                        PACS_008_TX + ".sttlmTmReq.clsTm.minute",
                        PACS_008_TX + ".sttlmTmReq.clsTm.second");
        assertThat(problems).allMatch(p -> p.getKind() == UNKNOWN_PROPERTY);
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json).message());
    }

    @Test
    void year_problemsAreReported() {
        String json = pacs008(
                "\"tax\":{\"rcrd\":[{\"prd\":{\"yr\":\"2026\"}},{\"prd\":{\"yr\":{\"year\":2026,\"foo\":1}}}]}");
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(2);
        assertProblem(0, INVALID_VALUE, PACS_008_TX + ".tax.rcrd[0].prd.yr", "\"2026\"", "Year");
        assertProblem(1, UNKNOWN_PROPERTY, PACS_008_TX + ".tax.rcrd[1].prd.yr.foo", "1", "Year");
        assertThat(mx.message()).containsOnlyOnce("<pacs:Yr>2026</pacs:Yr>");
    }

    @Test
    void yearMonth_problemsAreReported() {
        String json = camt053Card("{\"year\":2026,\"month\":13}", "{\"year\":2026,\"month\":5,\"day\":1}");
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(2);
        assertProblem(
                0,
                INVALID_VALUE,
                "$.bkToCstmrStmt.stmt[0].ntry[0].cardTx.card.plainCardData.xpryDt",
                "{\"year\":2026,\"month\":13}",
                "YearMonth");
        assertProblem(
                1,
                UNKNOWN_PROPERTY,
                "$.bkToCstmrStmt.stmt[0].ntry[1].cardTx.card.plainCardData.xpryDt.day",
                "1",
                "YearMonth");
        assertThat(mx.message()).containsOnlyOnce("<camt:XpryDt>2026-05</camt:XpryDt>");
    }

    @Test
    void legacyYearAndYearMonthFormat_haveNoProblems() {
        String undefined =
                ",\"timezone\":-2147483648,\"hour\":-2147483648,\"minute\":-2147483648," + "\"second\":-2147483648}";
        String year = pacs008("\"tax\":{\"rcrd\":[{\"prd\":{\"yr\":{\"year\":2026,\"month\":-2147483648,"
                + "\"day\":-2147483648" + undefined + "}}]}");
        AbstractMX mx = AbstractMX.fromJson(year, problems);
        assertThat(problems).isEmpty();
        assertThat(mx.message()).contains("<pacs:Yr>2026</pacs:Yr>");

        String yearMonth = camt053Card(
                "{\"year\":2026,\"month\":5,\"day\":-2147483648" + undefined,
                "{\"year\":2027,\"month\":6,\"day\":-2147483648" + undefined);
        mx = AbstractMX.fromJson(yearMonth, problems);
        assertThat(problems).isEmpty();
        assertThat(mx.message())
                .contains("<camt:XpryDt>2026-05</camt:XpryDt>")
                .contains("<camt:XpryDt>2027-06</camt:XpryDt>");
    }

    @Test
    void jsonNulls_areNotReported() {
        JsonObject json = camt004();
        at(json, BALANCE).add("sts", null);
        at(json, BALANCE).add("valDt", null);
        at(json, BALANCE).add("amt", null);
        at(json, "$.rtrAcct.msgHdr").add("creDtTm", null);
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).isEmpty();
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json.toString()).message());
    }

    @Test
    void malformedBoolean_isReported() {
        String json = "{\"identifier\":\"pain.001.001.08\",\"cstmrCdtTrfInitn\":{\"pmtInf\":[{\"btchBookg\":\"yes\"},"
                + "{\"btchBookg\":\"true\"},{\"btchBookg\":false}]}}";
        AbstractMX mx = AbstractMX.fromJson(json, problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, "$.cstmrCdtTrfInitn.pmtInf[0].btchBookg", "\"yes\"", "Boolean");
        assertThat(mx.message()).isEqualTo(AbstractMX.fromJson(json).message());
    }

    @Test
    void problemsInTheHeader_areReported() {
        JsonObject json = camt004();
        JsonObject header = at(json, "$.appHdr");
        header.addProperty("cpyDplct", "XXXX");
        header.addProperty("creDt", "2026-01-01");
        header.addProperty("foo", true);
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(3);
        assertProblem(0, INVALID_VALUE, "$.appHdr.creDt", "\"2026-01-01\"", "OffsetDateTime");
        assertProblem(1, INVALID_CODE, "$.appHdr.cpyDplct", "\"XXXX\"", "CopyDuplicate1Code");
        assertProblem(2, UNKNOWN_PROPERTY, "$.appHdr.foo", "true", "BusinessAppHdrV02");
        assertThat(mx.getAppHdr()).isInstanceOf(BusinessAppHdrV02.class);
    }

    @Test
    void headerThatIsNotAnObject_isReported() {
        JsonObject json = camt004();
        json.addProperty("appHdr", "x");
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(0, INVALID_VALUE, "$.appHdr", "\"x\"", "AppHdr");
        assertThat(mx.getAppHdr()).isNull();
    }

    @Test
    void headerWithUnknownNamespace_isReported() {
        JsonObject json = camt004();
        at(json, "$.appHdr").addProperty("namespace", "urn:foo");
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(paths()).contains("$.appHdr.namespace", "$.appHdr.fr", "$.appHdr.bizMsgIdr", "$.appHdr.creDt");
        MxJsonProblem namespace = problems.stream()
                .filter(p -> p.getJsonPath().equals("$.appHdr.namespace"))
                .findFirst()
                .get();
        assertThat(namespace.getKind()).isEqualTo(INVALID_VALUE);
        assertThat(namespace.getModelType()).isEqualTo("AppHdr");
    }

    @Test
    void headerWithoutNamespace_reportsTheContentLost() {
        JsonObject json = camt004();
        at(json, "$.appHdr").remove("namespace");
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(paths()).contains("$.appHdr.fr", "$.appHdr.bizMsgIdr", "$.appHdr.creDt");
    }

    @Test
    void severalProblems_areReportedInDocumentOrder() {
        JsonObject json = camt004();
        at(json, "$.rtrAcct.msgHdr").addProperty("foo", "x");
        at(json, BALANCE).addProperty("amt", "abc");
        at(json, BALANCE).addProperty("sts", "DONE");
        at(json, BALANCE.replace("mulBal[0]", "mulBal[1]")).addProperty("sts", "MONTHLY");
        at(json, "$.appHdr").addProperty("cpyDplct", "XXXX");
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(paths())
                .containsExactly(
                        "$.rtrAcct.msgHdr.foo",
                        BALANCE + ".amt",
                        BALANCE + ".sts",
                        BALANCE.replace("mulBal[0]", "mulBal[1]") + ".sts",
                        "$.appHdr.cpyDplct");
    }

    @Test
    void wildcardContentThatIsNotXml_isReported() throws Exception {
        JsonObject json = pacs002();
        at(json, "$.fiToFIPmtStsRpt.txInfAndSts[0].splmtryData[0].envlp").addProperty("any", "not xml");
        AbstractMX mx = AbstractMX.fromJson(json.toString(), problems);
        assertThat(problems).hasSize(1);
        assertProblem(
                0,
                INVALID_VALUE,
                "$.fiToFIPmtStsRpt.txInfAndSts[0].splmtryData[0].envlp.any",
                "\"not xml\"",
                "Element");
        assertThat(mx.message()).isNotNull();
    }

    @Test
    void wildcardContent_isRestored() throws Exception {
        MxPacs00200108 mx = (MxPacs00200108) AbstractMX.fromJson(pacs002().toString(), problems);
        assertThat(problems).isEmpty();
        assertThat(mx.getFIToFIPmtStsRpt()
                        .getTxInfAndSts()
                        .get(0)
                        .getSplmtryData()
                        .get(0)
                        .getEnvlp()
                        .getAny())
                .isInstanceOf(Element.class);
    }

    @Test
    void listIsNeverCleared() {
        JsonObject json = camt004();
        at(json, BALANCE).addProperty("sts", "DONE");
        AbstractMX.fromJson(json.toString(), problems);
        AbstractMX.fromJson(json.toString(), problems);
        assertThat(paths()).containsExactly(BALANCE + ".sts", BALANCE + ".sts");
    }

    @Test
    void nullList_isRejected() {
        String json = camt004().toString();
        List<MxJsonProblem> none = null;
        assertThatThrownBy(() -> AbstractMX.fromJson(json, none)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void malformedJson_stillThrows_andTheNextReadIsNotAffected() {
        String json = camt004().toString();
        assertThatThrownBy(() -> AbstractMX.fromJson(json.substring(0, json.length() - 5), problems))
                .isInstanceOf(JsonParseException.class);
        assertThatThrownBy(() -> AbstractMX.fromJson("{\"foo\": 1}", problems)).isInstanceOf(JsonParseException.class);
        problems.clear();
        AbstractMX.fromJson(json, problems);
        assertThat(problems).isEmpty();
    }

    @Test
    void sampleMessages_haveNoProblemsAndProduceTheSameXml() throws Exception {
        for (AbstractMX sample : samples()) {
            String name = sample.getMxId().id();
            String json = sample.toJson();
            problems.clear();
            AbstractMX mx = AbstractMX.fromJson(json, problems);
            assertThat(problems).as(name).isEmpty();
            assertThat(mx.message())
                    .as(name)
                    .isNotNull()
                    .isEqualTo(AbstractMX.fromJson(json).message());
            assertThat(mx.toJson()).as(name).isEqualTo(json);
        }
    }

    /**
     * Breaks every value of the sample messages, one at a time, and verifies that whatever is missing or different when
     * the message is written back to JSON was reported.
     */
    @Test
    void nothingIsLostWithoutBeingReported() throws Exception {
        for (AbstractMX sample : samples()) {
            String json = sample.toJson();
            for (String leaf : leaves(JsonParser.parseString(json)).keySet()) {
                if (leaf.equals("$.identifier") || leaf.equals("$['@xmlns']")) {
                    continue;
                }
                for (String broken : new String[] {"\"###\"", "-7.5", "{\"x\":1}", "[true]"}) {
                    JsonObject input = JsonParser.parseString(json).getAsJsonObject();
                    replace(input, leaf, JsonParser.parseString(broken));
                    assertLossesAreReported(input, leaf);
                }
            }
        }
    }

    private static List<AbstractMX> samples() throws Exception {
        return Arrays.asList(
                AbstractMX.parse(CAMT_004),
                AbstractMX.parse(Lib.readResource("mx_sample_request_wrapper.xml")),
                AbstractMX.parse(Lib.readResource("seev.031.002.09.xml")),
                MxCamt05300107.parse(Lib.readResource("camt.053.001.07.xml")),
                MxPacs00800107.parse(Lib.readResource("pacs.008.001.07.xml")),
                MxPacs00900107.parse(Lib.readResource("pacs.009.001.07.xml")),
                MxPacs00200108.parse(Lib.readResource(PACS_002)),
                // binary content
                AbstractMX.fromJson(
                        "{\"identifier\":\"admi.014.001.02\",\"dlvryStsNtfctn\":{\"orgnlMsgCntt\":[1,2,3]}}"));
    }

    private void assertLossesAreReported(JsonObject input, String broken) {
        problems.clear();
        AbstractMX mx = AbstractMX.fromJson(input.toString(), problems);
        Map<String, JsonElement> output = leaves(JsonParser.parseString(mx.toJson()));
        for (Map.Entry<String, JsonElement> leaf : leaves(input).entrySet()) {
            // an item left out of a list shifts the index of the following ones
            boolean shifted = broken.endsWith("]")
                    && !leaf.getKey().startsWith(broken)
                    && leaf.getKey().startsWith(broken.substring(0, broken.lastIndexOf('[') + 1));
            if (!shifted && !sameText(leaf.getValue(), output.get(leaf.getKey()))) {
                assertThat(paths())
                        .as("%s = %s", leaf.getKey(), leaf.getValue())
                        .anyMatch(path -> leaf.getKey().startsWith(path));
            }
        }
    }

    private static boolean sameText(JsonElement a, JsonElement b) {
        return b != null && a.getAsString().equals(b.getAsString());
    }

    private static Map<String, JsonElement> leaves(JsonElement root) {
        Map<String, JsonElement> result = new LinkedHashMap<>();
        collect("$", root, result);
        return result;
    }

    private static void collect(String path, JsonElement element, Map<String, JsonElement> result) {
        if (element.isJsonObject()) {
            element.getAsJsonObject()
                    .entrySet()
                    .forEach(e -> collect(
                            e.getKey().matches("\\w+") ? path + "." + e.getKey() : path + "['" + e.getKey() + "']",
                            e.getValue(),
                            result));
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                collect(path + "[" + i + "]", array.get(i), result);
            }
        } else {
            result.put(path, element);
        }
    }

    private static void replace(JsonObject root, String path, JsonElement value) {
        if (path.endsWith("]")) {
            int open = path.lastIndexOf('[');
            int index = Integer.parseInt(path.substring(open + 1, path.length() - 1));
            find(root, path.substring(0, open)).getAsJsonArray().set(index, value);
        } else {
            int dot = path.lastIndexOf('.');
            find(root, path.substring(0, dot)).getAsJsonObject().add(path.substring(dot + 1), value);
        }
    }

    private static JsonElement find(JsonObject root, String path) {
        JsonElement current = root;
        for (String step : path.substring(1).split("(?=\\[)|\\.")) {
            if (step.startsWith("[")) {
                current = current.getAsJsonArray().get(Integer.parseInt(step.substring(1, step.length() - 1)));
            } else if (!step.isEmpty()) {
                current = current.getAsJsonObject().get(step);
            }
        }
        return current;
    }

    private static JsonObject at(JsonObject root, String path) {
        return find(root, path).getAsJsonObject();
    }

    private static JsonObject camt004() {
        return JsonParser.parseString(AbstractMX.parse(CAMT_004).toJson()).getAsJsonObject();
    }

    private static List<ModificationRejection2Code> rejectedModifications(AbstractMX mx) {
        return ((MxCamt02900103) mx).getRsltnOfInvstgtn().getSts().getRjctdMod();
    }

    private static String pacs008(String transactionContent) {
        return "{\"identifier\":\"pacs.008.001.10\",\"fiToFICstmrCdtTrf\":{\"cdtTrfTxInf\":[{" + transactionContent
                + "}]}}";
    }

    private static String camt053Card(String... expiryDates) {
        StringBuilder entries = new StringBuilder();
        for (String expiryDate : expiryDates) {
            entries.append(entries.length() == 0 ? "" : ",")
                    .append("{\"cardTx\":{\"card\":{\"plainCardData\":{\"xpryDt\":")
                    .append(expiryDate)
                    .append("}}}}");
        }
        return "{\"identifier\":\"camt.053.001.07\",\"bkToCstmrStmt\":{\"stmt\":[{\"ntry\":[" + entries + "]}]}}";
    }

    private static JsonObject pacs002() throws Exception {
        return JsonParser.parseString(
                        MxPacs00200108.parse(Lib.readResource(PACS_002)).toJson())
                .getAsJsonObject();
    }

    private List<String> paths() {
        List<String> paths = new ArrayList<>();
        problems.forEach(p -> paths.add(p.getJsonPath()));
        return paths;
    }

    private void assertProblem(int index, MxJsonProblem.Kind kind, String path, String value, String type) {
        MxJsonProblem problem = problems.get(index);
        assertThat(problem.getKind()).isEqualTo(kind);
        assertThat(problem.getJsonPath()).isEqualTo(path);
        assertThat(problem.getValue()).isEqualTo(value);
        assertThat(problem.getModelType()).isEqualTo(type);
    }
}
