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

import org.junit.jupiter.api.Test;

class DefaultEscapeHandlerTest {

    @Test
    public void test() {
        DefaultEscapeHandler handler = new DefaultEscapeHandler();
        assertEquals("FOO", handler.escape("FOO".toCharArray(), false));
        assertEquals("FOO", handler.escape("FOO".toCharArray(), true));

        assertEquals("&amp;", handler.escape("&".toCharArray(), false));
        assertEquals("&amp;", handler.escape("&".toCharArray(), true));

        assertEquals("&lt;", handler.escape("<".toCharArray(), false));
        assertEquals("&lt;", handler.escape("<".toCharArray(), true));

        assertEquals("&gt;", handler.escape(">".toCharArray(), false));
        assertEquals("&gt;", handler.escape(">".toCharArray(), true));

        assertEquals("\"", handler.escape("\"".toCharArray(), false));
        assertEquals("&quot;", handler.escape("\"".toCharArray(), true));

        char[] arr = {'\u0080', '\u00a5', '\u00e9', '\u00f6'};
        assertEquals("&#128;&#165;&#233;&#246;", handler.escape(arr, false));
        assertEquals("&#128;&#165;&#233;&#246;", handler.escape(arr, true));
    }
}
