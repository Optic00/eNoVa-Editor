package de.muenchen.enovaeditor.cli;

import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Schreibt die Ergebnisse der Kommandozeile als JSON.
 * Unterstützt genau das, was die Ausgabe braucht: Objekte aus {@link Map}, Listen, Zeichenketten,
 * Zahlen, Wahrheitswerte und {@code null}. Alles andere wird über {@code toString()} zur Zeichenkette.
 */
final class Json {

    private Json() {
    }

    static String write(Object value) {
        StringBuilder result = new StringBuilder();
        write(result, value);
        return result.toString();
    }

    private static void write(StringBuilder result, Object value) {
        if (value == null) {
            result.append("null");
        } else if (value instanceof Boolean || value instanceof Integer || value instanceof Long) {
            result.append(value);
        } else if (value instanceof Map<?, ?> map) {
            result.append('{');

            for (Iterator<? extends Map.Entry<?, ?>> entries = map.entrySet().iterator(); entries.hasNext(); ) {
                Map.Entry<?, ?> entry = entries.next();
                writeString(result, String.valueOf(entry.getKey()));
                result.append(':');
                write(result, entry.getValue());

                if (entries.hasNext()) {
                    result.append(',');
                }
            }

            result.append('}');
        } else if (value instanceof List<?> list) {
            result.append('[');

            for (Iterator<?> items = list.iterator(); items.hasNext(); ) {
                write(result, items.next());

                if (items.hasNext()) {
                    result.append(',');
                }
            }

            result.append(']');
        } else {
            writeString(result, value.toString());
        }
    }

    private static void writeString(StringBuilder result, String text) {
        result.append('"');

        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);

            switch (character) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    // Zeichen außerhalb von ASCII werden maskiert, damit die Ausgabe nicht von der
                    // Zeichenkodierung der Konsole abhängt (unter Windows selten UTF-8).
                    if (character < 0x20 || character > 0x7e) {
                        result.append(String.format("\\u%04x", (int) character));
                    } else {
                        result.append(character);
                    }
                }
            }
        }

        result.append('"');
    }
}
