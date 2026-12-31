package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfo;
import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfoLoader;
import de.muenchen.enovaeditor.core.CodelistValidator;
import de.muenchen.enovaeditor.core.EditorHome;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.EnovaProfileValidator;
import de.muenchen.enovaeditor.core.MessageValidator;
import de.muenchen.enovaeditor.core.SplitWriteException;
import de.muenchen.enovaeditor.core.ValidationFinding;
import de.muenchen.enovaeditor.core.ValidationPolicy;
import de.muenchen.enovaeditor.core.ValidationReport;
import de.muenchen.enovaeditor.core.XsdMessageValidator;
import de.muenchen.enovaeditor.error.AppException;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Kommandozeile des eNoVA-Editors. Sie nutzt dieselbe Fachlogik und dieselbe Konfiguration wie die Oberfläche,
 * öffnet aber keinen Browser und fragt nicht nach.
 */
@Command(
        name = "eNoVA-editor-cli",
        description = "Prüft XJustiz-Nachrichten mit Ersuchen um Sachentscheidung, erzeugt Antworten "
                + "und teilt Nachrichten nach Flurstücken auf.",
        versionProvider = EnovaCli.VersionProvider.class,
        subcommands = {CheckCommand.class, AnswerCommand.class, SplitCommand.class},
        synopsisHeading = "Aufruf: ",
        synopsisSubcommandLabel = "BEFEHL",
        descriptionHeading = "%n",
        parameterListHeading = "%nParameter:%n",
        optionListHeading = "%nOptionen:%n",
        commandListHeading = "%nBefehle:%n"
)
public final class EnovaCli implements Runnable {

    private final EditorFactory editorFactory;

    @Spec
    private CommandSpec spec;

    @Option(names = {"-h", "--help"}, usageHelp = true, scope = ScopeType.INHERIT,
            description = "Zeigt diese Hilfe.")
    private boolean helpRequested;

    @Option(names = {"-V", "--version"}, versionHelp = true,
            description = "Zeigt die Version.")
    private boolean versionRequested;

    @Option(names = "--stacktrace", scope = ScopeType.INHERIT,
            description = "Gibt bei Fehlern zusätzlich die technischen Details aus.")
    private boolean stackTrace;

    @Option(names = "--json", scope = ScopeType.INHERIT,
            description = "Gibt das Ergebnis als ein JSON-Objekt auf der Standardausgabe aus, auch bei Fehlern.")
    private boolean json;

    @Option(names = "--schema", scope = ScopeType.INHERIT, paramLabel = "XSD",
            description = "Prüft Nachricht und Antwort gegen dieses XML-Schema, "
                    + "zum Beispiel xjustiz_2900_dabag_3_3.xsd aus dem XJustiz-Schemasatz.")
    private Path schema;

    @Option(names = "--strict", scope = ScopeType.INHERIT,
            description = "Speichert eine Antwort nur, wenn ihre Prüfung ohne Befund durchgelaufen ist. "
                    + "Verlangt --schema.")
    private boolean strict;

    @Option(names = "--profile", scope = ScopeType.INHERIT,
            description = "Prüft Nachricht und Antwort zusätzlich auf eNoVA-Regeln, die das Schema nicht abdeckt: "
                    + "Urkundendaten vorhanden, Rollen- und Beteiligtennummern eindeutig, Verweise auf Rollen gültig.")
    private boolean profile;

    @Option(names = "--codelists", scope = ScopeType.INHERIT,
            description = "Prüft Nachricht und Antwort zusätzlich gegen die eingerichteten Codelisten "
                    + "(Ordner codelists): Version vorhanden und Code in dieser Version enthalten.")
    private boolean codelists;

    private EnovaCli(EditorFactory editorFactory) {
        this.editorFactory = editorFactory;
    }

    public static void main(String[] args) {
        System.exit(execute(
                () -> EnovaEditor.load(EditorHome.detect()),
                new PrintWriter(System.out, true),
                new PrintWriter(System.err, true),
                args
        ));
    }

    /**
     * Führt einen Aufruf aus, ohne den Prozess zu beenden.
     *
     * @return einen der Werte aus {@link ExitCodes}
     */
    public static int execute(EditorFactory editorFactory, PrintWriter out, PrintWriter err, String... args) {
        EnovaCli cli = new EnovaCli(editorFactory);

        CommandLine commandLine = new CommandLine(cli)
                .setOut(out)
                .setErr(err)
                // Ein Wert wie das Aktenzeichen „@7“ ist ein Text und nie der Name einer Datei mit weiteren Angaben.
                .setExpandAtFiles(false)
                .setExecutionStrategy(EnovaCli::runLast)
                .setExecutionExceptionHandler((exception, failedCommand, parseResult) -> {
                    if (cli.json) {
                        out.println(Json.write(JsonResults.failure(failedCommand.getCommandName(), exception)));

                        if (cli.stackTrace) {
                            exception.printStackTrace(err);
                        }
                    } else {
                        ProblemPrinter.print(err, exception, cli.stackTrace);
                    }

                    if (exception instanceof SplitWriteException partiallySaved) {
                        if (!cli.json) {
                            // Die Ursache nennt, an welcher Datei das Speichern gescheitert ist.
                            ProblemPrinter.print(err, partiallySaved.getCause(), false);
                        }

                        return ExitCodes.PARTIAL;
                    }

                    return exception instanceof AppException ? ExitCodes.FAILED : ExitCodes.UNEXPECTED;
                });

        // Bei einem fehlerhaften Aufruf ist die Option --json womöglich noch nicht ausgewertet.
        CommandLine.IParameterExceptionHandler usageAsText = commandLine.getParameterExceptionHandler();

        commandLine.setParameterExceptionHandler((exception, arguments) -> {
            if (!requestsJson(arguments)) {
                return usageAsText.handleParseException(exception, arguments);
            }

            CommandLine failedCommand = exception.getCommandLine();
            out.println(Json.write(JsonResults.usage(
                    failedCommand.getParent() == null ? null : failedCommand.getCommandName(),
                    exception.getMessage()
            )));

            return ExitCodes.USAGE;
        });

        int exitCode = commandLine.execute(args);

        out.flush();
        err.flush();

        return exitCode;
    }

