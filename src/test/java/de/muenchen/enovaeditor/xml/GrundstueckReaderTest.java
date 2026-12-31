package de.muenchen.enovaeditor.xml;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrundstueckReaderTest {

    private final XmlLoader xmlLoader = new XmlLoader();
    private final GrundstueckReader reader = new GrundstueckReader();

    @Test
    void describesEachPropertyWithAddressAndParcels() throws Exception {
        List<String> descriptions = reader.describe(xmlLoader.load(new File(
                "demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml")));

        assertEquals(
                List.of(
                        "Aberlestraße 34, 81379 München; Gemarkung 8694, Flurstück 306/46",
                        "Huberstraße 18, 81377 München; Gemarkung 8685, Flurstück 306/46; "
                                + "Gemarkung 8685, Flurstück 307"
                ),
                descriptions
        );
    }

    @Test
    void describesRightsWithoutParcelsToo() throws Exception {
        List<String> descriptions = reader.describe(xmlLoader.load(new File(
                "demo-output/xjustiz_nachricht-Test2.xml")));

        assertEquals(7, descriptions.size());
        assertEquals(
                List.of(
                        "Erbbaurecht, lfd. Nr. 4",
                        "Nutzungsrecht, lfd. Nr. 5",
                        "Wohnungs- oder Teileigentum, Wohnung, lfd. Nr. 6",
                        "Miteigentumsanteil nach § 3 GBO, lfd. Nr. 7"
                ),
                descriptions.subList(1, 5)
        );
    }

    // Zwei Wohnungen im selben Haus haben dieselbe Anschrift und dasselbe Flurstück.
    @Test
    void namesTheUnitsOfCondominiumProperty(@TempDir Path tempDir) throws Exception {
        String xml = Files.readString(Path.of(
                "demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml"))
                .replaceFirst("(?s)<tns:buchungsstelle>.*?</tns:buchungsstelle>", """
                <tns:buchungsstelle><tns:lfdNummer>3</tns:lfdNummer><tns:auswahl_buchungsstelle><tns:wegEinheit>
                <tns:aufgeteilteBuchungstelle><tns:auswahl_buchungsstelle><tns:grundstueck><tns:flurstuecke>
                <tns:identifikationFlurstueck><tns:gemarkungsschluessel>8694</tns:gemarkungsschluessel>
                <tns:flurstuecksnummer><tns:zaehler>987</tns:zaehler><tns:nenner>46</tns:nenner></tns:flurstuecksnummer>
                </tns:identifikationFlurstueck></tns:flurstuecke></tns:grundstueck></tns:auswahl_buchungsstelle>
                </tns:aufgeteilteBuchungstelle>
                <tns:sondereigentum><tns:nummer>WE-12</tns:nummer><tns:bezeichnung>Wohnung</tns:bezeichnung></tns:sondereigentum>
                <tns:sondereigentum><tns:nummer>TG-12</tns:nummer><tns:bezeichnung>Tiefgarage</tns:bezeichnung></tns:sondereigentum>
                <tns:stockwerkseigentum>false</tns:stockwerkseigentum></tns:wegEinheit></tns:auswahl_buchungsstelle></tns:buchungsstelle>""");

        assertEquals(
                "Aberlestraße 34, 81379 München; Gemarkung 8694, Flurstück 987/46; Wohnungs- oder Teileigentum, "
                        + "Wohnung Nr. WE-12, Tiefgarage Nr. TG-12, lfd. Nr. 3, Grundbuch Obermenzing Blatt 1714",
                reader.describe(xmlLoader.load(Files.writeString(tempDir.resolve("weg.xml"), xml).toFile())).getFirst()
        );
    }
}
