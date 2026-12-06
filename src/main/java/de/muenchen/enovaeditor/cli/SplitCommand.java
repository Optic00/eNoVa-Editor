package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.OpenedMessage;
import de.muenchen.enovaeditor.core.SplitPlan;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

@Command(
        name = "split",
        description = "Teilt eine Nachricht mit mehreren Flurstücken in Einzeldateien auf. "
                + "Die Originaldatei bleibt unverändert.",
        synopsisHeading = "Aufruf: ",
        descriptionHeading = "%n",
        parameterListHeading = "%nParameter:%n",
        optionListHeading = "%nOptionen:%n"
)
final class SplitCommand implements Callable<Integer> {

    @ParentCommand
    private EnovaCli cli;

    @Parameters(paramLabel = "DATEI", description = "XJustiz-Nachricht mit mehreren Flurstücken.")
    private Path file;

    @Option(names = "--dry-run",
            description = "Zeigt nur, wie viele Einzeldateien entstehen würden, und schreibt nichts.")
    private boolean dryRun;

    @Override
    public Integer call() throws Exception {
        PrintWriter out = cli.out();
        EnovaEditor editor = cli.editor();

        OpenedMessage message = editor.open(file.toAbsolutePath().normalize());
        SplitPlan plan = editor.planSplit(message);

        if (cli.json()) {
            Map<String, Object> result = JsonResults.result("split", JsonResults.OK);
            result.put("file", message.path().toString());
            result.put("dryRun", dryRun);
            result.put("flurstueckCount", plan.flurstueckCount());
            result.put("weitereRechteCount", plan.weitereRechteCount());
            result.put("fileCount", plan.fileCount());
            result.put("files", dryRun ? List.of() : JsonResults.paths(editor.split(message, plan)));

            cli.printJson(result);
            return ExitCodes.OK;
        }

        out.println("Die XML-Datei enthält " + plan.flurstueckCount() + " Flurstücke.");

        if (plan.weitereRechteCount() > 0) {
            out.println("Die " + plan.weitereRechteCount() + " weiteren betroffenen Rechte werden nicht nach "
                    + "Flurstücken aufgeteilt, sondern gemeinsam in eine zusätzliche Einzeldatei übernommen.");
        }

        if (dryRun) {
            out.println("Es würden " + plan.fileCount() + " Einzeldateien erstellt.");
            return ExitCodes.OK;
        }

        for (Path savedFile : editor.split(message, plan)) {
            out.println("Gespeichert: " + savedFile);
        }

        return ExitCodes.OK;
    }
}
