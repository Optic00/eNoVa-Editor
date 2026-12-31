package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.xml.XJustizText.Type;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.w3c.dom.Document;

import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

class XJustizTextTest {

    @Test
    void theTypeOfTheFieldDecides() {
        assertEquals(-1, XJustizText.firstInvalid("Müller-Lüdenscheidt", Type.A));
        assertEquals(3, XJustizText.firstInvalid("Tim2", Type.A));
        assertEquals(2, XJustizText.firstInvalid("12½", Type.B));
        assertEquals(-1, XJustizText.firstInvalid("12½\n", Type.C));
        assertEquals(-1, XJustizText.firstInvalid("„Stadt“", Type.D));
        assertEquals(6, XJustizText.firstInvalid("Stadt \u2013 Amt", Type.D));
    }

    /** Vergleicht den Zeichenvorrat mit den Mustern der Schemadatei zu DIN 91379. */
    @Test
    @EnabledIfEnvironmentVariable(named = "XJUSTIZ_SCHEMA", matches = ".+")
    void matchesTheDatatypesOfTheSchema() throws Exception {
        Document schema = new XmlLoader().load(
                Path.of(System.getenv("XJUSTIZ_SCHEMA")).resolveSibling("din-norm-91379-datatypes.xsd").toFile());

        for (Type type : Type.values()) {
            Pattern pattern = Pattern.compile(new XPathReader().readValue(schema,
                    "//*[local-name()='simpleType'][@name='datatype" + type + "']//*[local-name()='pattern']/@value"));

            for (int character = 1; character <= Character.MAX_VALUE; character++) {
                assertSameResult(pattern, type, Character.toString(character));
            }

            for (int letter = 'A'; letter <= 0x1EF9; letter++) {
                for (int combining = 0x0300; combining <= 0x0331; combining++) {
                    assertSameResult(pattern, type, Character.toString(letter) + Character.toString(combining));
                }
            }
        }
    }

    private static void assertSameResult(Pattern pattern, Type type, String text) {
        if (pattern.matcher(text).matches() != (XJustizText.firstInvalid(text, type) < 0)) {
            assertEquals(pattern.matcher(text).matches(), XJustizText.firstInvalid(text, type) < 0,
                    type + " U+%04X".formatted((int) text.charAt(0)) + " (" + text + ")");
        }
    }
}
