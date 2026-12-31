package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerEntry;
import de.muenchen.enovaeditor.core.AnswerRejectedException;
import de.muenchen.enovaeditor.core.AnswerRequest;
import de.muenchen.enovaeditor.core.AttachedFile;
import de.muenchen.enovaeditor.core.Attachment;
import de.muenchen.enovaeditor.core.CaseworkerContacts;
import de.muenchen.enovaeditor.core.DecisionChoice;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.OpenedMessage;
import de.muenchen.enovaeditor.core.SavedAnswer;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Command(
        name = "answer",
        description = "Erzeugt die Antwort auf eine Nachricht und speichert sie neben der Datei.",
        synopsisHeading = "Aufruf: ",
        descriptionHeading = "%n",
        parameterListHeading = "%nParameter:%n",
        optionListHeading = "%nOptionen:%n"
)
final class AnswerCommand implements Callable<Integer> {

    private static final Pattern DECISION = Pattern.compile("(?:(\\d+):)?([^=:]+)=(.+)");
    private static final Pattern OMISSION = Pattern.compile("(\\d+):(.+)");

    @ParentCommand
    private EnovaCli cli;

    @Parameters(paramLabel = "DATEI", description = "XJustiz-Nachricht mit Ersuchen um Sachentscheidung.")
    private Path file;

    @Option(names = "--file-number", required = true, paramLabel = "AKTENZEICHEN",
            description = "Aktenzeichen der Behörde.")
    private String fileNumber;

    @Option(names = "--caseworker", paramLabel = "NAME",
            description = "Name der Sachbearbeitung, wie er in den Kontaktdaten steht. "
                    + "Kann entfallen, wenn persönliche Kontaktdaten hinterlegt sind.")
    private String caseworker;

    @Option(names = "--decision", paramLabel = "[POSITION:]ERSUCHEN=ENTSCHEIDUNG[@GRUNDSTÜCKE]",
            description = "Sachentscheidung zu einem Ersuchen, zum Beispiel 011=019. Je Ersuchen einmal angeben, "
                    + "bei einem Ersuchen, das die Nachricht mehrfach enthält, je Vorkommen. "
                    + "Mit @ und den Nummern der Grundstücke aus „check“ gilt die Entscheidung nur für diese "
                    + "Grundstücke (Teilentscheidung), zum Beispiel 004=005@1 und 004=031@2,3. "
                    + "Die Teilentscheidungen zu einem Ersuchen müssen jedes Grundstück genau einmal abdecken. "
                    + "Die Reihenfolge der Angaben ist die Reihenfolge in der Antwort. "
                    + "Eine Entscheidung zu einem Ersuchen, das die Nachricht nicht enthält, wird hinzugefügt "
                    + "wie mit „Frage hinzufügen“ in der Oberfläche. "
                    + "Mit Position, zum Beispiel 2:018=003, gilt die Entscheidung dem Ersuchen an dieser Stelle "
                    + "der Nachricht (siehe check). Dann tragen alle Entscheidungen zu Ersuchen der Nachricht eine "
                    + "Position, und die Antwort folgt der Reihenfolge der Ersuchen.")
    private List<String> decisions = new ArrayList<>();

    @Option(names = "--omit", paramLabel = "[POSITION:]ERSUCHEN",
            description = "Ersuchen der Nachricht, das ausdrücklich nicht beantwortet wird; "
                    + "bei einem mehrfach enthaltenen Ersuchen alle Vorkommen. "
                    + "Bei Entscheidungen mit Position ebenfalls mit Position, zum Beispiel 2:018.")
    private List<String> omitted = new ArrayList<>();

    @Option(names = "--message-id", paramLabel = "UUID",
            description = "Nachrichten-ID der Antwort. Ohne Angabe wird eine neue erzeugt.")
    private String messageId;

    @Option(names = "--created-at", paramLabel = "ZEITPUNKT",
            description = "Erstellungszeitpunkt der Antwort mit Zeitzone, zum Beispiel 2026-12-06T12:00:00+01:00. "
                    + "Ohne Angabe gilt die aktuelle Zeit. Mit --message-id ergeben gleiche Eingaben dieselbe Datei.")
    private String createdAt;

    @ArgGroup(exclusive = false, multiplicity = "0..*", heading = "%nAnlagen:%n")
    private List<AttachmentOptions> attachments = new ArrayList<>();

    static final class AttachmentOptions {

