package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.template.HtmlWriter;
import de.muenchen.enovaeditor.template.TemplateLoader;
import de.muenchen.enovaeditor.template.TemplateSource;
import de.muenchen.enovaeditor.template.XPathTemplateRenderer;
import de.muenchen.enovaeditor.util.OutputPathUtil;
import de.muenchen.enovaeditor.xml.ErsuchenSachentscheidungChecker;
import de.muenchen.enovaeditor.xml.ErsuchenSachentscheidungReader;
import de.muenchen.enovaeditor.xml.FlurstueckSplitter;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Die Fachlogik des Editors ohne Oberfläche: Nachrichten öffnen und prüfen,
 * Vorschau schreiben, Antwort erzeugen und Nachrichten aufteilen.
 * <p>
 * Die Methoden bilden die Arbeitsschritte einzeln ab. Der Aufrufer bestimmt die Reihenfolge
 * und hält die geöffnete Nachricht. Fehler werden als {@link AppException} gemeldet.
 */
public final class EnovaEditor {

    private final EditorHome home;
    private final EditorConfiguration configuration;
    private final Clock clock;

    private final XmlLoader xmlLoader = new XmlLoader();
    private final ErsuchenSachentscheidungChecker checker = new ErsuchenSachentscheidungChecker();
    private final ErsuchenSachentscheidungReader requestReader = new ErsuchenSachentscheidungReader();
    private final FlurstueckSplitter flurstueckSplitter = new FlurstueckSplitter();
    private final HtmlWriter htmlWriter = new HtmlWriter();
    private final TemplateLoader templateLoader;
    private final XPathTemplateRenderer templateRenderer;

    private EnovaEditor(EditorHome home, EditorConfiguration configuration, Clock clock) {
        this.home = home;
        this.configuration = configuration;
        this.clock = clock;
        this.templateLoader = new TemplateLoader(home.applicationDirectory());
        this.templateRenderer = new XPathTemplateRenderer(home.applicationDirectory());
    }

    /** Lädt die Startkonfiguration aus dem Programmverzeichnis. */
    public static EnovaEditor load(EditorHome home) throws AppException {
        return load(home, Clock.systemDefaultZone());
    }

    /**
     * Wie {@link #load(EditorHome)}, mit einer eigenen Uhr für die Zeitstempel in Dateinamen.
     */
    public static EnovaEditor load(EditorHome home, Clock clock) throws AppException {
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(clock, "clock");

        return new EnovaEditor(home, EditorConfiguration.load(home.applicationDirectory()), clock);
    }

    public EditorHome home() {
        return home;
    }

    public EditorConfiguration configuration() {
        return configuration;
    }

    /**
     * Lädt die Datei und prüft, ob sie eine Nachricht mit Ersuchen um Sachentscheidung ist.
     * Es wird nichts geschrieben.
     */
    public OpenedMessage open(Path xmlFile) throws AppException {
        Objects.requireNonNull(xmlFile, "xmlFile");

        Document document = xmlLoader.load(xmlFile.toFile());

        checker.check(document);

        int flurstueckCount = flurstueckSplitter.countFlurstuecke(document);

        List<String> requestCodes = new ArrayList<>();

        for (Node request : requestReader.read(document)) {
            requestCodes.add(requestReader.readRequestCode(request));
        }

        return new OpenedMessage(xmlFile, document, flurstueckCount, requestCodes);
    }

    /**
     * Schreibt die HTML-Vorschau der Nachricht neben die Eingabedatei.
     *
     * @return die geschriebene Datei {@code <Name>-<Zeitstempel>.htm}
     */
    public Path writePreview(OpenedMessage message) throws AppException {
        TemplateSource inputTemplate = templateLoader.loadInputTemplate();

        String renderedHtml = templateRenderer.render(inputTemplate, message.document());

        Path outputHtmlPath = OutputPathUtil.createOutputPath(message.path(), "", ".htm", clock);

        return htmlWriter.write(renderedHtml, outputHtmlPath);
    }

    /**
     * Ermittelt zu den Ersuchen der Nachricht Bezeichnung und wählbare Entscheidungen.
     * Scheitert, wenn ein Ersuchen in der Konfiguration nicht vollständig hinterlegt ist.
     */
    public List<Request> requests(OpenedMessage message) throws AppException {

        for (String requestCode : message.requestCodes()) {
            if (!configuration.hasDecisionMapping(requestCode)) {
                throw EditorConfiguration.missingDecisionMapping(requestCode);
            }

            if (!configuration.hasRequestLabel(requestCode)) {
                throw EditorConfiguration.missingRequestLabel(requestCode);
            }
        }

        List<Request> requests = new ArrayList<>();

        for (String requestCode : message.requestCodes()) {
            requests.add(request(requestCode));
        }

        return requests;
    }

    /** Ein einzelnes Ersuchen, etwa um es einer Antwort hinzuzufügen. */
    public Request request(String requestCode) throws AppException {
        return new Request(
                requestCode,
                configuration.requestLabel(requestCode),
                configuration.allowedDecisions(requestCode)
        );
    }
}
