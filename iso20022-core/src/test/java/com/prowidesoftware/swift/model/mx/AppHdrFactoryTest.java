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

import static org.junit.jupiter.api.Assertions.*;

import com.prowidesoftware.swift.model.MxId;
import org.junit.jupiter.api.Test;

class AppHdrFactoryTest {

    @Test
    void createBusinessAppHdrV01() {
        BusinessAppHdrV01 h = AppHdrFactory.createBusinessAppHdrV01(
                "AAAAUSXXXXX", "BBBBUSXXXXX", "REF12345", new MxId("pacs.008.001.08"));
        assertNotNull(h);
        assertNull(h.getBizSvc());
        assertEquals("AAAAUSXXXXX", h.getFr().getFIId().getFinInstnId().getBICFI());
        assertEquals("BBBBUSXXXXX", h.getTo().getFIId().getFinInstnId().getBICFI());
        assertEquals("REF12345", h.getBizMsgIdr());
        assertEquals("pacs.008.001.08", h.getMsgDefIdr());

        final String xml = h.xml();
        // for BAH v01 the date time must be ISONormalisedDateTime
        assertTrue(xml.contains("Z</CreDt>"));
    }

    @Test
    void createBusinessAppHdrV02_WithBusinessService() {
        BusinessAppHdrV02 h = AppHdrFactory.createBusinessAppHdrV02(
                "AAAAUSXXXXX",
                "BBBBUSXXXXX",
                "REF12345",
                new MxId("pacs.009.001.08").setBusinessService("swift.cbprplus.cov.02"));
        assertNotNull(h);
        assertEquals("swift.cbprplus.cov.02", h.getBizSvc());
    }
}
