package de.muenchen.enovaeditor.cli;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonTest {

    @Test
    void writesObjectsInInsertionOrder() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("b", 1);
        value.put("a", true);
        value.put("c", null);
        value.put("d", List.of("x", 2L));

        assertEquals("{\"b\":1,\"a\":true,\"c\":null,\"d\":[\"x\",2]}", Json.write(value));
    }

    @Test
    void escapesQuotesBackslashesAndControlCharacters() {
        assertEquals("\"C:\\\\Daten\\\\\\\"a\\\".xml\"", Json.write("C:\\Daten\\\"a\".xml"));
        assertEquals("\"Zeile 1\\nZeile 2\\r\\tEnde\\u0001\"", Json.write("Zeile 1\nZeile 2\r\tEnde\u0001"));
    }

    @Test
    void escapesEverythingOutsideAsciiSoThatTheConsoleEncodingDoesNotMatter() {
        assertEquals("\"Flurst\\u00fcck \\u00a7 2 \\ud83d\\ude00\"", Json.write("Flurstück § 2 \uD83D\uDE00"));
    }

    @Test
    void writesOtherValuesAsText() {
        assertEquals("[\"" + Path.of("a.xml") + "\",null]", Json.write(Arrays.asList(Path.of("a.xml"), null)));
        assertEquals("[]", Json.write(List.of()));
        assertEquals("{}", Json.write(Map.of()));
    }
}
