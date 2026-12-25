package de.muenchen.enovaeditor.cli;

import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.OpenedMessage;
import de.muenchen.enovaeditor.core.Parcel;
import de.muenchen.enovaeditor.core.Request;
import de.muenchen.enovaeditor.core.SplitPlan;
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

        if (cli.json()) {
            cli.printJson(json(editor, input, message));
            return ExitCodes.OK;
        }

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

        List<Request> requests = editor.requests(message);

        if (preview) {
            out.println("HTML-Vorschau: " + editor.writePreview(message));
        }

        List<Parcel> parcels = editor.parcels(message);

        if (!parcels.isEmpty()) {
            out.println("Grundstücke (Nummern für Teilentscheidungen mit --decision ERSUCHEN=ENTSCHEIDUNG@NUMMER):");

            for (Parcel parcel : parcels) {
                out.println("  " + parcel.number() + "  " + parcel.description());
            }
        }

        out.println("Ersuchen:");

        int position = 0;

        for (Request request : requests) {
            position++;
            out.println("  " + position + ". " + request.code() + "  " + request.label());

            if (!request.isAnswerable()) {
                out.println("       Nicht beantwortbar, weil nicht vollständig konfiguriert. "
                        + "Mit --omit " + request.code() + " weglassen.");
                continue;
            }

            out.println("       Zulässige Entscheidungen: " + request.allowedDecisions().stream()
                    .map(CodelistEntry::code)
                    .collect(Collectors.joining(", ")));
        }

        cli.printValidation("der Nachricht", message.validation());

        return ExitCodes.OK;
    }

    private Map<String, Object> json(EnovaEditor editor, Path input, OpenedMessage message) throws Exception {
        Map<String, Object> result = JsonResults.result("check", JsonResults.OK);
        result.put("file", input.toString());
        result.put("flurstueckCount", message.flurstueckCount());
        result.put("splittable", message.canBeSplit());

        if (message.canBeSplit()) {
            SplitPlan plan = editor.planSplit(message);

            Map<String, Object> split = new LinkedHashMap<>();
            split.put("fileCount", plan.fileCount());
            split.put("weitereRechteCount", plan.weitereRechteCount());
            result.put("split", split);
        } else {
            result.put("split", null);
        }

        List<Request> checkedRequests = editor.requests(message);

        result.put("preview", preview ? editor.writePreview(message).toString() : null);

        List<Object> requests = new ArrayList<>();

        int position = 0;

        for (Request request : checkedRequests) {
            position++;
            List<Object> allowedDecisions = new ArrayList<>();

            for (CodelistEntry decision : request.allowedDecisions()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("code", decision.code());
                entry.put("label", decision.value());
                allowedDecisions.add(entry);
            }

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("index", position);
            entry.put("code", request.code());
            entry.put("label", request.label());
            entry.put("answerable", request.isAnswerable());
            entry.put("allowedDecisions", allowedDecisions);
            requests.add(entry);
        }

        result.put("requests", requests);

        List<Object> parcels = new ArrayList<>();

        for (Parcel parcel : editor.parcels(message)) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("number", parcel.number());
            entry.put("description", parcel.description());
            parcels.add(entry);
        }

        result.put("parcels", parcels);
        result.put("validation", JsonResults.validation(message.validation()));

        return result;
    }
}
