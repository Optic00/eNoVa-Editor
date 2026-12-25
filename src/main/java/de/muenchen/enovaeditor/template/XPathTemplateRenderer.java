package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.codelist.CodelistConfig;
import de.muenchen.enovaeditor.codelist.CodelistDefinition;
import de.muenchen.enovaeditor.codelist.GenericodeReader;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.xml.XPathReader;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.xpath.XPathExpressionException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class XPathTemplateRenderer {

    // Ein Durchlauf erkennt alle Platzhalter. Eingesetzte Werte werden danach nie wieder durchsucht:
    // Sie stammen aus der Nachricht und dürfen nicht als Teil der Vorlage gelten.
    private static final Pattern TOKEN = Pattern.compile(
            "\\{\\{#each\\s+xpath:(?<each>.+?)}}"
                    + "|(?<end>\\{\\{/each}})"
                    + "|\\{\\{codelist:(?<codelist>[\\w.-]+)\\s+xpath:(?<key>.+?)}}"
                    + "|\\{\\{xpath:(?<value>.+?)}}",
            Pattern.DOTALL
    );

    private final XPathReader xpathReader = new XPathReader();

    // Ohne Angabe (null) gilt das Programmverzeichnis aus ApplicationPaths.
    private final Path applicationDirectory;

    public XPathTemplateRenderer() {
        this(null);
    }

    public XPathTemplateRenderer(Path applicationDirectory) {
        this.applicationDirectory = applicationDirectory;
    }

    public String render(TemplateSource template, Document document) throws AppException {

        List<Part> parts = parse(template);

        CodelistConfig codelists;

        try {
            codelists = new CodelistConfig(applicationDirectory);
        } catch (AppException exception) {
            throw addTemplateContext(exception, template, null);
        }

        StringBuilder result = new StringBuilder();

        render(template, parts, document, codelists, result);

        return result.toString();
    }

    private sealed interface Part {
    }

    /** Text der Vorlage, der unverändert übernommen wird. */
    private record Text(String content) implements Part {
    }

    private record Value(String xpath, int offset) implements Part {
    }

    private record CodelistValue(String codelist, String xpath, int offset) implements Part {
    }

    private record Each(String xpath, int offset, List<Part> parts) implements Part {
    }

    private List<Part> parse(TemplateSource source) throws AppException {

        String template = source.content();
        Matcher matcher = TOKEN.matcher(template);

        Deque<Each> open = new ArrayDeque<>();
        List<Part> root = new ArrayList<>();
        List<Part> current = root;
        int position = 0;

        while (matcher.find()) {

            // Ein überzähliges {{/each}} bleibt als Text stehen.
            if (matcher.group("end") != null && open.isEmpty()) {
                continue;
            }

            if (matcher.start() > position) {
                current.add(new Text(template.substring(position, matcher.start())));
            }

            position = matcher.end();

            if (matcher.group("end") != null) {
                open.pop();
                current = open.isEmpty() ? root : open.peek().parts();

            } else if (matcher.group("each") != null) {
                Each each = new Each(matcher.group("each").trim(), matcher.start(), new ArrayList<>());
                current.add(each);
                open.push(each);
                current = each.parts();

            } else if (matcher.group("codelist") != null) {
                current.add(new CodelistValue(
                        matcher.group("codelist"), matcher.group("key").trim(), matcher.start()));

            } else {
                current.add(new Value(matcher.group("value").trim(), matcher.start()));
            }
        }

        if (!open.isEmpty()) {
            Each unclosed = open.peek();

            throw createTemplateException(
                    "Im Template fehlt das zugehörige {{/each}}.",
                    source,
                    unclosed.xpath(),
                    source.positionAt(unclosed.offset()),
                    null
            );
        }

        current.add(new Text(template.substring(position)));

        return root;
    }

    private void render(
            TemplateSource source,
            List<Part> parts,
            Node context,
            CodelistConfig codelists,
            StringBuilder result
    ) throws AppException {

        for (Part part : parts) {
            switch (part) {
                case Text text -> result.append(text.content());

                case Value value -> result.append(escapeHtml(
                        readValue(source, value.xpath(), value.offset(), context)));

                case CodelistValue value -> result.append(escapeHtml(
                        resolveCode(source, value, context, codelists)));

                case Each each -> {
                    for (Node node : findNodes(source, each, context)) {
                        render(source, each.parts(), node, codelists, result);
                    }
                }
            }
        }
    }

    private List<Node> findNodes(TemplateSource source, Each each, Node context) throws AppException {
        try {
            return xpathReader.findNodes(context, each.xpath());
        } catch (XPathExpressionException exception) {
            throw invalidXPath(source, each.xpath(), each.offset(), exception);
        }
    }

    private String readValue(TemplateSource source, String xpath, int offset, Node context) throws AppException {
        try {
            return xpathReader.readValue(context, xpath);
        } catch (XPathExpressionException exception) {
            throw invalidXPath(source, xpath, offset, exception);
        }
    }

    private String resolveCode(
            TemplateSource source,
            CodelistValue value,
            Node context,
            CodelistConfig codelists
    ) throws AppException {

        String code = readValue(source, value.xpath(), value.offset(), context).trim();

        try {
            CodelistDefinition definition = codelists.get(value.codelist());

            return new GenericodeReader().resolve(codelists.codelistFile(definition), definition, code);

        } catch (AppException exception) {
            throw addTemplateContext(exception, source, value.xpath());
        }
    }

    private AppException invalidXPath(
            TemplateSource source,
            String xpath,
            int offset,
            XPathExpressionException exception
    ) {
        return createTemplateException(
                "Das Template enthält einen ungültigen XPath-Ausdruck.",
                source,
                xpath,
                source.positionAt(offset),
                exception
        );
    }

    private AppException createTemplateException(
            String message,
            TemplateSource source,
            String xpathExpression,
            TemplateSource.Position position,
            Throwable cause
    ) {
        List<ErrorDetail> details = new ArrayList<>();

        details.add(new ErrorDetail(
                "Template",
                source.path().toString()
        ));
        details.add(new ErrorDetail(
                "XPath-Ausdruck",
                xpathExpression
        ));

        details.add(new ErrorDetail(
                "Template-Position",
                "Zeile " + position.line()
                        + ", Spalte " + position.column()
        ));

        if (cause == null) {
            return new AppException(message, details);
        }

        return new AppException(message, details, cause);
    }

    private AppException addTemplateContext(
            AppException exception,
            TemplateSource source,
            String xpathExpression
    ) {
        List<ErrorDetail> details = new ArrayList<>();

        details.add(new ErrorDetail(
                "Template",
                source.path().toString()
        ));

        if (xpathExpression != null && !xpathExpression.isBlank()) {
            details.add(new ErrorDetail(
                    "XPath-Ausdruck",
                    xpathExpression
            ));
        }

        details.addAll(exception.details());

        return new AppException(
                exception.getMessage(),
                details,
                exception
        );
    }

    private String escapeHtml(String value) {

        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
