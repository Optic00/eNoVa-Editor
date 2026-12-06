package de.muenchen.enovaeditor.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Hält die Fachlogik frei von der Oberfläche.
 * Jede Klasse, die JavaFX oder AWT verwenden darf, steht ausdrücklich in {@link #UI_CLASSES}.
 */
@AnalyzeClasses(
        packages = "de.muenchen.enovaeditor",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class ArchitectureTest {

    private static final Set<String> UI_CLASSES = Set.of(
            "de.muenchen.enovaeditor.Launcher",
            "de.muenchen.enovaeditor.EnovaEditorApplication",
            "de.muenchen.enovaeditor.MainController",
            "de.muenchen.enovaeditor.browser.BrowserOpener",
            "de.muenchen.enovaeditor.config.caseworker.CaseworkerDialog",
            "de.muenchen.enovaeditor.error.ProblemDialog",
            "de.muenchen.enovaeditor.help.HelpLink"
    );

    private static final DescribedPredicate<JavaClass> UI_CLASS =
            new DescribedPredicate<>("a UI class") {
                @Override
                public boolean test(JavaClass javaClass) {
                    return UI_CLASSES.contains(topLevelName(javaClass));
                }
            };

    private static final DescribedPredicate<JavaClass> NOT_UI_CLASS =
            new DescribedPredicate<>("not a UI class") {
                @Override
                public boolean test(JavaClass javaClass) {
                    return !UI_CLASSES.contains(topLevelName(javaClass));
                }
            };

    @ArchTest
    static final ArchRule onlyUiClassesUseJavaFx = noClasses()
            .that(NOT_UI_CLASS)
            .should().dependOnClassesThat().resideInAPackage("javafx..");

    // Kern und Kommandozeile laufen auch ohne Bildschirm, etwa auf einem Server.
    @ArchTest
    static final ArchRule onlyUiClassesUseAwt = noClasses()
            .that(NOT_UI_CLASS)
            .should().dependOnClassesThat().resideInAPackage("java.awt..");

    @ArchTest
    static final ArchRule businessLogicDoesNotUseUiClasses = noClasses()
            .that(NOT_UI_CLASS)
            .should().dependOnClassesThat(UI_CLASS);

    // Innere und anonyme Klassen gehören zu ihrer äußeren Klasse.
    private static String topLevelName(JavaClass javaClass) {
        String name = javaClass.getName();
        int nested = name.indexOf('$');
        return nested < 0 ? name : name.substring(0, nested);
    }
}