        @Option(names = "--attachment", required = true, paramLabel = "DATEI",
                description = "Datei, die als weiteres Dokument in die Antwort aufgenommen wird, zum Beispiel "
                        + "der Bescheid als PDF. Sie wird nicht kopiert; sie gehört unter ihrem Namen zur Antwort.")
        private Path file;

        @Option(names = "--attachment-sha256", paramLabel = "HEX",
                description = "Erwarteter SHA-256 der vorangehenden Anlage. Passt er nicht, wird nichts gespeichert.")
        private String sha256;

        @Option(names = "--attachment-class", paramLabel = "CODE",
                description = "Dokumentklasse der vorangehenden Anlage (GDS.Dokumentklasse), Standard 017 Bescheid.")
        private String documentClass;

        @Option(names = "--attachment-type", paramLabel = "CODE",
                description = "Dokumenttyp der vorangehenden Anlage (GDS.Dokumenttyp), Standard 105.")
        private String documentType;

        Attachment toAttachment() {
            return new Attachment(file.toAbsolutePath().normalize(), sha256, documentClass, documentType);
        }
    }

    @Option(names = "--no-html",
            description = "Erzeugt keine HTML-Ansicht der Antwort.")
    private boolean noHtml;

    @Override
    public Integer call() throws Exception {
        PrintWriter out = cli.out();
        EnovaEditor editor = cli.editor();

        OpenedMessage message = editor.open(file.toAbsolutePath().normalize());

        List<DecisionChoice> choices = parseDecisions();
        requireDecisionForEveryRequest(message, choices);

        CaseworkerContacts.Result contacts = editor.caseworkers().read();

        SavedAnswer answer = editor.writeAnswer(message, new AnswerRequest(
                fileNumber,
                selectCaseworker(contacts).name(),
                contacts.file(),
                choices
        ).withIdentity(messageId, parseCreatedAt())
                .withAttachments(attachments.stream().map(AttachmentOptions::toAttachment).toList()));

        if (cli.json()) {
            return printJson(editor, message, answer);
        }

        out.println("Antwort: " + answer.xmlPath());
        out.println("SHA-256: " + answer.sha256());

        for (AttachedFile attached : answer.attachments()) {
            out.println("Anlage: " + attached.fileName() + " (SHA-256 " + attached.sha256() + ")");
        }
        cli.printValidation("der Antwort", answer.validation());

        if (noHtml) {
            return ExitCodes.OK;
        }

        try {
            out.println("HTML-Ansicht: " + writePreview(editor, answer));
        } catch (AppException exception) {
            cli.err().println("Die Antwort-XML wurde erfolgreich gespeichert. "
                    + "Die HTML-Ansicht konnte nicht erstellt werden.");
            ProblemPrinter.print(cli.err(), exception, cli.stackTrace());

            return ExitCodes.PARTIAL;
        }

        return ExitCodes.OK;
    }

    // Die Antwort ist hier schon gespeichert. Kein Fehler der Ansicht darf das verdecken, auch kein unerwarteter.
    private static Path writePreview(EnovaEditor editor, SavedAnswer answer) throws AppException {
        try {
            return editor.writeAnswerPreview(answer);
        } catch (RuntimeException | StackOverflowError | OutOfMemoryError unexpected) {
            throw new AppException(
                    "Beim Erstellen der HTML-Ansicht ist ein unerwarteter Fehler aufgetreten.",
                    List.of(new ErrorDetail("Ursache", unexpected.toString())),
                    unexpected
            );
        }
    }

