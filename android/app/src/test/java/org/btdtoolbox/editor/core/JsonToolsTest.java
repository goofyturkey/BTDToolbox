package org.btdtoolbox.editor.core;

import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class JsonToolsTest {
    @Test public void strictValidationWithLocations() throws IOException {
        JsonTools.validate("[null, true, 1e16, {\"ok\":\"string\"}]");
        for (String bad : Arrays.asList("", " ", "{}[]", "{x:1}", "[1,]", "[NaN]", "// hi\n{}",
                "{\"a\":\"first\nsecond\"}", "[\"\\u12g4\"]", "[1, 02]")) {
            assertThrows(bad, IOException.class, () -> JsonTools.validate(bad));
        }
        IOException e = assertThrows(IOException.class, () -> JsonTools.validate("{\n\"a\": }"));
        assertTrue(e.getMessage().contains("line 2"));
    }

    @Test public void formatAndEzEditPreserveUnknownValuesAndTypes() throws IOException {
        String input = "{\"BaseCost\":123,\"UpgradePrices\":[[40,50]],\"CanTargetCamo\":true,"
                + "\"other\":12345678901234567890123456789,\"other\":null,\"Name\":\"Test\","
                + "\"Bloon\":{\"Interval\":1.0e-3},\"debug\":\"BaseCost\"}";
        List<JsonTools.Field> fields = JsonTools.fields(input);
        assertEquals(6, fields.size());
        assertEquals("BaseCost", fields.get(0).name);
        assertEquals("UpgradePrices[0][1]", fields.get(2).name);
        assertEquals("Bloon.Interval", fields.get(5).name);
        Map<Integer, String> edits = new HashMap<>();
        edits.put(fields.get(0).index, "321");
        edits.put(fields.get(3).index, "false");
        edits.put(fields.get(4).index, "A\"B");
        String formatted = JsonTools.format(input, edits);
        JsonTools.validate(formatted);
        assertTrue(formatted.contains("\"BaseCost\": 321"));
        assertTrue(formatted.contains("\"CanTargetCamo\": false"));
        assertTrue(formatted.contains("\"other\": 12345678901234567890123456789"));
        assertTrue(formatted.contains("\"other\": null"));
        assertTrue(formatted.contains("1.0e-3"));
        assertEquals("A\"B", JsonTools.fields(formatted).get(4).value);
        assertThrows(IOException.class, () -> JsonTools.format(input, Collections.singletonMap(0, "12,\"extra\":0")));
        assertThrows(IOException.class, () -> JsonTools.format(input, Collections.singletonMap(0, "false")));
    }
}
