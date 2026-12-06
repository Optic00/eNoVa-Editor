package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerEntry;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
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

    @Option(names = "--decision", paramLabel = "ERSUCHEN=ENTSCHEIDUNG",
            description = "Sachentscheidung zu einem Ersuchen, zum Beispiel 011=019. Je Ersuchen einmal angeben, "
                    + "bei einem Ersuchen, das die Nachricht mehrfach enthält, je Vorkommen. "
                    + "Die Reihenfolge der Angaben ist die Reihenfolge in der Antwort. "
                    + "Eine Entscheidung zu einem Ersuchen, das die Nachricht nicht enthält, wird hinzugefügt "
                    + "wie mit „Frage hinzufügen“ in der Oberfläche.")
    private List<String> decisions = new ArrayList<>();

    @Option(names = "--omit", paramLabel = "ERSUCHEN",
            description = "Ersuchen der Nachricht, das ausdrücklich nicht beantwortet wird; "
                    + "bei einem mehrfach enthaltenen Ersuchen alle Vorkommen.")
    private List<String> omitted = new ArrayList<>();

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

        // Scheitert wie in der Oberfläche, wenn ein Ersuchen der Nachricht nicht konfiguriert ist.
        editor.requests(message);

        List<DecisionChoice> choices = parseDecisions();
        requireDecisionForEveryRequest(message, choices);

        CaseworkerContacts.Result contacts = editor.caseworkers().read();

        SavedAnswer answer = editor.writeAnswer(message, new AnswerRequest(
                fileNumber,
                selectCaseworker(contacts).name(),
                contacts.file(),
                choices
        ).withAttachments(attachments.stream().map(AttachmentOptions::toAttachment).toList()));

        if (cli.json()) {
            return printJson(editor, message, answer);
        }

        out.println("Antwort: " + answer.xmlPath());

        for (AttachedFile attached : answer.attachments()) {
            out.println("Anlage: " + attached.fileName() + " (SHA-256 " + attached.sha256() + ")");
        }
        cli.printValidation("der Antwort", answer.validation());

        if (noHtml) {
            return ExitCodes.OK;
        }

        try {
            out.println("HTML-Ansicht: " + editor.writeAnswerPreview(answer));
        } catch (AppException exception) {
            cli.err().println("Die Antwort-XML wurde erfolgreich gespeichert. "
                    + "Die HTML-Ansicht konnte nicht erstellt werden.");
            ProblemPrinter.print(cli.err(), exception, cli.stackTrace());

            return ExitCodes.PARTIAL;
        }

        return ExitCodes.OK;
    }

    private int printJson(EnovaEditor editor, OpenedMessage message, SavedAnswer answer) {
        Path html = null;
        AppException htmlProblem = null;

        if (!noHtml) {
            try {
                html = editor.writeAnswerPreview(answer);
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
        result.put("attachments", JsonResults.attachments(answer.attachments()));

        if (htmlProblem != null) {
            result.put("error", JsonResults.error(htmlProblem));
        }

        cli.printJson(result);

        return htmlProblem == null ? ExitCodes.OK : ExitCodes.PARTIAL;
    }

    private List<DecisionChoice> parseDecisions() throws AppException {
        List<DecisionChoice> choices = new ArrayList<>();

        for (String decision : decisions) {
            int separator = decision.indexOf('=');

            if (separator <= 0 || separator == decision.length() - 1) {
                throw new AppException(
                        "Die Angabe zu --decision hat nicht die Form ERSUCHEN=ENTSCHEIDUNG.",
                        List.of(new ErrorDetail("Angabe", decision))
                );
            }

            choices.add(new DecisionChoice(
                    decision.substring(0, separator).trim(),
                    decision.substring(separator + 1).trim()
            ));
        }

        return choices;
    }

    // In der Oberfläche steht jedes Ersuchen sichtbar im Formular. Hier darf keines unbemerkt fehlen.
    // Ein Ersuchen, das die Nachricht mehrfach enthält, braucht ebenso viele Entscheidungen, in der Reihenfolge der Nachricht.
    private void requireDecisionForEveryRequest(OpenedMessage message, List<DecisionChoice> choices)
            throws AppException {

        Map<String, Long> requested = message.requestCodes().stream()
                .collect(Collectors.groupingBy(code -> code, LinkedHashMap::new, Collectors.counting()));
        Map<String, Long> answered = choices.stream()
                .collect(Collectors.groupingBy(DecisionChoice::requestCode, LinkedHashMap::new, Collectors.counting()));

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
