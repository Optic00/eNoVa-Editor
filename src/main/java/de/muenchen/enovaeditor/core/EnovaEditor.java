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
import de.muenchen.enovaeditor.xml.SchriftgutobjekteWriter;
import de.muenchen.enovaeditor.xml.XmlLoader;
import de.muenchen.enovaeditor.xml.XmlWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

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
     * Anlagen werden vor dem Erzeugen gelesen und, wenn ein SHA-256 angegeben ist, gegen ihn geprüft. Sie stehen
     * als weitere Dokumente in den Schriftgutobjekten; die UUID jedes Dokuments ist aus seinem SHA-256 abgeleitet.
     *
     * @throws AttachmentException wenn eine Anlage fehlt, nicht zum SHA-256 passt oder ihr Name doppelt ist
     */
    public SavedAnswer writeAnswer(OpenedMessage message, AnswerRequest request) throws AppException {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(request, "request");

        List<DecisionAnswer> decisions = checkedDecisions(request);
        List<AttachedFile> attachments = checkedAttachments(request.attachments());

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

        requireUnusedFileNames(answerDocument, attachments);

        schriftgutobjekteWriter.append(answerDocument, attachments.stream()
                .map(attachment -> new SchriftgutobjekteWriter.DocumentEntry(
                        attachment.documentId(),
                        attachment.documentClass(),
                        attachment.documentType(),
                        attachment.fileName()))
                .toList());

        OutputPathUtil.OutputPaths outputPaths =
                OutputPathUtil.createOutputPaths(message.path(), "Output", clock);

        xmlWriter.write(answerDocument, outputPaths.xmlPath().toFile());

        return new SavedAnswer(
                answerDocument,
                outputPaths.xmlPath(),
                outputPaths.htmlPath(),
                validate(answerDocument, MessageKind.ANSWER),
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
    private List<DecisionAnswer> checkedDecisions(AnswerRequest request) throws AppException {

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
                    choice.decisionCode()
            ));
        }

        return decisions;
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
}
