package de.muenchen.enovaeditor.core;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerConfigLoader;
import de.muenchen.enovaeditor.config.SenderConfigLoader;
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
import de.muenchen.enovaeditor.xml.SchriftgutobjekteWriter;
import de.muenchen.enovaeditor.xml.GrundstueckReader;
import de.muenchen.enovaeditor.xml.XJustizText;
import de.muenchen.enovaeditor.xml.XmlLoader;
import de.muenchen.enovaeditor.xml.XmlWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Die Fachlogik des Editors ohne Oberfläche: Nachrichten öffnen und prüfen,
 * Vorschau schreiben, Antwort erzeugen und Nachrichten aufteilen.
 * <p>
 * Die Methoden bilden die Arbeitsschritte einzeln ab. Der Aufrufer bestimmt die Reihenfolge
 * und hält die geöffnete Nachricht. Fehler werden als {@link AppException} gemeldet.
 */
public final class EnovaEditor {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}");

    // Rolle der Sachbearbeitung in der Antwort (GDS.Rollenbezeichnung), vergeben in answer-transform.xsl.
    private static final String CASEWORKER_ROLE = "212";

    private final EditorHome home;
    private final EditorConfiguration configuration;
    private final Clock clock;
    private final List<MessageValidator> validators;
    private final ValidationPolicy validationPolicy;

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
    private final SchriftgutobjekteWriter schriftgutobjekteWriter = new SchriftgutobjekteWriter();

    private EnovaEditor(
            EditorHome home,
            EditorConfiguration configuration,
            Clock clock,
            List<MessageValidator> validators,
            ValidationPolicy validationPolicy
    ) {
        this.home = home;
        this.configuration = configuration;
        this.clock = clock;
        this.validators = List.copyOf(validators);
        this.validationPolicy = Objects.requireNonNull(validationPolicy, "validationPolicy");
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
     * Wie {@link #load(EditorHome)}, mit einer eigenen Uhr für die Zeitstempel in Dateinamen
     * und den Erstellungszeitpunkt einer Antwort, wenn der Aufrufer keinen angibt.
     */
    public static EnovaEditor load(EditorHome home, Clock clock) throws AppException {
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(clock, "clock");

        return new EnovaEditor(
                home,
                EditorConfiguration.load(home.applicationDirectory()),
                clock,
                List.of(),
                ValidationPolicy.ADVISORY
        );
    }

    /**
     * Derselbe Editor mit zusätzlichen Prüfungen, die beim Öffnen einer Nachricht
     * und nach dem Erzeugen einer Antwort laufen. Ohne Validator gilt eine Nachricht als ungeprüft.
     */
    public EnovaEditor withValidators(List<MessageValidator> validators) {
        return new EnovaEditor(home, configuration, clock, validators, validationPolicy);
    }

    /**
     * Derselbe Editor mit anderer Wirkung der Prüfungen. Standard ist {@link ValidationPolicy#ADVISORY}.
     * Mit {@link ValidationPolicy#BLOCKING} wird eine Antwort vor dem Speichern geprüft und nur ohne Befund gespeichert.
     */
    public EnovaEditor withValidationPolicy(ValidationPolicy validationPolicy) {
        return new EnovaEditor(home, configuration, clock, validators, validationPolicy);
    }

    /** Die eingerichteten zusätzlichen Prüfungen. */
    public List<MessageValidator> validators() {
        return validators;
    }

    public ValidationPolicy validationPolicy() {
        return validationPolicy;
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
     * Ein Ersuchen, das die Konfiguration nicht kennt, ist nicht {@linkplain Request#isAnswerable() beantwortbar};
     * es hält die übrigen Ersuchen der Nachricht nicht auf.
     */
    public List<Request> requests(OpenedMessage message) throws AppException {

        List<Request> requests = new ArrayList<>();

        for (String requestCode : message.requestCodes()) {
            boolean hasLabel = configuration.hasRequestLabel(requestCode);

            requests.add(hasLabel && configuration.hasDecisionMapping(requestCode)
                    ? request(requestCode)
                    : new Request(
                            requestCode,
                            hasLabel ? configuration.requestLabel(requestCode) : "Unbekanntes Ersuchen",
                            List.of()));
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
     * <p>
     * Ohne Position ({@link DecisionChoice#requestIndex()}) enthält die Antwort genau die angegebenen
     * Entscheidungen in der angegebenen Reihenfolge, auch wenn die Nachricht weitere oder andere Ersuchen enthält;
     * derselbe Ersuchen-Code darf mehrfach vorkommen, wie im Formular der Oberfläche.
     * Mit Position muss an der Stelle ein Ersuchen mit dem angegebenen Code stehen. Entscheidungen mit Position stehen
     * in der Reihenfolge der Ersuchen. Entscheidungen ohne Position dürfen dazukommen, etwa für Fragen, die in der
     * Oberfläche hinzugefügt wurden; sie folgen dahinter in der angegebenen Reihenfolge.
     * <p>
     * Anlagen werden vor dem Erzeugen gelesen und, wenn ein SHA-256 angegeben ist, gegen ihn geprüft. Sie stehen
     * als weitere Dokumente in den Schriftgutobjekten; die UUID jedes Dokuments ist aus seinem SHA-256 abgeleitet.
     * <p>
     * Teilentscheidungen je Grundstück stehen als eigene Sachentscheidungen in der Antwort; ihr Hinweis nennt die
     * Grundstücke. Zu einem Ersuchen müssen sie zusammen jedes Grundstück genau einmal abdecken.
     *
     * @throws AnswerRejectedException wenn Positionen und Codes nicht zur Nachricht passen
     * @throws AttachmentException wenn eine Anlage fehlt, nicht zum SHA-256 passt oder ihr Name doppelt ist
     * @throws ValidationFailedException mit {@link ValidationPolicy#BLOCKING}, wenn die Antwort einen Befund hat
     *                                   oder nicht geprüft werden konnte; es wird dann nichts gespeichert
     */
    public SavedAnswer writeAnswer(OpenedMessage message, AnswerRequest request) throws AppException {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(request, "request");

        List<DecisionAnswer> decisions = checkedDecisions(message, request);
        List<AttachedFile> attachments = checkedAttachments(request.attachments());

        String fileNumber = XJustizText.requireValid(request.fileNumber(), XJustizText.Type.C,
                "Das Aktenzeichen enthält ein Zeichen, das XJustiz nicht zulässt.");
        new SenderConfigLoader(home.applicationDirectory()).requireConfiguredSender();
        new CaseworkerConfigLoader().requireValidText(request.caseworkersFile(), request.caseworkerName());

        String messageId = messageId(request);
        OffsetDateTime createdAt = request.createdAt() != null
                ? request.createdAt()
                : OffsetDateTime.now(clock);

        ManufacturerInfo manufacturerInfo = manufacturerInfoLoader.load();

        AnswerParameters parameters = new AnswerParameters(
                fileNumber,
                messageId,
                createdAt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                manufacturerInfo,
                request.caseworkerName(),
                request.caseworkersFile().toUri().toString(),
                decisions
        );

        Document answerDocument = answerTransformer.transform(message.document(), parameters);

        requireMessageId(answerDocument, messageId);
        requireCreatedAt(answerDocument, parameters.createdAt());
        requireCaseworker(message.document(), answerDocument);

        requireUnusedFileNames(answerDocument, attachments);

        schriftgutobjekteWriter.append(answerDocument, attachments.stream()
                .map(attachment -> new SchriftgutobjekteWriter.DocumentEntry(
                        attachment.documentId(),
                        attachment.documentClass(),
                        attachment.documentType(),
                        attachment.fileName()))
                .toList());

        // Geprüft wird vor dem Speichern, damit eine abgelehnte Antwort keine Datei hinterlässt.
        ValidationReport validation = validate(answerDocument, MessageKind.ANSWER);

        if (validationPolicy == ValidationPolicy.BLOCKING && !validation.isValid()) {
            throw new ValidationFailedException(validation);
        }

        OutputPathUtil.OutputPaths outputPaths =
                OutputPathUtil.createOutputPaths(message.path(), "Output", clock);

        // Der Hash stammt aus den geschriebenen Bytes, berechnet vor dem Veröffentlichen; nach dem Schreiben
        // folgt kein Schritt mehr, der scheitern kann. Eine bestehende Datei wird nie ersetzt.
        String sha256 = xmlWriter.write(answerDocument, outputPaths.xmlPath().toFile());

        return new SavedAnswer(
                answerDocument,
                outputPaths.xmlPath(),
                outputPaths.htmlPath(),
                validation,
                messageId,
                createdAt,
                sha256,
                attachments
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
    // Jede Prüfung läuft und wird einzeln ausgewiesen, auch wenn eine andere nicht möglich war.
    private ValidationReport validate(Document document, MessageKind kind) {
        List<ValidationReport.Check> checks = new ArrayList<>();

        for (MessageValidator validator : validators) {
            try {
                List<ValidationFinding> findings = validator.validate(document, kind);
                checks.add(new ValidationReport.Check(
                        validator.name(),
                        findings.isEmpty() ? ValidationReport.Status.VALID : ValidationReport.Status.INVALID,
                        findings,
                        null
                ));
            } catch (AppException exception) {
                checks.add(new ValidationReport.Check(
                        validator.name(), ValidationReport.Status.NOT_CHECKED, List.of(), exception));
            }
        }

        return ValidationReport.of(checks);
    }

    // XJustiz verlangt für die eigene Nachrichten-ID eine UUID in der Schreibweise 8-4-4-4-12.
    private static String messageId(AnswerRequest request) throws AppException {

        if (request.messageId() == null) {
            return UUID.randomUUID().toString();
        }

        if (!UUID_PATTERN.matcher(request.messageId()).matches()) {
            throw new AppException(
                    "Die Nachrichten-ID ist keine UUID.",
                    List.of(new ErrorDetail("Nachrichten-ID", request.messageId()))
            );
        }

        return request.messageId();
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

        boolean anyIndexed = request.decisions().stream().anyMatch(choice -> choice.requestIndex() != null);

        List<Parcel> parcels = request.decisions().stream().anyMatch(DecisionChoice::isPartial)
                ? parcels(message)
                : List.of();

        checkParcelScopes(message, request.decisions(), parcels.size());
        checkPositions(message, request.decisions());

        // Ohne Position folgt die Antwort der Reihenfolge der Angaben, wie im Formular. Mit Position stehen die
        // Ersuchen der Nachricht in ihrer Reihenfolge vorn, hinzugefügte Fragen dahinter.
        List<DecisionChoice> choices = anyIndexed
                ? Stream.concat(
                        request.decisions().stream()
                                .filter(choice -> choice.requestIndex() != null)
                                .sorted(Comparator.comparing(DecisionChoice::requestIndex)),
                        request.decisions().stream()
                                .filter(choice -> choice.requestIndex() == null))
                .toList()
                : request.decisions();

        if (request.complete()) {
            requireEveryRequest(message, choices);
        }

        List<Integer> positions = positions(message, choices);
        List<String> requestNotes = requestNotes(message);

        List<DecisionAnswer> decisions = new ArrayList<>();

        for (int i = 0; i < choices.size(); i++) {
            DecisionChoice choice = choices.get(i);
            Integer position = positions.get(i);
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
                    position,
                    position == null ? null : requestNotes.get(position - 1),
                    choice.isPartial()
                            ? choice.parcels().stream()
                            .map(number -> parcels.get(number - 1).label())
                            .collect(Collectors.joining("; "))
                            : null
            ));
        }

        return decisions;
    }

    // Prüft jede angegebene Position gegen die Nachricht.
    private static void checkPositions(OpenedMessage message, List<DecisionChoice> choices)
            throws AnswerRejectedException {

        List<String> codes = message.requestCodes();
        Set<Integer> seen = new HashSet<>();
        Set<Integer> partial = new HashSet<>();

        for (DecisionChoice choice : choices) {
            if (choice.requestIndex() == null) {
                continue;
            }

            int index = choice.requestIndex();

            if (index < 1 || index > codes.size()) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.REQUEST_INDEX_UNKNOWN,
                        index,
                        "Die Nachricht enthält kein Ersuchen an dieser Position.",
                        List.of(
                                new ErrorDetail("Position", String.valueOf(index)),
                                new ErrorDetail("Anzahl Ersuchen", String.valueOf(codes.size()))
                        )
                );
            }

            if (!codes.get(index - 1).equals(choice.requestCode())) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.ANSWER_MISMATCH,
                        index,
                        "An dieser Position steht ein Ersuchen mit anderem Code.",
                        List.of(
                                new ErrorDetail("Position", String.valueOf(index)),
                                new ErrorDetail("Angegebener Request-Code", String.valueOf(choice.requestCode())),
                                new ErrorDetail("Request-Code in der Nachricht", codes.get(index - 1))
                        )
                );
            }

            // Teilentscheidungen teilen sich ihre Position; ihre Vollständigkeit prüft checkParcelScopes.
            if (choice.isPartial() && partial.contains(index)) {
                continue;
            }

            if (choice.isPartial()) {
                partial.add(index);
            }

            if (!seen.add(index)) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.ANSWER_DUPLICATE,
                        index,
                        "Das Ersuchen an dieser Position ist mehrfach beantwortet.",
                        List.of(new ErrorDetail("Position", String.valueOf(index)))
                );
            }
        }
    }

    // Entscheidungen mit Position belegen ihre Stelle; jede ohne Position gilt dem ersten noch offenen Ersuchen
    // mit ihrem Code. Für eine vollständige Antwort muss danach jedes Ersuchen belegt sein.
    private static void requireEveryRequest(OpenedMessage message, List<DecisionChoice> choices)
            throws AnswerRejectedException {

        List<String> codes = message.requestCodes();
        List<Integer> open = new ArrayList<>();

        for (int index = 1; index <= codes.size(); index++) {
            open.add(index);
        }

        choices.stream().map(DecisionChoice::requestIndex).filter(Objects::nonNull).forEach(open::remove);

        Set<String> partialCodes = new HashSet<>();

        for (DecisionChoice choice : choices) {
            if (choice.requestIndex() != null) {
                continue;
            }

            if (choice.isPartial() && !partialCodes.add(choice.requestCode())) {
                continue;
            }

            Integer match = open.stream()
                    .filter(index -> codes.get(index - 1).equals(choice.requestCode()))
                    .findFirst()
                    .orElse(null);

            if (match == null) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.ANSWER_MISMATCH,
                        null,
                        "Die Nachricht enthält kein offenes Ersuchen mit diesem Code.",
                        List.of(new ErrorDetail("Request-Code", String.valueOf(choice.requestCode())))
                );
            }

            open.remove(match);
        }

        if (!open.isEmpty()) {
            throw missingAnswer(open.getFirst(), codes.get(open.getFirst() - 1));
        }
    }

    // Nur bei einem wiederholten Ersuchen nennt der Hinweis Position und Hinweis des Ersuchens,
    // damit sich die Antwort auf eine Nachricht ohne Wiederholung nicht ändert (dort null).
    // Ohne angegebene Position gilt eine Entscheidung dem ersten noch offenen Vorkommen ihres Codes.
    private static List<Integer> positions(OpenedMessage message, List<DecisionChoice> choices) {
        List<String> codes = message.requestCodes();
        Set<Integer> taken = choices.stream().map(DecisionChoice::requestIndex).filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        List<Integer> positions = new ArrayList<>();

        for (DecisionChoice choice : choices) {
            Integer position = choice.requestIndex();

            if (codes.stream().filter(code -> code.equals(choice.requestCode())).count() < 2) {
                position = null;
            } else if (position == null) {
                position = IntStream.rangeClosed(1, codes.size()).boxed()
                        .filter(index -> codes.get(index - 1).equals(choice.requestCode()) && taken.add(index))
                        .findFirst()
                        .orElse(null);
            }

            positions.add(position);
        }

        return positions;
    }

    private static AnswerRejectedException missingAnswer(int index, String requestCode) {
        return new AnswerRejectedException(
                AnswerRejectedException.Reason.ANSWER_MISSING,
                index,
                "Für ein Ersuchen der Nachricht fehlt die Entscheidung.",
                List.of(
                        new ErrorDetail("Position", String.valueOf(index)),
                        new ErrorDetail("Request-Code", requestCode)
                )
        );
    }

    private List<String> requestNotes(OpenedMessage message) throws AppException {
        List<String> notes = new ArrayList<>();

        for (Node request : requestReader.read(message.document())) {
            notes.add(requestReader.readRequestNote(request));
        }

        return notes;
    }

    // Die UUID hängt nur vom Inhalt ab: Dieselbe Datei ergibt dasselbe Dokument, eine geänderte ein anderes.
    private static List<AttachedFile> checkedAttachments(List<Attachment> attachments) throws AppException {
        List<AttachedFile> checked = new ArrayList<>();
        Set<String> fileNames = new HashSet<>();

        for (Attachment attachment : attachments) {
            Path file = attachment.file();

            if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
                throw new AttachmentException(
                        AttachmentException.Reason.ATTACHMENT_MISSING,
                        "Die Anlage wurde nicht gefunden oder ist nicht lesbar.",
                        List.of(new ErrorDetail("Datei", file.toString()))
                );
            }

            String fileName = file.getFileName().toString();

            // Groß- und Kleinschreibung zählen nicht: Auf manchen Systemen wäre es dieselbe Datei.
            if (!fileNames.add(fileName.toLowerCase(Locale.ROOT))) {
                throw new AttachmentException(
                        AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE,
                        "Zwei Anlagen haben denselben Dateinamen.",
                        List.of(new ErrorDetail("Dateiname", fileName))
                );
            }

            String sha256 = FileHashes.sha256(file);

            if (attachment.sha256() != null && !attachment.sha256().strip().equalsIgnoreCase(sha256)) {
                throw new AttachmentException(
                        AttachmentException.Reason.ATTACHMENT_HASH,
                        "Der Inhalt der Anlage passt nicht zum angegebenen SHA-256.",
                        List.of(
                                new ErrorDetail("Datei", file.toString()),
                                new ErrorDetail("Erwartet", attachment.sha256().strip()),
                                new ErrorDetail("Tatsächlich", sha256)
                        )
                );
            }

            // Aus Inhalt und Dateiname: wiederholbar, aber verschieden für gleiche Inhalte unter anderem Namen.
            String documentId = UUID.nameUUIDFromBytes(
                    (sha256 + "/" + fileName).getBytes(StandardCharsets.UTF_8)).toString();

            checked.add(new AttachedFile(
                    file, fileName, documentId, sha256, attachment.documentClass(), attachment.documentType()));
        }

        return checked;
    }

    // Das Ergebnis meldet die Nachrichten-ID; sie muss dann auch in der Antwort stehen.
    private static void requireMessageId(Document answer, String messageId) throws AppException {
        var ids = answer.getElementsByTagNameNS("http://www.xjustiz.de", "eigeneNachrichtenID");

        for (int i = 0; i < ids.getLength(); i++) {
            if (messageId.equals(ids.item(i).getTextContent().strip())) {
                return;
            }
        }

        throw new AppException(
                "Die Nachrichten-ID konnte nicht in die Antwort übernommen werden.",
                List.of(new ErrorDetail("Nachrichten-ID", messageId))
        );
    }

    // Eine Anlage darf keinen Dateinamen tragen, den die Antwort schon nennt, etwa xjustiz_nachricht.xml.
    // Unter diesen Namen wird die Antwort selbst samt Signatur versendet, auch wenn die Antwort sie nicht nennt.
    private static final Set<String> RESERVED_FILE_NAMES = Set.of("xjustiz_nachricht.xml", "xjustiz_nachricht.xml.pkcs7");

    private static void requireUnusedFileNames(Document answer, List<AttachedFile> attachments) throws AppException {
        Set<String> used = new HashSet<>(RESERVED_FILE_NAMES);
        var names = answer.getElementsByTagNameNS("http://www.xjustiz.de", "dateiname");

        for (int i = 0; i < names.getLength(); i++) {
            used.add(names.item(i).getTextContent().strip().toLowerCase(Locale.ROOT));
        }

        for (AttachedFile attachment : attachments) {
            if (used.contains(attachment.fileName().toLowerCase(Locale.ROOT))) {
                throw new AttachmentException(
                        AttachmentException.Reason.ATTACHMENT_NAME_DUPLICATE,
                        "Die Antwort enthält schon eine Datei mit dem Namen der Anlage.",
                        List.of(new ErrorDetail("Dateiname", attachment.fileName()))
                );
            }
        }
    }

    // Ohne die Sachbearbeitung wäre die Antwort schemagültig, aber niemandem zugeordnet.
    private static void requireCaseworker(Document message, Document answer) throws AppException {
        if (caseworkerRoles(answer) <= caseworkerRoles(message)) {
            throw new AppException("Die Sachbearbeitung konnte nicht in die Antwort übernommen werden.", List.of());
        }
    }

    private static int caseworkerRoles(Document document) {
        var roles = document.getElementsByTagNameNS("http://www.xjustiz.de", "rollenbezeichnung");
        int count = 0;

        for (int i = 0; i < roles.getLength(); i++) {
            if (CASEWORKER_ROLE.equals(roles.item(i).getTextContent().strip())) {
                count++;
            }
        }

        return count;
    }

    // Wie die Nachrichten-ID muss auch der gemeldete Erstellungszeitpunkt in der Antwort stehen.
    private static void requireCreatedAt(Document answer, String createdAt) throws AppException {
        var times = answer.getElementsByTagNameNS("http://www.xjustiz.de", "erstellungszeitpunkt");

        for (int i = 0; i < times.getLength(); i++) {
            if (createdAt.equals(times.item(i).getTextContent().strip())) {
                return;
            }
        }

        throw new AppException(
                "Der Erstellungszeitpunkt konnte nicht in die Antwort übernommen werden.",
                List.of(new ErrorDetail("Erstellungszeitpunkt", createdAt))
        );
    }
    // Ein Ersuchen, das die Nachricht einmal enthält, ist mit und ohne Position dasselbe.
    private static String requestKey(OpenedMessage message, DecisionChoice choice) {
        if (choice.requestIndex() != null) {
            return "#" + choice.requestIndex();
        }

        List<String> codes = message.requestCodes();

        return Collections.frequency(codes, choice.requestCode()) == 1
                ? "#" + (codes.indexOf(choice.requestCode()) + 1)
                : "=" + choice.requestCode();
    }

    // XJustiz verweist von einer Sachentscheidung weder auf ihr Ersuchen noch auf ein Grundstück. Damit die Antwort
    // eindeutig bleibt, deckt jede Gruppe von Teilentscheidungen genau ein Ersuchen und jedes Grundstück einmal ab.
    private static void checkParcelScopes(OpenedMessage message, List<DecisionChoice> choices, int parcelCount)
            throws AnswerRejectedException {

        Map<String, List<DecisionChoice>> byRequest = choices.stream()
                .collect(Collectors.groupingBy(
                        choice -> requestKey(message, choice), LinkedHashMap::new, Collectors.toList()));

        for (Map.Entry<String, List<DecisionChoice>> entry : byRequest.entrySet()) {
            List<DecisionChoice> group = entry.getValue();
            String requestCode = group.getFirst().requestCode();
            Integer requestIndex = entry.getKey().startsWith("#")
                    ? Integer.valueOf(entry.getKey().substring(1))
                    : null;

            if (group.stream().noneMatch(DecisionChoice::isPartial)) {
                continue;
            }

            if (group.getFirst().requestIndex() == null
                    && Collections.frequency(message.requestCodes(), requestCode) > 1) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.PARCEL_REQUEST_AMBIGUOUS,
                        requestIndex,
                        "Teilentscheidungen je Grundstück sind für ein Ersuchen, das die Nachricht mehrfach enthält, "
                                + "nur mit Position möglich.",
                        List.of(new ErrorDetail("Request-Code", requestCode))
                );
            }

            if (!group.stream().allMatch(DecisionChoice::isPartial)) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.PARCEL_SCOPE_MIXED,
                        requestIndex,
                        "Zu einem Ersuchen sind Teilentscheidungen und eine Entscheidung für alle Grundstücke "
                                + "zugleich angegeben.",
                        List.of(new ErrorDetail("Request-Code", requestCode))
                );
            }

            Set<Integer> covered = new TreeSet<>();

            for (DecisionChoice choice : group) {
                for (Integer number : choice.parcels()) {
                    if (number == null || number < 1 || number > parcelCount) {
                        throw new AnswerRejectedException(
                                AnswerRejectedException.Reason.PARCEL_UNKNOWN,
                                requestIndex,
                                "Die Nachricht enthält das angegebene Grundstück nicht.",
                                List.of(
                                        new ErrorDetail("Request-Code", requestCode),
                                        new ErrorDetail("Grundstück", String.valueOf(number)),
                                        new ErrorDetail("Grundstücke in der Nachricht", String.valueOf(parcelCount))
                                )
                        );
                    }

                    if (!covered.add(number)) {
                        throw new AnswerRejectedException(
                                AnswerRejectedException.Reason.PARCEL_DUPLICATE,
                                requestIndex,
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
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.PARCEL_MISSING,
                        requestIndex,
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
