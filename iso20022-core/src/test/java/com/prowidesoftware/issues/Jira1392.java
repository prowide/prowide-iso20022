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

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.prowidesoftware.swift.model.mx.dic.BranchAndFinancialInstitutionIdentification6;
import com.prowidesoftware.swift.model.mx.dic.FinancialInstitutionIdentification18;
import com.prowidesoftware.swift.model.mx.dic.GroupHeader93;
import com.prowidesoftware.swift.model.mx.dic.SettlementInstruction7;
import org.junit.jupiter.api.Test;

public class Jira1392 {

    @Test
    public void testQuoteCharacter() {
        com.prowidesoftware.swift.model.mx.MxPacs00800108 mx = new com.prowidesoftware.swift.model.mx.MxPacs00800108();
        mx.setFIToFICstmrCdtTrf(new com.prowidesoftware.swift.model.mx.dic.FIToFICustomerCreditTransferV08());
        mx.getFIToFICstmrCdtTrf().setGrpHdr(new GroupHeader93());
        mx.getFIToFICstmrCdtTrf().getGrpHdr().setMsgId("\"");
        mx.getFIToFICstmrCdtTrf().getGrpHdr().setSttlmInf(new SettlementInstruction7());
        mx.getFIToFICstmrCdtTrf()
                .getGrpHdr()
                .getSttlmInf()
                .setInstdRmbrsmntAgt(new BranchAndFinancialInstitutionIdentification6());
        mx.getFIToFICstmrCdtTrf()
                .getGrpHdr()
                .getSttlmInf()
                .getInstdRmbrsmntAgt()
                .setFinInstnId(new FinancialInstitutionIdentification18());
        mx.getFIToFICstmrCdtTrf()
                .getGrpHdr()
                .getSttlmInf()
                .getInstdRmbrsmntAgt()
                .getFinInstnId()
                .setNm("FOO\"BAR");
        System.out.println(mx.document());
        assertTrue(mx.document().contains(">\"<"));
        assertTrue(mx.document().contains(">FOO\"BAR<"));
    }
}
