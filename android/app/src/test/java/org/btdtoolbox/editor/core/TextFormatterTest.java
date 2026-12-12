package org.btdtoolbox.editor.core;

import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.*;

public class TextFormatterTest {
    @Test public void prettyPrintsXmlAndRxml() throws IOException {
        String xml = "<strings><entry id=\"title\">Custom</entry></strings>";
        String formatted = TextFormatter.format("Assets/Loc/English.rxml", xml);
        assertTrue(formatted.contains("\n"));
        assertTrue(formatted.contains("<entry"));
        assertTrue(formatted.contains("Custom"));
        assertTrue(formatted.contains("id=\"title\""));
        assertFalse(formatted.startsWith("<?xml"));
    }

    @Test public void normalizesTextLineEndingsWithoutTrimmingContent() throws IOException {
        String input = "one  \r\ntwo\rthree";
        assertEquals("one  \ntwo\nthree", TextFormatter.format("notes.txt", input));
    }

    @Test public void rejectsMalformedXmlAndExternalDoctypes() {
        assertThrows(IOException.class, () -> TextFormatter.format("bad.xml", "<root><item></root>"));
        assertThrows(IOException.class, () -> TextFormatter.format("unsafe.rxml",
                "<!DOCTYPE root SYSTEM \"file:///etc/passwd\"><root/>"));
    }
}
