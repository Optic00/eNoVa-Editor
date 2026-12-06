package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfo;
import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfoLoader;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.template.HtmlWriter;
import de.muenchen.enovaeditor.template.TemplateLoader;
import de.muenchen.enovaeditor.template.TemplateSource;
import de.muenchen.enovaeditor.template.XPathTemplateRenderer;
import de.muenchen.enovaeditor.util.OutputPathUtil;
import de.muenchen.enovaeditor.xml.AnswerParameters;
import de.muenchen.enovaeditor.xml.AnswerTransformer;
import de.muenchen.enovaeditor.xml.DecisionAnswer;
import de.muenchen.enovaeditor.xml.ErsuchenSachentscheidungChecker;
import de.muenchen.enovaeditor.xml.ErsuchenSachentscheidungReader;
import de.muenchen.enovaeditor.xml.FlurstueckSplitter;
import de.muenchen.enovaeditor.xml.GrundstueckReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import de.muenchen.enovaeditor.xml.XmlWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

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
    private final List<MessageValidator> validators;

    private final XmlLoader xmlLoader = new XmlLoader();
    private final ErsuchenSachentscheidungChecker checker = new ErsuchenSachentscheidungChecker();
    private final ErsuchenSachentscheidungReader requestReader = new ErsuchenSachentscheidungReader();
    private final FlurstueckSplitter flurstueckSplitter = new FlurstueckSplitter();
    private final GrundstueckReader grundstueckReader = new GrundstueckReader();
    private final HtmlWriter htmlWriter = new HtmlWriter();
    private final ManufacturerInfoLoader manufacturerInfoLoader = new ManufacturerInfoLoader();
    private final CaseworkerContacts caseworkers;
    private final TemplateLoader templateLoader;
    private final XPathTemplateRenderer templateRenderer;
    private final AnswerTransformer answerTransformer;
    private final XmlWriter xmlWriter;

    private EnovaEditor(
            EditorHome home,
            EditorConfiguration configuration,
            Clock clock,
            List<MessageValidator> validators
    ) {
        this.home = home;
        this.configuration = configuration;
        this.clock = clock;
        this.validators = List.copyOf(validators);
        this.caseworkers = new CaseworkerContacts(home);
        this.templateLoader = new TemplateLoader(home.applicationDirectory());
        this.templateRenderer = new XPathTemplateRenderer(home.applicationDirectory());
        this.answerTransformer = new AnswerTransformer(home.applicationDirectory());
        this.xmlWriter = new XmlWriter(home.applicationDirectory());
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

        return new EnovaEditor(home, EditorConfiguration.load(home.applicationDirectory()), clock, List.of());
    }

    /**
     * Derselbe Editor mit zusätzlichen Prüfungen, die beim Öffnen einer Nachricht
     * und nach dem Erzeugen einer Antwort laufen. Ohne Validator gilt eine Nachricht als ungeprüft.
     */
    public EnovaEditor withValidators(List<MessageValidator> validators) {
        return new EnovaEditor(home, configuration, clock, validators);
    }

    public EditorHome home() {
        return home;
    }

    public EditorConfiguration configuration() {
        return configuration;
    }

    public CaseworkerContacts caseworkers() {
        return caseworkers;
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

        return new OpenedMessage(
                xmlFile,
                document,
                flurstueckCount,
                requestCodes,
                validate(document, MessageKind.REQUEST)
        );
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

    /**
     * Die betroffenen Grundstücke der Nachricht in ihrer Reihenfolge. Auf ihre Nummern beziehen sich
     * Teilentscheidungen ({@link DecisionChoice#parcels()}).
     */
    public List<Parcel> parcels(OpenedMessage message) throws AppException {
        Objects.requireNonNull(message, "message");

        List<String> descriptions = grundstueckReader.describe(message.document());
        List<Parcel> parcels = new ArrayList<>();

        for (int i = 0; i < descriptions.size(); i++) {
            parcels.add(new Parcel(i + 1, descriptions.get(i)));
        }

        return parcels;
    }

    /** Ein einzelnes Ersuchen, etwa um es einer Antwort hinzuzufügen. */
    public Request request(String requestCode) throws AppException {
        return new Request(
                requestCode,
                configuration.requestLabel(requestCode),
                configuration.allowedDecisions(requestCode)
        );
    }

    /**
     * Erzeugt die Antwort und speichert sie neben der Eingabedatei.
     * Die Antwort enthält genau die angegebenen Entscheidungen in der angegebenen Reihenfolge, auch wenn die Nachricht
     * weitere oder andere Ersuchen enthält. Derselbe Ersuchen-Code darf mehrfach vorkommen.
     * <p>
     * Teilentscheidungen je Grundstück stehen als eigene Sachentscheidungen in der Antwort; ihr Hinweis nennt die
     * Grundstücke. Zu einem Ersuchen müssen sie zusammen jedes Grundstück genau einmal abdecken.
     */
    public SavedAnswer writeAnswer(OpenedMessage message, AnswerRequest request) throws AppException {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(request, "request");

        List<DecisionAnswer> decisions = checkedDecisions(message, request);

        ManufacturerInfo manufacturerInfo = manufacturerInfoLoader.load();

        AnswerParameters parameters = new AnswerParameters(
                request.fileNumber(),
                UUID.randomUUID().toString(),
                manufacturerInfo,
                request.caseworkerName(),
                request.caseworkersFile().toUri().toString(),
                decisions
        );

        Document answerDocument = answerTransformer.transform(message.document(), parameters);

        OutputPathUtil.OutputPaths outputPaths =
                OutputPathUtil.createOutputPaths(message.path(), "Output", clock);

        xmlWriter.write(answerDocument, outputPaths.xmlPath().toFile());

        return new SavedAnswer(
                answerDocument,
                outputPaths.xmlPath(),
                outputPaths.htmlPath(),
                validate(answerDocument, MessageKind.ANSWER)
        );
    }

    /**
     * Schreibt die HTML-Ansicht einer gespeicherten Antwort.
     * Scheitert dieser Schritt, bleibt die Antwortdatei erhalten.
     *
     * @return die geschriebene Datei {@link SavedAnswer#htmlPath()}
     */
    public Path writeAnswerPreview(SavedAnswer answer) throws AppException {
        TemplateSource outputTemplate = templateLoader.loadOutputTemplate();

        String renderedOutputHtml = templateRenderer.render(outputTemplate, answer.document());

        return htmlWriter.write(renderedOutputHtml, answer.htmlPath());
    }

    /**
     * Ermittelt, in wie viele Einzeldateien sich die Nachricht aufteilen lässt.
     * Scheitert, wenn die Nachricht nicht mehrere Flurstücke enthält.
     */
    public SplitPlan planSplit(OpenedMessage message) throws AppException {

        if (message == null) {
            throw new AppException(
                    "Es ist keine XML-Datei zum Aufteilen geöffnet.",
                    List.of()
            );
        }

        int anzahlFlurstuecke = flurstueckSplitter.countFlurstuecke(message.document());

        if (anzahlFlurstuecke < 2) {
            throw new AppException(
                    "Die XML-Datei enthält nicht mehrere Flurstücke.",
                    List.of()
            );
        }

        return new SplitPlan(
                anzahlFlurstuecke,
                flurstueckSplitter.countWeitereBeschreibungen(message.document())
        );
    }

    /**
     * Teilt die Nachricht auf und speichert die Einzeldateien neben der Eingabedatei.
     * Die Originaldatei bleibt unverändert. Vor dem Speichern wird jedes Teildokument geprüft.
     *
     * @return die gespeicherten Dateien {@code <Name>-Split-<Zeitstempel>-NN.xml}
     * @throws SplitWriteException wenn das Speichern scheitert, nachdem schon Dateien gespeichert wurden
     */
    public List<Path> split(OpenedMessage message, SplitPlan plan) throws AppException {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(plan, "plan");

        List<Document> documents = flurstueckSplitter.split(message.document());

        if (documents.size() != plan.fileCount()) {
            throw new AppException(
                    "Die Anzahl der erzeugten XML-Dokumente stimmt nicht mit der Anzahl der Flurstücke überein.",
                    List.of(
                            new ErrorDetail("Erwartet", String.valueOf(plan.fileCount())),
                            new ErrorDetail("Erzeugt", String.valueOf(documents.size()))
                    )
            );
        }

        for (int i = 0; i < documents.size(); i++) {
            Document document = documents.get(i);

            checker.check(document);

            int count = flurstueckSplitter.countFlurstuecke(document);
            boolean isWeitereRechteDokument = i >= plan.flurstueckCount();

            if (!isWeitereRechteDokument && count != 1) {
                throw new AppException(
                        "Das erzeugte XML-Dokument enthält nicht genau ein Flurstück.",
                        List.of(
                                new ErrorDetail("Teildokument", String.valueOf(i + 1)),
                                new ErrorDetail("Anzahl Flurstücke", String.valueOf(count))
                        )
                );
            }

            if (isWeitereRechteDokument
                    && (count != 0
                    || flurstueckSplitter.countWeitereBeschreibungen(document) != plan.weitereRechteCount())) {
                throw new AppException(
                        "Das erzeugte XML-Dokument enthält nicht alle weiteren betroffenen Rechte.",
                        List.of(
                                new ErrorDetail("Teildokument", String.valueOf(i + 1)),
                                new ErrorDetail("Erwartete weitere Rechte", String.valueOf(plan.weitereRechteCount()))
                        )
                );
            }
        }

        Path outputBase = OutputPathUtil.createOutputPath(message.path(), "Split", "", clock);

        List<Path> savedFiles = new ArrayList<>();

        try {
            for (int i = 0; i < documents.size(); i++) {
                Path outputPath = outputBase.resolveSibling(
                        outputBase.getFileName() + "-%02d.xml".formatted(i + 1)
                );

                xmlWriter.write(documents.get(i), outputPath.toFile());

                savedFiles.add(outputPath);
            }
        } catch (AppException | RuntimeException exception) {
            if (savedFiles.isEmpty()) {
                throw exception;
            }

            throw new SplitWriteException(savedFiles, exception);
        }

        return List.copyOf(savedFiles);
    }

    // Eine Prüfung, die nicht möglich ist, darf weder das Öffnen noch das Speichern verhindern.
    private ValidationReport validate(Document document, MessageKind kind) {

        if (validators.isEmpty()) {
            return ValidationReport.notChecked();
        }

        List<ValidationFinding> findings = new ArrayList<>();

        for (MessageValidator validator : validators) {
            try {
                findings.addAll(validator.validate(document, kind));
            } catch (AppException exception) {
                return new ValidationReport(ValidationReport.Status.NOT_CHECKED, findings, exception);
            }
        }

        return new ValidationReport(
                findings.isEmpty() ? ValidationReport.Status.VALID : ValidationReport.Status.INVALID,
                findings,
                null
        );
    }

    // Die Oberfläche lässt unvollständige Angaben gar nicht zu. Andere Aufrufer müssen hier scheitern.
    private List<DecisionAnswer> checkedDecisions(OpenedMessage message, AnswerRequest request) throws AppException {

        if (request.fileNumber() == null || request.fileNumber().isBlank()) {
            throw new AppException("Für die Antwort fehlt das Aktenzeichen.", List.of());
        }

        if (request.caseworkerName() == null
                || request.caseworkerName().isBlank()
                || request.caseworkersFile() == null) {
            throw new AppException("Für die Antwort ist keine Sachbearbeitung ausgewählt.", List.of());
        }

        if (request.decisions().isEmpty()) {
            throw new AppException("Für die Antwort ist keine Sachentscheidung angegeben.", List.of());
        }

        List<Parcel> parcels = request.decisions().stream().anyMatch(DecisionChoice::isPartial)
                ? parcels(message)
                : List.of();

        checkParcelScopes(message, request.decisions(), parcels.size());

        // Ein Ersuchen kann mehrfach vorkommen; die Antwort folgt dann der Reihenfolge der Angaben wie im Formular.
        List<DecisionAnswer> decisions = new ArrayList<>();

        for (DecisionChoice choice : request.decisions()) {
            String requestCode = choice.requestCode();

            if (!configuration.hasDecisionMapping(requestCode)) {
                throw EditorConfiguration.missingDecisionMapping(requestCode);
            }

            if (!configuration.hasRequestLabel(requestCode)) {
                throw EditorConfiguration.missingRequestLabel(requestCode);
            }

            boolean allowed = configuration.allowedDecisions(requestCode).stream()
                    .anyMatch(entry -> entry.code().equals(choice.decisionCode()));

            if (!allowed) {
                throw new AppException(
                        "Die Sachentscheidung ist für das Ersuchen nicht zulässig.",
                        List.of(
                                new ErrorDetail("Request-Code", requestCode),
                                new ErrorDetail("Decision-Code", String.valueOf(choice.decisionCode()))
                        )
                );
            }

            decisions.add(new DecisionAnswer(
                    requestCode,
                    configuration.requestLabel(requestCode),
                    choice.decisionCode(),
                    choice.isPartial()
                            ? choice.parcels().stream()
                            .map(number -> parcels.get(number - 1).label())
                            .collect(Collectors.joining("; "))
                            : null
            ));
        }

        return decisions;
    }

    // XJustiz verweist von einer Sachentscheidung weder auf ihr Ersuchen noch auf ein Grundstück. Damit die Antwort
    // eindeutig bleibt, deckt jede Gruppe von Teilentscheidungen genau ein Ersuchen und jedes Grundstück einmal ab.
    private static void checkParcelScopes(OpenedMessage message, List<DecisionChoice> choices, int parcelCount)
            throws AppException {

        Map<String, List<DecisionChoice>> byRequest = choices.stream()
                .collect(Collectors.groupingBy(DecisionChoice::requestCode, LinkedHashMap::new, Collectors.toList()));

        for (Map.Entry<String, List<DecisionChoice>> entry : byRequest.entrySet()) {
            String requestCode = entry.getKey();
            List<DecisionChoice> group = entry.getValue();

            if (group.stream().noneMatch(DecisionChoice::isPartial)) {
                continue;
            }

            if (Collections.frequency(message.requestCodes(), requestCode) > 1) {
                throw new AppException(
                        "Teilentscheidungen je Grundstück sind nur für ein Ersuchen möglich, "
                                + "das die Nachricht höchstens einmal enthält.",
                        List.of(new ErrorDetail("Request-Code", requestCode))
                );
            }

            if (!group.stream().allMatch(DecisionChoice::isPartial)) {
                throw new AppException(
                        "Zu einem Ersuchen sind Teilentscheidungen und eine Entscheidung für alle Grundstücke "
                                + "zugleich angegeben.",
                        List.of(new ErrorDetail("Request-Code", requestCode))
                );
            }

            Set<Integer> covered = new TreeSet<>();

            for (DecisionChoice choice : group) {
                for (Integer number : choice.parcels()) {
                    if (number == null || number < 1 || number > parcelCount) {
                        throw new AppException(
                                "Die Nachricht enthält das angegebene Grundstück nicht.",
                                List.of(
                                        new ErrorDetail("Request-Code", requestCode),
                                        new ErrorDetail("Grundstück", String.valueOf(number)),
                                        new ErrorDetail("Grundstücke in der Nachricht", String.valueOf(parcelCount))
                                )
                        );
                    }

                    if (!covered.add(number)) {
                        throw new AppException(
                                "Für ein Grundstück ist zu demselben Ersuchen mehr als eine Entscheidung angegeben.",
                                List.of(
                                        new ErrorDetail("Request-Code", requestCode),
                                        new ErrorDetail("Grundstück", String.valueOf(number))
                                )
                        );
                    }
                }
            }

            List<String> missing = new ArrayList<>();

            for (int number = 1; number <= parcelCount; number++) {
                if (!covered.contains(number)) {
                    missing.add(String.valueOf(number));
                }
            }

            if (!missing.isEmpty()) {
                throw new AppException(
                        "Die Teilentscheidungen zu einem Ersuchen decken nicht alle Grundstücke ab.",
                        List.of(
                                new ErrorDetail("Request-Code", requestCode),
                                new ErrorDetail("Grundstücke ohne Entscheidung", String.join(", ", missing))
                        )
                );
            }
        }
    }
}
