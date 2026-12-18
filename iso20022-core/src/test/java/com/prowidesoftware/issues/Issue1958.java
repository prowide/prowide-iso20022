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
package com.prowidesoftware.issues;

import static org.junit.jupiter.api.Assertions.fail;

import com.prowidesoftware.swift.model.MxSwiftMessage;
import org.junit.jupiter.api.Test;

public class Issue1958 {

    @Test
    void test() {
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\" ?>"
                    + "<RequestPayload>"
                    + "<h:AppHdr xmlns:h=\"urn:swift:xsd:$ahV10\">"
                    + "    <h:From>"
                    + "        <h:Type>BIC</h:Type>"
                    + "        <h:Id>AAAANGL0XXX</h:Id>"
                    + "    </h:From>"
                    + "    <h:To>"
                    + "        <h:Type>BIC</h:Type>"
                    + "        <h:Id>BBBBUS33XXX</h:Id>"
                    + "     </h:To>"
                    + "     <h:MsgName>pacs.008.001.08</h:MsgName>"
                    + "     <h:MsgRef>FOOBAR1</h:MsgRef>"
                    + "     <h:CrDate>2022-05-05T06:07:14Z</h:CrDate>"
                    + "</h:AppHdr>"
                    + "<Doc:Document xmlns:Doc=\"urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08\">"
                    + "    <Doc:FIToFICstmrCdtTrf>"
                    + "        <Doc:GrpHdr>"
                    + "            <Doc:MsgId>FOOBAR2</Doc:MsgId>"
                    + "            <Doc:CreDtTm>2022-05-05T06:07:14Z</Doc:CreDtTm>"
                    + "            <Doc:NbOfTxs>1</Doc:NbOfTxs>"
                    + "            <Doc:SttlmInf>"
                    + "                <Doc:SttlmMtd>INDA</Doc:SttlmMtd>"
                    + "                <Doc:SttlmAcct>"
                    + "                    <Doc:Id>"
                    + "                        <Doc:Othr>"
                    + "                            <Doc:Id>04435001</Doc:Id>"
                    + "                        </Doc:Othr>"
                    + "                    </Doc:Id>"
                    + "                </Doc:SttlmAcct>"
                    + "            </Doc:SttlmInf>"
                    + "            <Doc:InstgAgt>"
                    + "                <Doc:FinInstnId>"
                    + "                    <Doc:BICFI>AAAANGL0XXX</Doc:BICFI>"
                    + "                </Doc:FinInstnId>"
                    + "            </Doc:InstgAgt>"
                    + "            <Doc:InstdAgt>"
                    + "                <Doc:FinInstnId>"
                    + "                    <Doc:BICFI>BBBBUS33XXX</Doc:BICFI>"
                    + "                </Doc:FinInstnId>"
                    + "            </Doc:InstdAgt>"
                    + "        </Doc:GrpHdr>"
                    + "        <Doc:CdtTrfTxInf>"
                    + "            <Doc:PmtId>"
                    + "                <Doc:InstrId>REF333222333</Doc:InstrId>"
                    + "                <Doc:EndToEndId>RRRR345345</Doc:EndToEndId>"
                    + "                <Doc:TxId>FFDD34534</Doc:TxId>"
                    + "            </Doc:PmtId>"
                    + "            <Doc:IntrBkSttlmAmt Ccy=\"USD\"></Doc:IntrBkSttlmAmt>"
                    + "            <Doc:IntrBkSttlmDt>2022-05-05</Doc:IntrBkSttlmDt>"
                    + "            <Doc:InstdAmt Ccy=\"USD\"></Doc:InstdAmt>"
                    + "            <Doc:ChrgBr>DEBT</Doc:ChrgBr>"
                    + "            <Doc:Dbtr>"
                    + "                <Doc:Nm>FOO FEED MILLS COLTD</Doc:Nm>"
                    + "                <Doc:PstlAdr>"
                    + "                    <Doc:AdrLine>1 GOLDEN PENNY PLACE, WHARF ROAD,</Doc:AdrLine>"
                    + "                    <Doc:AdrLine>APAPA LAGOS</Doc:AdrLine>"
                    + "                </Doc:PstlAdr>"
                    + "            </Doc:Dbtr>"
                    + "            <Doc:DbtrAcct>"
                    + "                <Doc:Id>"
                    + "                    <Doc:Othr>"
                    + "                        <Doc:Id>2028766092</Doc:Id>"
                    + "                    </Doc:Othr>"
                    + "                </Doc:Id>"
                    + "            </Doc:DbtrAcct>"
                    + "            <Doc:DbtrAgt>"
                    + "                <Doc:FinInstnId>"
                    + "                    <Doc:BICFI>AAAANGLA</Doc:BICFI>"
                    + "                </Doc:FinInstnId>"
                    + "            </Doc:DbtrAgt>"
                    + "            <Doc:CdtrAgt>"
                    + "                <Doc:FinInstnId>"
                    + "                    <Doc:BICFI>BBBBRU21</Doc:BICFI>"
                    + "                </Doc:FinInstnId>"
                    + "            </Doc:CdtrAgt>"
                    + "            <Doc:Cdtr>"
                    + "                <Doc:Nm>TEST</Doc:Nm>"
                    + "                <Doc:PstlAdr>"
                    + "                    <Doc:AdrLine>TEST</Doc:AdrLine>"
                    + "                </Doc:PstlAdr>"
                    + "            </Doc:Cdtr>"
                    + "            <Doc:CdtrAcct>"
                    + "                <Doc:Id>"
                    + "                    <Doc:Othr>"
                    + "                        <Doc:Id>TEST</Doc:Id>"
                    + "                    </Doc:Othr>"
                    + "                </Doc:Id>"
                    + "            </Doc:CdtrAcct>"
                    + "            <Doc:RmtInf>"
                    + "                <Doc:Ustrd>AGRICULTURAL SECTOR</Doc:Ustrd>"
                    + "            </Doc:RmtInf>"
                    + "        </Doc:CdtTrfTxInf>"
                    + "    </Doc:FIToFICstmrCdtTrf>"
                    + "</Doc:Document>"
                    + "</RequestPayload>";
            new MxSwiftMessage(xml);
        } catch (Exception e) {
            fail();
        }
    }
}
