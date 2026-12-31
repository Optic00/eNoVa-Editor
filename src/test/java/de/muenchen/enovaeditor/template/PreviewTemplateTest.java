package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.core.TestHome;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Prüft die ausgelieferten Vorlagen an Nachrichten, die von den Beispielen abweichen, aber schemagültig sind. */
class PreviewTemplateTest {

    private static final String REFERENCE =
            "(?s)(<tns:absender>.*?)<tns:auswahl_verweisGrunddaten>.*?</tns:auswahl_verweisGrunddaten>";

    @TempDir
    Path tempDir;

    private String xml;

    @BeforeEach
    void setUp() throws Exception {
        xml = Files.readString(TestHome.copyDemoMessage(
                "xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml", tempDir));
    }

    @Test
    void headerStaysWhenTheSenderRefersToNoParticipant() throws Exception {
        String fileNumber = xml.replaceFirst("(?s).*?<tns:absender>.*?<tns:aktenzeichen>(.*?)</tns:aktenzeichen>.*", "$1");
        String created = xml.replaceFirst(
                "(?s).*?<tns:erstellungszeitpunkt>(\\d{4})-(\\d\\d)-(\\d\\d).*", "$3.$2.$1");

        for (TemplateSource template : templates()) {
            String html = render(template, replace(REFERENCE, "$1"));

            assertTrue(html.contains("XJustiz-Nachricht Notar Dr. Müller"), html);
            assertTrue(html.contains("Aktenzeichen: " + fileNumber), html);
            assertTrue(html.contains(created), html);
        }
    }

    @Test
    void showsDetailsOfThePropertyThatMatterForTheDecision() throws Exception {
        String changed = replace("(</tns:beschreibungDesBetroffenenRechts>)", """
                <tns:weitereAngabenZumGrundstueck>
                <tns:sonstigeAngaben>Zufahrt über Nachbargrundstück</tns:sonstigeAngaben>
                <tns:nochZuVermessendeTeilflaeche>true</tns:nochZuVermessendeTeilflaeche>
                </tns:weitereAngabenZumGrundstueck>$1""");

        for (TemplateSource template : templates()) {
            String html = render(template, changed);

            assertTrue(html.contains("Teilfläche: noch zu vermessen"), html);
            assertTrue(html.contains("Sonstige Angaben: Zufahrt über Nachbargrundstück"), html);
            assertFalse(render(template, changed.replace(">true<", ">false<")).contains("noch zu vermessen"));
        }
    }

    @Test
    void showsTheDescriptionOfTheTransactionWithoutAType() throws Exception {
        xml = xml.replaceAll("(?s)<tns:artDesRechtsgeschaefts>.*?</tns:artDesRechtsgeschaefts>", "");
        String changed = replace("(</tns:fachdaten>)", "<tns:artDesRechtsgeschaefts>"
                + "<tns:freitext>Tausch mit Aufzahlung</tns:freitext></tns:artDesRechtsgeschaefts>$1");

        for (TemplateSource template : templates()) {
            assertTrue(render(template, changed).contains("Tausch mit Aufzahlung"));
        }
    }

    @Test
    void namesALawFirmAsSender() throws Exception {
        xml = replace(REFERENCE, "$1<tns:auswahl_verweisGrunddaten><tns:ref.rollennummer>"
                + "<tns:ref.rollennummer>77</tns:ref.rollennummer></tns:ref.rollennummer></tns:auswahl_verweisGrunddaten>");
        String changed = replace("(</tns:verfahrensdaten>)", """
                <tns:beteiligung><tns:rolle><tns:rollennummer>77</tns:rollennummer>
                <tns:rollenbezeichnung listVersionID="3.5"><code>208</code></tns:rollenbezeichnung></tns:rolle>
                <tns:beteiligter><tns:auswahl_beteiligter><tns:ra.kanzlei>
                <tns:bezeichnung><tns:bezeichnung.aktuell>Kanzlei Muster</tns:bezeichnung.aktuell></tns:bezeichnung>
                <tns:anschrift><tns:ort>Lengerich</tns:ort></tns:anschrift>
                </tns:ra.kanzlei></tns:auswahl_beteiligter></tns:beteiligter></tns:beteiligung>$1""");

        for (TemplateSource template : templates()) {
            String html = render(template, changed);

            assertTrue(html.contains("Kanzlei Muster"), html);
            assertTrue(html.contains("Lengerich,"), html);
        }
    }

    @Test
    void showsEveryUnitOfCondominiumProperty() throws Exception {
        String changed = replace("(?s)<tns:buchungsstelle>.*?</tns:buchungsstelle>", """
                <tns:buchungsstelle><tns:lfdNummer>3</tns:lfdNummer><tns:auswahl_buchungsstelle><tns:wegEinheit>
                <tns:aufgeteilteBuchungstelle><tns:auswahl_buchungsstelle><tns:grundstueck><tns:flurstuecke>
                <tns:identifikationFlurstueck><tns:gemarkungsschluessel>8694</tns:gemarkungsschluessel>
                <tns:flurstuecksnummer><tns:zaehler>987</tns:zaehler><tns:nenner>46</tns:nenner></tns:flurstuecksnummer>
                </tns:identifikationFlurstueck></tns:flurstuecke></tns:grundstueck></tns:auswahl_buchungsstelle>
                </tns:aufgeteilteBuchungstelle>
                <tns:sondereigentum><tns:nummer>WE-12</tns:nummer><tns:bezeichnung>Wohnung</tns:bezeichnung></tns:sondereigentum>
                <tns:sondereigentum><tns:nummer>TG-12</tns:nummer><tns:bezeichnung>Tiefgarage</tns:bezeichnung></tns:sondereigentum>
                <tns:stockwerkseigentum>false</tns:stockwerkseigentum></tns:wegEinheit></tns:auswahl_buchungsstelle></tns:buchungsstelle>""");

        for (TemplateSource template : templates()) {
            String html = render(template, changed);

            assertTrue(html.contains("Wohnung Nr. WE-12, Tiefgarage Nr. TG-12"), html);
            assertTrue(html.contains("Flurstück der Anlage: Gemarkung 8694, 987/46"), html);
        }
    }

    private static List<TemplateSource> templates() throws Exception {
        TemplateLoader loader = new TemplateLoader(TestHome.REPOSITORY);
        return List.of(loader.loadInputTemplate(), loader.loadOutputTemplate());
    }

    private String replace(String pattern, String replacement) {
        String changed = xml.replaceFirst(pattern, replacement);
        assertFalse(changed.equals(xml), pattern);
        return changed;
    }

    /** Sichtbarer Text der Ansicht mit einfachen Leerzeichen. */
    private String render(TemplateSource template, String message) throws Exception {
        Path file = Files.writeString(Files.createTempFile(tempDir, "nachricht", ".xml"), message);
        String html = new XPathTemplateRenderer(TestHome.REPOSITORY)
                .render(template, new XmlLoader().load(file.toFile()));

        return html.replaceAll("(?s)<!--.*?-->|<style>.*?</style>", "").replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ");
    }
}
