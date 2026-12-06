package de.muenchen.enovaeditor.xml;

import org.junit.jupiter.api.Test;

import java.io.File;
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
                        "Wohnungs- oder Teileigentum, lfd. Nr. 6",
                        "Miteigentumsanteil nach § 3 GBO, lfd. Nr. 7"
                ),
                descriptions.subList(1, 5)
        );
    }
}
