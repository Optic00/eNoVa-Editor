package de.muenchen.enovaeditor.xml;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Zeichenvorrat für Text in XJustiz nach DIN 91379. Zeichen außerhalb, etwa der Gedankenstrich, machen eine
 * Nachricht schemaungültig.
 */
public final class XJustizText {

    // Je zwei Zeichen: Anfang und Ende eines zulässigen Bereichs. Diese Bereiche gelten für jeden Datentyp.
    private static final String COMMON_RANGES =
            "\u0187\u0188\u018F\u018F\u0197\u0197\u01A0\u01A1\u01AF\u01B0"
                    + "\u01B7\u01B7\u01CD\u01DC\u01DE\u01DF\u01E2\u01F0\u01F4\u01F5\u01F8\u01FF\u0212\u0213\u0218\u021B"
                    + "\u021E\u021F\u0227\u0233\u0259\u0259\u0268\u0268\u0292\u0292\u02B9\u02BA\u02BE\u02BF\u02C8\u02C8"
                    + "\u02CC\u02CC\u1E02\u1E03\u1E06\u1E07\u1E0A\u1E11\u1E17\u1E17\u1E1C\u1E2B\u1E2F\u1E37\u1E3A\u1E3B"
                    + "\u1E40\u1E49\u1E52\u1E5B\u1E5E\u1E63\u1E6A\u1E6F\u1E80\u1E87\u1E8C\u1E97\u1E9E\u1E9E\u1EA0\u1EF9"
                    + "\u2019\u2019\u2021\u2021";

    /** Datentyp eines Feldes nach DIN 91379. */
    public enum Type {
        /** Namen natürlicher Personen. */
        A("  ''" + ",.AZ`z~~\u00A8\u00A8\u00B4\u00B4\u00B7\u00B7\u00C0\u00D6\u00D8\u00F6\u00F8\u017E"),
        /** Sonstige Namen, etwa Straße, Hausnummer und Ort. */
        B(" ~\u00A1\u00A3\u00A5\u00A5\u00A7\u00AC\u00AE\u00B7\u00B9\u00BB\u00BF\u017E\u20AC\u20AC"),
        /** Freitext, unter anderem das Aktenzeichen. */
        C("\t\n\r\r ~\u00A0\u00AC\u00AE\u017E\u20AC\u20AC"),
        /** Namen von Organisationen und Behörden. */
        D(" ~\u00A1\u00AC\u00AE\u017E\u0192\u0192\u02B0\u02B0\u02B3\u02B3\u02C6\u02C6\u02DC\u02DC\u02E2\u02E2"
                + "\u0386\u0386\u0388\u038A\u038C\u038C\u038E\u03A1\u03A3\u03CE\u1D48\u1D48\u1D57\u1D57"
                + "\u2018\u201A\u201C\u201E\u2020\u2021\u2026\u2026\u2030\u2030\u2032\u2033\u2039\u203A"
                + "\u2070\u2070\u2074\u2079\u207F\u2089\u20AC\u20AC\u2122\u2122\u221E\u221E\u2264\u2265");

        private final String ranges;

        Type(String ranges) {
            this.ranges = ranges + COMMON_RANGES;
        }
    }