    private int printJson(EnovaEditor editor, OpenedMessage message, SavedAnswer answer) {
        Path html = null;
        AppException htmlProblem = null;

        if (!noHtml) {
            try {
                html = writePreview(editor, answer);
            } catch (AppException exception) {
                htmlProblem = exception;

                if (cli.stackTrace()) {
                    exception.printStackTrace(cli.err());
                }
            }
        }

        Map<String, Object> result = JsonResults.result(
                "answer",
                htmlProblem == null ? JsonResults.OK : JsonResults.PARTIAL
        );
        result.put("file", message.path().toString());
        result.put("answer", answer.xmlPath().toString());
        result.put("html", html == null ? null : html.toString());
        result.put("validation", JsonResults.validation(answer.validation()));
        result.put("messageId", answer.messageId());
        result.put("createdAt", answer.createdAt().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        result.put("sha256", answer.sha256());
        result.put("attachments", JsonResults.attachments(answer.attachments()));

        if (htmlProblem != null) {
            result.put("error", JsonResults.error(htmlProblem));
        }

        cli.printJson(result);

        return htmlProblem == null ? ExitCodes.OK : ExitCodes.PARTIAL;
    }

    private OffsetDateTime parseCreatedAt() throws AppException {

        if (createdAt == null) {
            return null;
        }

        try {
            return OffsetDateTime.parse(createdAt);
        } catch (DateTimeParseException exception) {
            throw new AppException(
                    "Die Angabe zu --created-at ist kein Zeitpunkt mit Zeitzone wie 2026-12-06T12:00:00+01:00.",
                    List.of(new ErrorDetail("Angabe", createdAt))
            );
        }
    }

    private List<DecisionChoice> parseDecisions() throws AppException {
        List<DecisionChoice> choices = new ArrayList<>();

        for (String decision : decisions) {
            int scope = decision.indexOf('@');
            Matcher matcher = DECISION.matcher(scope < 0 ? decision : decision.substring(0, scope));

            if (!matcher.matches() || matcher.group(2).isBlank() || matcher.group(3).isBlank()) {
                throw new AppException(
                        "Die Angabe zu --decision hat nicht die Form ERSUCHEN=ENTSCHEIDUNG "
                                + "oder POSITION:ERSUCHEN=ENTSCHEIDUNG, jeweils mit @GRUNDSTÜCKE.",
                        List.of(new ErrorDetail("Angabe", decision))
                );
            }

            choices.add(new DecisionChoice(
                    matcher.group(2).trim(),
                    matcher.group(3).trim(),
                    matcher.group(1) == null ? null : parsePosition(matcher.group(1), decision),
                    scope < 0 ? List.of() : parseParcels(decision.substring(scope + 1), decision)
            ));
        }

        return choices;
    }

    private static List<Integer> parseParcels(String parcels, String decision) throws AppException {
        List<Integer> numbers = new ArrayList<>();

        for (String number : parcels.split(",", -1)) {
            if (!number.strip().matches("[1-9][0-9]{0,5}")) {
                throw new AppException(
                        "Die Grundstücke zu --decision sind nicht als Nummern ab 1 angegeben, zum Beispiel 004=005@1,2.",
                        List.of(new ErrorDetail("Angabe", decision))
                );
            }

            numbers.add(Integer.parseInt(number.strip()));
        }

        return numbers;
    }

    // In der Oberfläche steht jedes Ersuchen sichtbar im Formular. Hier darf keines unbemerkt fehlen.
    // Ein Ersuchen, das die Nachricht mehrfach enthält, braucht ebenso viele Entscheidungen, in der Reihenfolge der Nachricht.
    private void requireDecisionForEveryRequest(OpenedMessage message, List<DecisionChoice> choices)
            throws AppException {

        // Eine Position bei --decision oder --omit schaltet auf die Zuordnung über Positionen um.
        if (choices.stream().anyMatch(choice -> choice.requestIndex() != null)
                || omitted.stream().anyMatch(omission -> OMISSION.matcher(omission).matches())) {
            requireDecisionForEveryPosition(message, choices);
            return;
        }

        Map<String, Long> requested = message.requestCodes().stream()
                .collect(Collectors.groupingBy(code -> code, LinkedHashMap::new, Collectors.counting()));
        // Die Teilentscheidungen zu einem Ersuchen beantworten es gemeinsam einmal; ihre Vollständigkeit prüft der Kern.
        Map<String, Long> answered = choices.stream()
                .collect(Collectors.groupingBy(DecisionChoice::requestCode, LinkedHashMap::new,
                        Collectors.collectingAndThen(Collectors.toList(), AnswerCommand::answerCount)));

        for (String omittedCode : omitted) {
            if (!requested.containsKey(omittedCode)) {
                throw new AppException(
                        "Das mit --omit angegebene Ersuchen ist in der Nachricht nicht enthalten.",
                        List.of(new ErrorDetail("Request-Code", omittedCode))
                );
            }

            if (answered.containsKey(omittedCode)) {
                throw new AppException(
                        "Ein Ersuchen ist zugleich mit --decision beantwortet und mit --omit weggelassen.",
                        List.of(new ErrorDetail("Request-Code", omittedCode))
                );
            }
        }

        // Eine hinzugefügte Frage steht wie im Formular nur einmal in der Antwort.
        for (Map.Entry<String, Long> decision : answered.entrySet()) {
            if (!requested.containsKey(decision.getKey()) && decision.getValue() > 1) {
                throw new AppException(
                        "Ein Ersuchen, das die Nachricht nicht enthält, ist mehrfach beantwortet.",
                        List.of(new ErrorDetail("Request-Code", decision.getKey()))
                );
            }
        }

        for (Map.Entry<String, Long> request : requested.entrySet()) {
            String requestCode = request.getKey();
            long decisionCount = answered.getOrDefault(requestCode, 0L);

            if (omitted.contains(requestCode)) {
                continue;
            }

            if (decisionCount == 0) {
                throw new AppException(
                        "Für ein Ersuchen der Nachricht ist keine Entscheidung angegeben. "
                                + "Geben Sie sie mit --decision an oder lassen Sie das Ersuchen mit --omit ausdrücklich weg.",
                        List.of(new ErrorDetail("Request-Code", requestCode))
                );
            }

            if (decisionCount != request.getValue()) {
                throw new AppException(
                        "Die Nachricht enthält das Ersuchen mehrfach. Geben Sie je Vorkommen ein --decision an, "
                                + "in der Reihenfolge der Nachricht.",
                        List.of(
                                new ErrorDetail("Request-Code", requestCode),
                                new ErrorDetail("Vorkommen in der Nachricht", String.valueOf(request.getValue())),
                                new ErrorDetail("Angegebene Entscheidungen", String.valueOf(decisionCount))
                        )
                );
            }
        }
    }

    private void requireDecisionForEveryPosition(OpenedMessage message, List<DecisionChoice> choices)
            throws AppException {

        List<String> codes = message.requestCodes();
        Set<Integer> answered = new HashSet<>();
        Set<String> added = new HashSet<>();
        // Teilentscheidungen zu einem Ersuchen beantworten es gemeinsam; ihre Vollständigkeit prüft der Kern.
        Set<String> partial = new HashSet<>();

        // Erst jede angegebene Position prüfen, damit ein Fehler dort nicht als fehlende Antwort erscheint.
        for (DecisionChoice choice : choices) {
            if (choice.isPartial()
                    && !partial.add(choice.requestIndex() + ":" + choice.requestCode())) {
                continue;
            }

            if (choice.requestIndex() != null) {
                String angabe = choice.requestIndex() + ":" + choice.requestCode() + "=" + choice.decisionCode();
                checkPosition(codes, choice.requestIndex(), choice.requestCode(), "--decision", angabe);

                if (!answered.add(choice.requestIndex())) {
                    throw new AnswerRejectedException(
                            AnswerRejectedException.Reason.ANSWER_DUPLICATE,
                            choice.requestIndex(),
                            "Das Ersuchen an dieser Position ist mehrfach beantwortet.",
                            List.of(new ErrorDetail("Position", String.valueOf(choice.requestIndex())))
                    );
                }
            } else if (codes.contains(choice.requestCode())) {
                throw new AppException(
                        "Bei Entscheidungen mit Position braucht jedes Ersuchen der Nachricht eine Position.",
                        List.of(new ErrorDetail("Request-Code", choice.requestCode()))
                );
            } else if (!added.add(choice.requestCode())) {
                throw new AppException(
                        "Ein Ersuchen, das die Nachricht nicht enthält, ist mehrfach beantwortet.",
                        List.of(new ErrorDetail("Request-Code", choice.requestCode()))
                );
            }
        }

        Set<Integer> omittedPositions = new HashSet<>();

        for (String omission : omitted) {
            Matcher matcher = OMISSION.matcher(omission);

            if (!matcher.matches()) {
                throw new AppException(
                        "Bei Entscheidungen mit Position braucht --omit die Form POSITION:ERSUCHEN.",
                        List.of(new ErrorDetail("Angabe", omission))
                );
            }

            int position = parsePosition(matcher.group(1), omission);
            checkPosition(codes, position, matcher.group(2).trim(), "--omit", omission);

            if (answered.contains(position)) {
                throw new AppException(
                        "Ein Ersuchen ist zugleich mit --decision beantwortet und mit --omit weggelassen.",
                        List.of(new ErrorDetail("Position", String.valueOf(position)))
                );
            }

            omittedPositions.add(position);
        }

        for (int position = 1; position <= codes.size(); position++) {
            if (!answered.contains(position) && !omittedPositions.contains(position)) {
                throw new AnswerRejectedException(
                        AnswerRejectedException.Reason.ANSWER_MISSING,
                        position,
                        "Für ein Ersuchen der Nachricht ist keine Entscheidung angegeben. "
                                + "Geben Sie sie mit --decision an oder lassen Sie das Ersuchen mit --omit ausdrücklich weg.",
                        List.of(
                                new ErrorDetail("Position", String.valueOf(position)),
                                new ErrorDetail("Request-Code", codes.get(position - 1))
                        )
                );
            }
        }
    }

    private static void checkPosition(List<String> codes, int position, String code, String option, String angabe)
            throws AnswerRejectedException {

        if (position < 1 || position > codes.size()) {
            throw new AnswerRejectedException(
                    AnswerRejectedException.Reason.REQUEST_INDEX_UNKNOWN,
                    position,
                    "Die Nachricht enthält kein Ersuchen an der bei " + option + " angegebenen Position.",
                    List.of(
                            new ErrorDetail("Angabe", angabe),
                            new ErrorDetail("Anzahl Ersuchen", String.valueOf(codes.size()))
                    )
            );
        }

        if (!codes.get(position - 1).equals(code)) {
            throw new AnswerRejectedException(
                    AnswerRejectedException.Reason.ANSWER_MISMATCH,
                    position,
                    "An der bei " + option + " angegebenen Position steht ein Ersuchen mit anderem Code.",
                    List.of(
                            new ErrorDetail("Angabe", angabe),
                            new ErrorDetail("Request-Code in der Nachricht", codes.get(position - 1))
                    )
            );
        }
    }

    // Eine Position, die nicht in eine Zahl passt, liegt sicher außerhalb der Nachricht.
    private static int parsePosition(String digits, String angabe) throws AnswerRejectedException {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException exception) {
            throw new AnswerRejectedException(
                    AnswerRejectedException.Reason.REQUEST_INDEX_UNKNOWN,
                    null,
                    "Die Nachricht enthält kein Ersuchen an dieser Position.",
                    List.of(new ErrorDetail("Angabe", angabe))
            );
        }
    }