    // picocli meldet nur Exceptions an die Fehlerbehandlung. Ein Error soll genauso als unerwarteter Fehler enden,
    // mit --json als JSON-Objekt, statt als Stacktrace mit dem Rückgabewert für „nichts gespeichert“.
    private static int runLast(CommandLine.ParseResult parseResult) {
        try {
            return new CommandLine.RunLast().execute(parseResult);
        } catch (StackOverflowError | OutOfMemoryError error) {
            throw new CommandLine.ExecutionException(
                    parseResult.asCommandLineList().getLast(), error.toString(), error);
        }
    }

    private static boolean requestsJson(String[] arguments) {
        for (String argument : arguments) {
            if (argument.equals("--")) {
                return false;
            }

            if (argument.equals("--json") || argument.equals("--json=true")) {
                return true;
            }
        }

        return false;
    }

    // Ohne Befehl gibt es nichts zu tun: Hilfe anzeigen und als fehlerhaften Aufruf melden.
    @Override
    public void run() {
        throw new CommandLine.ParameterException(spec.commandLine(), "Es wurde kein Befehl angegeben.");
    }

    EnovaEditor editor() throws AppException {
        // Ohne Schema prüft --strict nicht, was die Hilfe verspricht; das wird nicht stillschweigend hingenommen.
        if (strict && schema == null) {
            throw new AppException(
                    "--strict verlangt --schema. Ohne Schemaprüfung wird keine Antwort gespeichert.",
                    List.of()
            );
        }

        EnovaEditor editor = editorFactory.create();

        List<MessageValidator> validators = new ArrayList<>(editor.validators());

        if (schema != null) {
            validators.add(schemaValidator());
        }

        if (profile) {
            validators.add(new EnovaProfileValidator());
        }

        if (codelists) {
            validators.add(CodelistValidator.fromDirectory(editor.home().applicationDirectory().resolve("codelists")));
        }

        if (validators.size() > editor.validators().size()) {
            editor = editor.withValidators(validators);
        }

        return strict ? editor.withValidationPolicy(ValidationPolicy.BLOCKING) : editor;
    }

    // Ein falscher Pfad ist ein fehlerhafter Aufruf. Als „nicht geprüft“ ginge er im Ergebnis unter.
    private XsdMessageValidator schemaValidator() {
        XsdMessageValidator validator = new XsdMessageValidator(schema.toAbsolutePath().normalize());

        try {
            validator.load();
        } catch (AppException exception) {
            CommandLine.ParseResult command = spec.commandLine().getParseResult();

            throw new CommandLine.ParameterException(
                    command.asCommandLineList().getLast(),
                    "--schema: " + exception.getMessage() + " (" + validator.schemaFile() + ")"
                            + (exception.getCause() == null ? "" : " " + exception.getCause().getMessage()),
                    exception
            );
        }

        return validator;
    }

    PrintWriter out() {
        return spec.commandLine().getOut();
    }

    PrintWriter err() {
        return spec.commandLine().getErr();
    }

    boolean stackTrace() {
        return stackTrace;
    }

    boolean json() {
        return json;
    }

    void printJson(Object result) {
        out().println(Json.write(result));
    }

    void printValidation(String subject, ValidationReport validation) {
        PrintWriter out = out();
        out.println("Prüfung " + subject + ": " + summary(validation.status(), validation.findings(),
                validation.problem(), " (keine zusätzliche Prüfung eingerichtet)"));

        // Bei mehreren Prüfungen steht jede für sich, damit etwa ein Schemabefund nicht im Profil untergeht.
        if (validation.checks().size() > 1) {
            for (ValidationReport.Check check : validation.checks()) {
                out.println("  " + check.name() + ": "
                        + summary(check.status(), check.findings(), check.problem(), ""));
                printFindings(out, "    ", check.findings());
            }
        } else {
            printFindings(out, "  ", validation.findings());
        }
    }

    private static String summary(ValidationReport.Status status, List<ValidationFinding> findings,
                                  AppException problem, String withoutCheck) {
        return switch (status) {
            case VALID -> "ohne Befund";
            case INVALID -> findings.size() + " Befund(e)";
            case NOT_CHECKED -> "nicht durchgeführt"
                    + (problem == null ? withoutCheck : " (" + problem.getMessage() + ")");
        };
    }

    private static void printFindings(PrintWriter out, String indent, List<ValidationFinding> findings) {
        for (ValidationFinding finding : findings) {
            out.println(indent + position(finding) + finding.message()
                    + (finding.code() == null ? "" : " [" + finding.code() + "]"));
        }
    }

    private static String position(ValidationFinding finding) {
        if (finding.line() == null) {
            return "";
        }

        return "Zeile " + finding.line()
                + (finding.column() == null ? "" : ", Spalte " + finding.column())
                + ": ";
    }

    static final class VersionProvider implements IVersionProvider {

        @Override
        public String[] getVersion() throws AppException {
            ManufacturerInfo info = new ManufacturerInfoLoader().load();

            return new String[]{info.productName() + " " + info.version()};
        }
    }
}