    // Zulässige Folgen aus Grundbuchstabe und kombinierenden Zeichen, für die Unicode kein einzelnes Zeichen hat.
    private static final Set<String> SEQUENCES = Set.of((
            "A\u030B C\u0300 C\u0304 C\u0306 C\u0308 C\u0315 C\u0323 C\u0326 C\u0328\u0306 D\u0302 F\u0300 "
                    + "F\u0304 G\u0300 H\u0304 H\u0326 H\u0331 J\u0301 J\u030C K\u0300 K\u0302 K\u0304 K\u0307 K\u0315 "
                    + "K\u031B K\u0326 K\u035FH K\u035Fh L\u0302 L\u0325 L\u0325\u0304 L\u0326 M\u0300 M\u0302 M\u0306 "
                    + "M\u0310 N\u0302 N\u0304 N\u0306 N\u0326 P\u0300 P\u0304 P\u0315 P\u0323 R\u0306 R\u0325 "
                    + "R\u0325\u0304 S\u0300 S\u0304 S\u031B\u0304 S\u0331 T\u0300 T\u0304 T\u0308 T\u0315 T\u031B "
                    + "U\u0307 Z\u0300 Z\u0304 Z\u0306 Z\u0308 Z\u0327 a\u030B c\u0300 c\u0304 c\u0306 c\u0308 c\u0315 "
                    + "c\u0323 c\u0326 c\u0328\u0306 d\u0302 f\u0300 f\u0304 g\u0300 h\u0304 h\u0326 j\u0301 k\u0300 "
                    + "k\u0302 k\u0304 k\u0307 k\u0315 k\u031B k\u0326 k\u035Fh l\u0302 l\u0325 l\u0325\u0304 l\u0326 "
                    + "m\u0300 m\u0302 m\u0306 m\u0310 n\u0302 n\u0304 n\u0306 n\u0326 p\u0300 p\u0304 p\u0315 p\u0323 "
                    + "r\u0306 r\u0325 r\u0325\u0304 s\u0300 s\u0304 s\u031B\u0304 s\u0331 t\u0300 t\u0304 t\u0315 "
                    + "t\u031B u\u0307 z\u0300 z\u0304 z\u0306 z\u0308 z\u0327 \u00C7\u0306 \u00DB\u0304 \u00E7\u0306 "
                    + "\u00FB\u0304 \u00FF\u0301 \u010C\u0315 \u010C\u0323 \u010D\u0315 \u010D\u0323 \u0113\u030D "
                    + "\u012A\u0301 \u012B\u0301 \u014D\u030D \u017D\u0326 \u017D\u0327 \u017E\u0326 \u017E\u0327 "
                    + "\u1E32\u0304 \u1E33\u0304 \u1E62\u0304 \u1E63\u0304 \u1E6C\u0304 \u1E6D\u0304 \u1EA0\u0308 "
                    + "\u1EA1\u0308 \u1ECC\u0308 \u1ECD\u0308 \u1EE4\u0304 \u1EE4\u0308 \u1EE5\u0304 \u1EE5\u0308"
    ).split(" "));

    private static final int LONGEST_SEQUENCE = SEQUENCES.stream().mapToInt(String::length).max().orElse(1);

    private XJustizText() {
    }

    /** Setzt zerlegte Umlaute (etwa aus macOS) zusammen, wie DIN 91379 es verlangt; am Text ändert das nichts. */
    public static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    /**
     * Lehnt einen Text mit einem unzulässigen Zeichen ab.
     *
     * @param message Fehlermeldung; Zeichen und Stelle stehen in den Details
     * @param context weitere Details, die vor Zeichen und Stelle stehen
     * @return der Text, wie ihn {@link #normalize(String)} liefert
     */
    public static String requireValid(String text, Type type, String message, ErrorDetail... context)
            throws AppException {

        String normalized = normalize(text);
        int position = firstInvalid(normalized, type);

        if (position < 0) {
            return normalized;
        }

        int character = normalized.codePointAt(position);
        List<ErrorDetail> details = new ArrayList<>(List.of(context));
        details.add(new ErrorDetail(
                "Zeichen",
                (Character.isISOControl(character) ? "" : "„" + Character.toString(character) + "“ ")
                        + "(U+%04X)".formatted(character)
        ));
        details.add(new ErrorDetail("Stelle", String.valueOf(normalized.codePointCount(0, position) + 1)));

        if (character == 0xFFFD) {
            details.add(new ErrorDetail(
                    "Mögliche Ursache",
                    "Der Text wurde mit einem falschen Zeichensatz (nicht UTF-8) übergeben oder gespeichert."
            ));
        }

        throw new AppException(message, details);
    }

    /** @return Stelle des ersten unzulässigen Zeichens ab 0, {@code -1} wenn der Text zulässig ist */
    public static int firstInvalid(String text, Type type) {
        int position = 0;

        while (position < text.length()) {
            int length = allowedLength(text, position, type);

            if (length == 0) {
                return position;
            }

            position += length;
        }

        return -1;
    }

    private static int allowedLength(String text, int position, Type type) {
        for (int length = Math.min(LONGEST_SEQUENCE, text.length() - position); length > 1; length--) {
            if (SEQUENCES.contains(text.substring(position, position + length))) {
                return length;
            }
        }

        char character = text.charAt(position);

        for (int i = 0; i < type.ranges.length(); i += 2) {
            if (character >= type.ranges.charAt(i) && character <= type.ranges.charAt(i + 1)) {
                return 1;
            }
        }

        return 0;
    }
}
