package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.OpenedMessage;
import de.muenchen.enovaeditor.core.Request;
import de.muenchen.enovaeditor.core.SplitPlan;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

@Command(
        name = "check",
        description = "Lädt und prüft eine Nachricht und zeigt ihre Ersuchen mit den zulässigen Entscheidungen.",
        synopsisHeading = "Aufruf: ",
        descriptionHeading = "%n",
        parameterListHeading = "%nParameter:%n",
        optionListHeading = "%nOptionen:%n"
)
final class CheckCommand implements Callable<Integer> {

    @ParentCommand
    private EnovaCli cli;

    @Parameters(paramLabel = "DATEI", description = "XJustiz-Nachricht mit Ersuchen um Sachentscheidung.")
    private Path file;

    @Option(names = "--preview",
            description = "Schreibt zusätzlich die HTML-Vorschau neben die Datei.")
    private boolean preview;

    @Override
    public Integer call() throws Exception {
        PrintWriter out = cli.out();
        EnovaEditor editor = cli.editor();
        Path input = file.toAbsolutePath().normalize();

        OpenedMessage message = editor.open(input);

        out.println("Datei: " + input);
        out.println("Flurstücke: " + message.flurstueckCount());

        if (message.canBeSplit()) {
            SplitPlan plan = editor.planSplit(message);

            out.println("Aufteilbar: ja, in " + plan.fileCount() + " Einzeldateien"
                    + (plan.weitereRechteCount() > 0
                    ? " (davon eine für " + plan.weitereRechteCount() + " weitere betroffene Rechte)"
                    : ""));
        } else {
            out.println("Aufteilbar: nein");
        }

        // Wie in der Oberfläche entsteht die Vorschau, bevor die Ersuchen gegen die Konfiguration geprüft werden.
        if (preview) {
            out.println("HTML-Vorschau: " + editor.writePreview(message));
        }

        out.println("Ersuchen:");

        for (Request request : editor.requests(message)) {
            out.println("  " + request.code() + "  " + request.label());
            out.println("       Zulässige Entscheidungen: " + request.allowedDecisions().stream()
                    .map(CodelistEntry::code)
                    .collect(Collectors.joining(", ")));
        }

        cli.printValidation("der Nachricht", message.validation());

        return ExitCodes.OK;
    }
}
