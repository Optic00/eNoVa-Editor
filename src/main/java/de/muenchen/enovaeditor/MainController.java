package de.muenchen.enovaeditor;

import de.muenchen.enovaeditor.browser.BrowserOpener;
import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.config.SenderConfigLoader;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerDialog;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerEntry;
import de.muenchen.enovaeditor.config.state.EditorStateStore;
import de.muenchen.enovaeditor.core.AnswerRequest;
import de.muenchen.enovaeditor.core.CaseworkerContacts;
import de.muenchen.enovaeditor.core.DecisionChoice;
import de.muenchen.enovaeditor.core.EditorConfiguration;
import de.muenchen.enovaeditor.core.EditorHome;
import de.muenchen.enovaeditor.core.EnovaEditor;
import de.muenchen.enovaeditor.core.OpenedMessage;
import de.muenchen.enovaeditor.core.Request;
import de.muenchen.enovaeditor.core.SavedAnswer;
import de.muenchen.enovaeditor.core.SplitPlan;
import de.muenchen.enovaeditor.core.SplitWriteException;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.error.ProblemDialog;
import de.muenchen.enovaeditor.help.HelpLink;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public class MainController {

    private static final double FILE_NUMBER_MIN_WIDTH = 150;
    private static final double FILE_NUMBER_PADDING = 30;
    private static final double CASEWORKER_WIDTH_PADDING = 50;

    private final BrowserOpener browserOpener = new BrowserOpener();
    private final EditorStateStore editorStateStore = new EditorStateStore();

    private final ObjectProperty<OpenedMessage> openedMessage = new SimpleObjectProperty<>(null);

    private final BooleanProperty decisionMissing = new SimpleBooleanProperty(true);
    private final List<DecisionRow> decisionRows = new ArrayList<>();
    // Ersuchen der geöffneten Nachricht in ihrer Reihenfolge; Grundlage für die Positionen der Zeilen.
    private final List<Request> messageRequests = new ArrayList<>();
    private Path lastXmlDirectory;
    private Path caseworkersFile;
    private boolean caseworkersFromInstallationDirectory;
    private EnovaEditor editor;
    private CaseworkerContacts caseworkerContacts;
    private EditorConfiguration configuration;
    @FXML
    private StackPane multipleDecisionBox;

    @FXML
    private GridPane multipleDecisionGrid;

    @FXML
    private ComboBox<CodelistEntry> addRequestComboBox;

    @FXML
    private Button addRequestButton;

    @FXML
    private Label fileStatusLabel;

    @FXML
    private Label senderNameLabel;

    @FXML
    private ComboBox<CaseworkerEntry> caseworkerComboBox;

    @FXML
    private Label caseworkerNameLabel;

    @FXML
    private TextField fileNumber;

    @FXML
    private Button generateAnswer;

    @FXML
    private Hyperlink helpLink;

    @FXML
    private Button splitFlurstueckeButton;

    @FXML
    private Label splitFlurstueckeHint;

    @FXML
    private Label caseworkerHint;

    @FXML
    private Button kontaktdatenButton;

    @FXML
    private void initialize() {
        setupBindings();

        configureCaseworkerComboBox();
        configureAddRequestComboBox();
        configureFileNumberField();
    }

    // Reihenfolge wie vor der Trennung von Oberfläche und Fachlogik: erst der Absender, dann die Kontaktdaten,
    // dann die übrige Fachkonfiguration. Eine unbrauchbare persönliche caseworkers.xml wird so auch dann
    // beiseitegelegt, wenn der Start danach an der Fachkonfiguration scheitert.
    public void loadStartupConfiguration() throws AppException {
        EditorHome home = EditorHome.detect();
        senderNameLabel.setText(new SenderConfigLoader(home.applicationDirectory()).loadSenderName());
        caseworkerContacts = new CaseworkerContacts(home);
        loadCaseworkers();
        editor = EnovaEditor.load(home);
        configuration = editor.configuration();
        senderNameLabel.setText(configuration.senderName());
        updateAddRequestItems();
        HelpLink.configure(helpLink);
        lastXmlDirectory = editorStateStore.loadLastXmlDirectory();
    }

    @FXML
    protected void onXmlOpenClick() {
        File selectedFile;

        try {
            selectedFile = chooseXmlFile();
        } catch (Exception exception) {
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Dateiauswahl fehlgeschlagen",
                    "Die bisher geöffnete Datei bleibt unverändert.",
                    exception,
                    List.of()
            );
            return;
        }

        if (selectedFile == null) {
            return;
        }

        openMessage(selectedFile.toPath());
    }

    private void openMessage(Path selectedXmlPath) {
        // Auch wenn die Datei danach abgelehnt wird, arbeitet die Sachbearbeitung weiter in diesem Ordner.
        lastXmlDirectory = selectedXmlPath.getParent();
        editorStateStore.saveLastXmlDirectory(lastXmlDirectory);

        setSplitControlsVisible(false);

        openedMessage.set(null);

        OpenedMessage message;

        try {
            message = editor.open(selectedXmlPath);

            createDecisionFields(editor.requests(message));

            updateFileStatus(selectedXmlPath);
            clearFormFields();
            openedMessage.set(message);

            setSplitControlsVisible(message.canBeSplit());

        } catch (Exception exception) {
            openedMessage.set(null);
            updateFileStatus(null);

            clearFormFields();
            clearDecisionUi();

            List<ErrorDetail> context = new ArrayList<>();
            context.add(new ErrorDetail("Ausgewählte Datei", selectedXmlPath.toString()));

            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Datei kann nicht verarbeitet werden",
                    "Die ausgewählte XML-Datei wurde nicht in das Formular übernommen.",
                    exception,
                    context
            );
            return;
        }

        // Das Formular ist ab hier benutzbar; die Vorschau darf es weder aufhalten noch sperren.
        OpenedMessage previewMessage = message.copy();

        showHtmlInBackground(
                () -> editor.writePreview(previewMessage),
                "HTML-Vorschau fehlgeschlagen",
                "Die Nachricht ist geöffnet und kann beantwortet werden. Die HTML-Vorschau konnte nicht erstellt werden.",
                "Die HTML-Vorschau wurde gespeichert. Öffnen Sie die HTML-Datei bei Bedarf manuell.",
                List.of(new ErrorDetail("Geöffnete Datei", selectedXmlPath.toString()))
        );
    }

    @FXML
    protected void onGenerateAnswer() {
        SavedAnswer answer;

        try {
            CaseworkerEntry selectedCaseworker = caseworkerComboBox.getValue();

            List<DecisionChoice> decisions = decisionRows.stream()
                    .map(row -> new DecisionChoice(
                            row.request().code(),
                            row.decisionComboBox().getValue().code(),
                            row.requestIndex()))
                    .toList();

            answer = editor.writeAnswer(
                    openedMessage.get(),
                    new AnswerRequest(fileNumber.getText(), selectedCaseworker.name(), caseworkersFile, decisions)
            );
        } catch (Exception exception) {
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Antwort konnte nicht erzeugt werden",
                    "Die Antwort-XML wurde nicht erfolgreich gespeichert.",
                    exception,
                    List.of()
            );
            return;
        }

        showHtmlInBackground(
                () -> editor.writeAnswerPreview(answer),
                "Antwort gespeichert – HTML-Ansicht fehlgeschlagen",
                "Die Antwort-XML wurde erfolgreich gespeichert. Die HTML-Ansicht konnte nicht erstellt werden.",
                "Antwort-XML und HTML-Ansicht wurden gespeichert. Öffnen Sie die HTML-Datei bei Bedarf manuell.",
                List.of(new ErrorDetail("Gespeicherte XML-Datei", answer.xmlPath().toString()))
        );
    }

    @FXML
    protected void onSplitFlurstuecke() {
        List<Path> savedFiles = new ArrayList<>();

        try {
            OpenedMessage message = openedMessage.get();

            SplitPlan plan = editor.planSplit(message);

            int anzahlFlurstuecke = plan.flurstueckCount();

            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
            confirmation.initOwner(fileStatusLabel.getScene().getWindow());
            confirmation.setTitle("Flurstücke aufteilen");
            confirmation.setHeaderText(null);
            confirmation.setGraphic(null);

            int anzahlWeitereRechte = plan.weitereRechteCount();
            int anzahlDateien = plan.fileCount();

            String weitereRechteHinweis = anzahlWeitereRechte > 0
                    ? """
                    
                    Die %d weiteren betroffenen Rechte (z. B. Erbbaurecht
                    oder Wohnungseigentum) werden nicht nach Flurstücken
                    aufgeteilt, sondern gemeinsam in eine zusätzliche
                    Einzeldatei übernommen.
                    """.formatted(anzahlWeitereRechte)
                    : "";

            confirmation.setContentText("""
                    Die XML-Datei enthält %d Flurstücke.
                    Es werden %d Einzeldateien erstellt.
                    %s
                    Die Originaldatei bleibt unverändert.
                    
                    Möchten Sie fortfahren?
                    """.formatted(anzahlFlurstuecke, anzahlDateien, weitereRechteHinweis));

            ButtonType confirmButton = new ButtonType(
                    "Aufteilen", ButtonBar.ButtonData.OK_DONE
            );
            ButtonType cancelButton = new ButtonType(
                    "Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE
            );

            confirmation.getButtonTypes().setAll(confirmButton, cancelButton);

            if (confirmation.showAndWait().orElse(cancelButton) != confirmButton) {
                return;
            }

            savedFiles.addAll(editor.split(message, plan));

        } catch (Exception exception) {
            Throwable problem = exception;

            // Der Dialog zeigt den ursprünglichen Fehler und nennt die schon gespeicherten Dateien.
            if (exception instanceof SplitWriteException partiallySaved) {
                savedFiles.addAll(partiallySaved.savedFiles());
                problem = partiallySaved.getCause();
            }

            List<ErrorDetail> details = new ArrayList<>();

            if (openedMessage.get() != null) {
                details.add(new ErrorDetail(
                        "Ausgangsdatei",
                        openedMessage.get().path().toString()
                ));
            }

            for (Path savedFile : savedFiles) {
                details.add(new ErrorDetail(
                        "Bereits gespeicherte Datei",
                        savedFile.toString()
                ));
            }

            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Flurstücke konnten nicht aufgeteilt werden",
                    savedFiles.isEmpty()
                            ? "Es wurden keine neuen XML-Dateien gespeichert."
                            : "Die Aufteilung wurde nur teilweise gespeichert. "
                            + "Bereits erzeugte Dateien bleiben erhalten.",
                    problem,
                    details
            );

            return;
        }

        resetEditorAfterSplit();

        Alert successDialog = new Alert(Alert.AlertType.INFORMATION);
        successDialog.initOwner(fileStatusLabel.getScene().getWindow());
        successDialog.setTitle("Flurstücke erfolgreich aufgeteilt");
        successDialog.setHeaderText(null);

        Label message = new Label("""
                Die XML-Datei wurde erfolgreich in %d Einzeldateien aufgeteilt.
                
                Sie können nun jede Einzeldatei über „XML öffnen“
                laden, bearbeiten und die jeweilige Antwort generieren.
                """.formatted(savedFiles.size()));
        message.setWrapText(true);

        String directory = savedFiles.getFirst().getParent().toString();

        Label location = new Label("Speicherort: " + directory);
        location.setMinWidth(0);
        location.setPrefWidth(0);
        location.setMaxWidth(Double.MAX_VALUE);
        location.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        location.setTooltip(new Tooltip(directory));

        successDialog.getDialogPane().setContent(new VBox(10, message, location));
        successDialog.setResizable(true);
        successDialog.showAndWait();
    }

    @FXML
    protected void onAddRequest() {
        CodelistEntry request = addRequestComboBox.getValue();

        if (openedMessage.get() == null || request == null) {
            return;
        }

        try {
            addDecisionRow(editor.request(request.code()), freeMessagePosition(request.code()));
            addRequestComboBox.setValue(null);
        } catch (AppException exception) {
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Frage konnte nicht hinzugefügt werden",
                    "Die Frage wurde nicht in das Formular übernommen.",
                    exception,
                    List.of()
            );
        }
    }

    private File chooseXmlFile() {

        FileChooser fileChooser = new FileChooser();

        fileChooser.setTitle("XML-Datei auswählen");

        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("XML-Dateien", "*.xml"));

        if (lastXmlDirectory != null && Files.isDirectory(lastXmlDirectory)) {
            fileChooser.setInitialDirectory(lastXmlDirectory.toFile());
        }

        return fileChooser.showOpenDialog(fileStatusLabel.getScene().getWindow());
    }

    private void updateFileStatus(Path path) {
        if (path == null) {
            fileStatusLabel.setText("Keine Datei ausgewählt");
            fileStatusLabel.setTooltip(null);
            return;
        }

        String fullPath = path.toAbsolutePath().normalize().toString();

        fileStatusLabel.setText(fullPath);
        fileStatusLabel.setTooltip(new Tooltip(fullPath));
    }

    private void configureCaseworkerComboBox() {
        caseworkerComboBox.setConverter(new StringConverter<CaseworkerEntry>() {

            @Override
            public String toString(CaseworkerEntry caseworker) {
                return caseworker == null ? "" : caseworker.name();
            }

            @Override
            public CaseworkerEntry fromString(String s) {
                return null;
            }
        });
    }

    private void configureAddRequestComboBox() {
        configureDecisionOptions(addRequestComboBox);
        configureSelectedDecision(addRequestComboBox);
        addRequestComboBox.setConverter(new StringConverter<CodelistEntry>() {
            @Override
            public String toString(CodelistEntry request) {
                return request == null ? "" : formatCodelistEntry(request);
            }

            @Override
            public CodelistEntry fromString(String text) {
                return null;
            }
        });
    }

    private void createDecisionFields(List<Request> requests) {

        clearDecisionUi();

        messageRequests.addAll(requests);

        for (int index = 0; index < requests.size(); index++) {
            addDecisionRow(requests.get(index), index + 1);
        }

        multipleDecisionBox.setVisible(true);
        multipleDecisionBox.setManaged(true);
    }

    private void addDecisionRow(Request request, Integer requestIndex) {
        ComboBox<CodelistEntry> comboBox = createDecisionComboBox(request.allowedDecisions());
        decisionRows.add(new DecisionRow(request, requestIndex, comboBox));
        // Wie in der Antwort: Ersuchen der Nachricht nach Position, im Formular hinzugefügte Fragen danach.
        decisionRows.sort(Comparator.comparing(
                DecisionRow::requestIndex,
                Comparator.nullsLast(Comparator.naturalOrder())
        ));
        refreshDecisionRows();
    }

    // Erste Position der Nachricht mit diesem Code, die keine Zeile mehr hat; null, wenn die Frage neu ist.
    private Integer freeMessagePosition(String requestCode) {
        Set<Integer> used = decisionRows.stream()
                .map(DecisionRow::requestIndex)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        for (int index = 0; index < messageRequests.size(); index++) {
            if (messageRequests.get(index).code().equals(requestCode) && !used.contains(index + 1)) {
                return index + 1;
            }
        }

        return null;
    }

    private void refreshDecisionRows() {
        multipleDecisionGrid.getChildren().clear();

        for (int row = 0; row < decisionRows.size(); row++) {
            DecisionRow decisionRow = decisionRows.get(row);
            // Position wie in der Nachricht, damit die Nummer nach dem Entfernen einer Zeile zur Antwort passt.
            String position = decisionRow.requestIndex() == null
                    ? "neu: "
                    : decisionRow.requestIndex() + ". ";
            Label label = new Label(
                    position + formatCodelistEntry(
                            new CodelistEntry(decisionRow.request().code(), decisionRow.request().label())
                    )
            );
            label.setWrapText(true);

            Button removeButton = new Button("✕");
            removeButton.setStyle("-fx-text-fill: #c62828; -fx-font-weight: bold;");
            removeButton.setTooltip(new Tooltip("Frage entfernen"));
            removeButton.setAccessibleText("Frage entfernen");
            removeButton.setOnAction(event -> {
                decisionRows.remove(decisionRow);
                refreshDecisionRows();
            });

            multipleDecisionGrid.add(label, 0, row);
            multipleDecisionGrid.add(
                    decisionRow.request().isAnswerable() ? decisionRow.decisionComboBox() : createNotAnswerableHint(),
                    1,
                    row
            );
            multipleDecisionGrid.add(removeButton, 2, row);
        }

        updateDecisionMissing();
        updateAddRequestItems();
    }

    // Ohne Auswahl bleibt die Entscheidung offen; die Antwort lässt sich erst nach dem Entfernen der Frage erzeugen.
    private static Label createNotAnswerableHint() {
        Label hint = new Label(
                "Für diese Frage sind keine Entscheidungen eingerichtet. Entfernen Sie sie, um die übrigen zu beantworten."
        );
        hint.setWrapText(true);
        return hint;
    }

    private ComboBox<CodelistEntry> createDecisionComboBox(List<CodelistEntry> allowedDecisionEntries) {

        ComboBox<CodelistEntry> comboBox = new ComboBox<>();

        comboBox.setMaxWidth(Double.MAX_VALUE);
        comboBox.getItems().addAll(allowedDecisionEntries);

        configureDecisionComboBox(comboBox);

        comboBox.valueProperty().addListener((observable, oldValue, newValue) -> updateDecisionMissing());

        return comboBox;
    }

    private void updateDecisionMissing() {
        boolean missing = decisionRows.isEmpty()
                || decisionRows.stream().anyMatch(row -> row.decisionComboBox().getValue() == null);

        decisionMissing.set(missing);
    }

    private void configureDecisionComboBox(ComboBox<CodelistEntry> comboBox) {
        configureDecisionOptions(comboBox);
        configureSelectedDecision(comboBox);
    }

    private void configureDecisionOptions(ComboBox<CodelistEntry> comboBox) {
        comboBox.setCellFactory(listView -> {

            listView.setPrefWidth(comboBox.getWidth());

            comboBox.widthProperty().addListener((obs, oldWidth, newWidth) -> {
                if (newWidth.doubleValue() > 0) {
                    listView.setPrefWidth(newWidth.doubleValue());
                }
            });

            return new ListCell<CodelistEntry>() {

                private final Text valueText = new Text();

                {
                    valueText.wrappingWidthProperty().bind(Bindings.createDoubleBinding(() -> Math.max(0, getWidth() - snappedLeftInset() - snappedRightInset()), widthProperty(), paddingProperty()));
                }

                @Override
                protected void updateItem(CodelistEntry item, boolean empty) {
                    super.updateItem(item, empty);

                    if (empty || item == null) {
                        valueText.setText("");
                        setText(null);
                        setGraphic(null);
                        setStyle(null);
                    } else {
                        valueText.setText(formatCodelistEntry(item));

                        setText(null);
                        setGraphic(valueText);

                        setStyle("-fx-border-color: transparent transparent #d0d0d0 transparent;" + "-fx-border-width: 0 0 1 0;");
                    }
                }
            };
        });
    }

    private void configureSelectedDecision(ComboBox<CodelistEntry> comboBox) {
        comboBox.setButtonCell(new ListCell<CodelistEntry>() {

            private final Text valueText = new Text();

            {
                valueText.wrappingWidthProperty().bind(widthProperty());
            }

            @Override
            protected void updateItem(CodelistEntry item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    valueText.setText("");
                    setText(null);
                    setGraphic(null);
                } else {
                    valueText.setText(formatCodelistEntry(item));

                    setText(null);
                    setGraphic(valueText);
                }
            }
        });
    }

    private String formatCodelistEntry(CodelistEntry entry) {
        return entry.value() + " (" + entry.code() + ")";
    }

    private void configureFileNumberField() {
        fileNumber.textProperty().addListener((observable, oldValue, newValue) -> {
            Text text = new Text(newValue);
            text.setFont(fileNumber.getFont());

            double textWidth = text.getLayoutBounds().getWidth();
            double preferredWidth = textWidth + FILE_NUMBER_PADDING;
            double widthWithMin = Math.max(FILE_NUMBER_MIN_WIDTH, preferredWidth);

            fileNumber.setPrefWidth(widthWithMin);
        });
    }

    @FXML
    protected void onKontaktdatenClick() {
        boolean saved;

        try {
            saved = CaseworkerDialog.show(
                    fileStatusLabel.getScene().getWindow(),
                    caseworkerContacts.userFile(),
                    configuration.telekommunikationsarten()
            );
        } catch (Exception exception) {
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Kontaktdaten können nicht bearbeitet werden",
                    "Die Kontaktdaten bleiben unverändert.",
                    exception,
                    List.of()
            );
            return;
        }

        if (!saved) {
            return;
        }

        try {
            loadCaseworkers();
        } catch (Exception exception) {
            caseworkersFile = null;
            showCaseworkers(List.of());

            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Kontaktdaten konnten nicht geladen werden",
                    "Die Auswahl der Sachbearbeiter*innen bleibt leer.",
                    exception,
                    List.of()
            );
        }
    }

    private void loadCaseworkers() throws AppException {
        CaseworkerContacts.Result result = caseworkerContacts.read();

        // Sichtbarkeit und Herkunft der Kontaktdaten kommen aus demselben Lesevorgang.
        boolean installationFileExists = result.source() == CaseworkerContacts.Source.INSTALLATION;

        kontaktdatenButton.setVisible(!installationFileExists);
        kontaktdatenButton.setManaged(!installationFileExists);

        // Persönliche Kontaktdaten enthalten genau einen Kontakt, daher Anzeige statt Auswahl.
        caseworkerComboBox.setVisible(installationFileExists);
        caseworkerComboBox.setManaged(installationFileExists);
        caseworkerNameLabel.setVisible(!installationFileExists);
        caseworkerNameLabel.setManaged(!installationFileExists);

        if (result.rejectedUserFile() != null) {
            if (result.problem() != null) {
                backUpInvalidUserFile(result.rejectedUserFile(), result.problem());
            } else {
                backUpUserFileWithSeveralEntries(result.rejectedUserFile());
            }
        }

        caseworkersFile = result.file();
        caseworkersFromInstallationDirectory = installationFileExists;

        showCaseworkers(result.entries());
    }

    private void backUpInvalidUserFile(Path userFile, AppException problem) {
        List<ErrorDetail> details = new ArrayList<>();
        Path backupFile = caseworkerContacts.quarantine(userFile);

        if (backupFile != null) {
            details.add(new ErrorDetail("Gesicherte Datei", backupFile.toString()));
        } else {
            details.add(new ErrorDetail(
                    "Sicherung fehlgeschlagen",
                    "Die Datei wurde nicht umbenannt und wird beim nächsten Speichern der Kontaktdaten überschrieben."
            ));
        }

        ProblemDialog.show(
                Alert.AlertType.WARNING,
                "Persönliche Kontaktdaten konnten nicht geladen werden",
                "Es sind keine Kontaktdaten vorhanden.",
                problem,
                details
        );
    }

    private void backUpUserFileWithSeveralEntries(Path userFile) {
        Path backupFile = caseworkerContacts.quarantine(userFile);

        Alert warning = new Alert(Alert.AlertType.WARNING);
        warning.setTitle("Persönliche Kontaktdaten ungültig");
        warning.setHeaderText(null);

        Label message = new Label(backupFile != null
                ? "Die persönlichen Kontaktdaten enthalten mehr als einen Eintrag. "
                + "Die Datei wurde in „" + backupFile.getFileName() + "“ umbenannt. "
                + "Legen Sie Ihre Kontaktdaten über „Kontaktdaten“ neu an."
                : "Die persönlichen Kontaktdaten enthalten mehr als einen Eintrag. "
                + "Die Datei konnte nicht umbenannt werden und wird beim nächsten Speichern "
                + "der Kontaktdaten überschrieben. Legen Sie Ihre Kontaktdaten über „Kontaktdaten“ neu an.");
        message.setWrapText(true);

        warning.getDialogPane().setContent(message);
        warning.getDialogPane().setPrefWidth(600);
        warning.showAndWait();
    }

    private void showCaseworkers(List<CaseworkerEntry> caseworkerEntries) {
        CaseworkerEntry previousSelection = caseworkerComboBox.getValue();

        double maxTextWidth = 0;

        for (CaseworkerEntry caseworkerEntry : caseworkerEntries) {
            Text text = new Text(caseworkerEntry.name());
            double textWidth = text.getLayoutBounds().getWidth();

            if (textWidth > maxTextWidth) {
                maxTextWidth = textWidth;
            }
        }

        caseworkerComboBox.setPrefWidth(maxTextWidth + CASEWORKER_WIDTH_PADDING);
        caseworkerComboBox.getItems().setAll(caseworkerEntries);
        caseworkerComboBox.setValue(
                previousSelection != null && caseworkerEntries.contains(previousSelection)
                        ? previousSelection
                        : null
        );

        caseworkerHint.setVisible(caseworkerEntries.isEmpty());
        caseworkerHint.setManaged(caseworkerEntries.isEmpty());

        selectPersonalContact();

        CaseworkerEntry selectedCaseworker = caseworkerComboBox.getValue();
        caseworkerNameLabel.setText(selectedCaseworker == null ? "" : selectedCaseworker.name());
        caseworkerNameLabel.setPrefWidth(maxTextWidth + CASEWORKER_WIDTH_PADDING);
    }

    private boolean isPersonalContactLoaded() {
        return caseworkersFile != null && !caseworkersFromInstallationDirectory;
    }

    private void selectPersonalContact() {
        if (isPersonalContactLoaded() && caseworkerComboBox.getItems().size() == 1) {
            caseworkerComboBox.setValue(caseworkerComboBox.getItems().getFirst());
        }
    }

    // Fragen, die schon im Formular stehen, werden nicht noch einmal angeboten,
    // außer die Nachricht enthält sie an einer Position, die keine Zeile mehr hat.
    private void updateAddRequestItems() {
        Set<String> codesInForm = decisionRows.stream()
                .map(row -> row.request().code())
                .collect(Collectors.toSet());

        List<CodelistEntry> requestTypes = configuration == null
                ? List.<CodelistEntry>of()
                : configuration.requestTypes();

        addRequestComboBox.getItems().setAll(requestTypes.stream()
                .filter(entry -> !codesInForm.contains(entry.code())
                        || freeMessagePosition(entry.code()) != null)
                .toList());
    }

    private void clearFormFields() {
        fileNumber.clear();
        caseworkerComboBox.setValue(null);
        for (DecisionRow row : decisionRows) {
            row.decisionComboBox().setValue(null);
        }
        addRequestComboBox.setValue(null);
        selectPersonalContact();
    }

    private void clearDecisionUi() {
        multipleDecisionGrid.getChildren().clear();

        multipleDecisionBox.setVisible(false);
        multipleDecisionBox.setManaged(false);

        decisionRows.clear();
        messageRequests.clear();
        decisionMissing.set(true);
        updateAddRequestItems();
    }

    private void setSplitControlsVisible(boolean visible) {
        splitFlurstueckeButton.setVisible(visible);
        splitFlurstueckeButton.setManaged(visible);

        splitFlurstueckeHint.setVisible(visible);
        splitFlurstueckeHint.setManaged(visible);
    }

    private void resetEditorAfterSplit() {
        clearFormFields();
        clearDecisionUi();

        openedMessage.set(null);

        updateFileStatus(null);
        setSplitControlsVisible(false);
    }

    private void setupBindings() {
        setupGenerateAnswerButtonBinding();
        setupDecisionFieldsDisabledBinding();
    }

    private void setupGenerateAnswerButtonBinding() {
        BooleanBinding fileNumberMissing = Bindings.createBooleanBinding(() -> fileNumber.getText().isBlank(), fileNumber.textProperty());

        BooleanBinding caseworkerMissing = caseworkerComboBox.getSelectionModel().selectedItemProperty().isNull();

        generateAnswer.disableProperty().bind(fileNumberMissing.or(caseworkerMissing).or(decisionMissing).or(openedMessage.isNull()));
    }

    private void setupDecisionFieldsDisabledBinding() {
        fileNumber.disableProperty().bind(openedMessage.isNull());
        caseworkerComboBox.disableProperty().bind(openedMessage.isNull());
        addRequestComboBox.disableProperty().bind(openedMessage.isNull());
        addRequestButton.disableProperty().bind(openedMessage.isNull().or(addRequestComboBox.valueProperty().isNull()));
    }

    // requestIndex: Position des Ersuchens in der Nachricht ab 1, null bei einer im Formular hinzugefügten Frage.
    private record DecisionRow(Request request, Integer requestIndex, ComboBox<CodelistEntry> decisionComboBox) {
    }

    private interface HtmlSupplier {
        Path write() throws Exception;
    }

    private void showHtmlInBackground(
            HtmlSupplier html,
            String failureTitle,
            String failureHint,
            String browserFailureHint,
            List<ErrorDetail> context
    ) {
        CompletableFuture.runAsync(() -> {
            Path htmlPath;

            try {
                htmlPath = html.write();
            } catch (Exception | StackOverflowError | OutOfMemoryError exception) {
                showWarningLater(failureTitle, failureHint, exception, context);
                return;
            }

            try {
                browserOpener.open(htmlPath);
            } catch (Exception exception) {
                List<ErrorDetail> details = new ArrayList<>(context);
                details.add(new ErrorDetail("HTML-Datei", htmlPath.toString()));

                showWarningLater("Browser konnte nicht geöffnet werden", browserFailureHint, exception, details);
            }
        });
    }

    private static void showWarningLater(String title, String hint, Throwable exception, List<ErrorDetail> details) {
        Platform.runLater(() -> ProblemDialog.show(Alert.AlertType.WARNING, title, hint, exception, details));
    }
}