    private static long answerCount(List<DecisionChoice> group) {
        long whole = group.stream().filter(choice -> !choice.isPartial()).count();

        return group.stream().anyMatch(DecisionChoice::isPartial) ? whole + 1 : whole;
    }

    private CaseworkerEntry selectCaseworker(CaseworkerContacts.Result contacts) throws AppException {

        if (contacts.rejectedUserFile() != null) {
            List<ErrorDetail> details = new ArrayList<>();
            details.add(new ErrorDetail("Datei", contacts.rejectedUserFile().toString()));

            if (contacts.problem() != null) {
                details.add(new ErrorDetail("Ursache", contacts.problem().getMessage()));
            }

            throw new AppException(
                    contacts.problem() != null
                            ? "Die persönlichen Kontaktdaten konnten nicht geladen werden."
                            : "Die persönlichen Kontaktdaten enthalten mehr als einen Eintrag.",
                    details,
                    contacts.problem()
            );
        }

        if (contacts.entries().isEmpty()) {
            throw new AppException(
                    "Es sind keine Kontaktdaten der Sachbearbeitung vorhanden.",
                    List.of()
            );
        }

        if (caseworker == null) {
            if (contacts.isPersonalContact()) {
                return contacts.entries().getFirst();
            }

            throw new AppException(
                    "Die Sachbearbeitung ist nicht angegeben. Geben Sie sie mit --caseworker an.",
                    List.of(
                            new ErrorDetail("Datei", contacts.file().toString()),
                            new ErrorDetail("Vorhandene Einträge", names(contacts))
                    )
            );
        }

        for (CaseworkerEntry entry : contacts.entries()) {
            if (entry.name().equals(caseworker)) {
                return entry;
            }
        }

        throw new AppException(
                "Die Sachbearbeitung wurde in den Kontaktdaten nicht gefunden.",
                List.of(
                        new ErrorDetail("Angabe", caseworker),
                        new ErrorDetail("Datei", contacts.file().toString()),
                        new ErrorDetail("Vorhandene Einträge", names(contacts))
                )
        );
    }

    private static String names(CaseworkerContacts.Result contacts) {
        return contacts.entries().stream()
                .map(CaseworkerEntry::name)
                .collect(Collectors.joining(", "));
    }
}
