/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.yupiik.ia.agent.report;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.ia.agent.report.internal.ReportWidgets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.Document;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Node;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.parser.SourceLine;
import org.commonmark.parser.block.AbstractBlockParser;
import org.commonmark.parser.block.BlockContinue;
import org.commonmark.parser.block.BlockStart;
import org.commonmark.parser.block.ParserState;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.DefaultUrlSanitizer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;

/** Renders Markdown with report-specific Markdoc blocks as a standalone HTML document. */
@ApplicationScoped
public class HtmlReportRenderer {
    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder()
            .extensions(EXTENSIONS)
            .includeSourceSpans(IncludeSourceSpans.BLOCKS)
            .customBlockParserFactory((state, matched) -> WidgetBlockParser.tryStart(state))
            .build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .escapeHtml(true)
            .sanitizeUrls(true)
            .urlSanitizer(new DefaultUrlSanitizer(List.of("http", "https", "mailto")))
            .nodeRendererFactory(ReportNodeRenderer::new)
            .build();

    /**
     * Renders the complete report. The first top-level H1 becomes the plain-text report title.
     *
     * @throws IllegalArgumentException if the report content is missing or a widget is invalid
     */
    public String render(final HtmlReport report) {
        if (report == null || report.content() == null) {
            throw new IllegalArgumentException("Expected report content");
        }
        return RENDERER.render(PARSER.parse(report.content()));
    }

    private static final class ReportNodeRenderer implements NodeRenderer {
        private final HtmlNodeRendererContext context;
        private final HtmlWriter html;
        private boolean hasCharts;

        private ReportNodeRenderer(final HtmlNodeRendererContext context) {
            this.context = context;
            this.html = context.getWriter();
        }

        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(Document.class, WidgetBlock.class, Image.class);
        }

        @Override
        public void render(final Node node) {
            switch (node) {
                case Document document -> document(document);
                case WidgetBlock widget -> {
                    html.line();
                    html.raw(widget.render());
                    html.line();
                    hasCharts |= widget.kind != WidgetKind.KPIS;
                }
                case Image image -> html.text(plainText(image));
                default -> throw new IllegalArgumentException("Unexpected report node: " + node.getClass());
            }
        }

        private void document(final Document document) {
            Heading titleHeading = null;
            for (var child = document.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof Heading heading && heading.getLevel() == 1) {
                    titleHeading = heading;
                    break;
                }
            }
            final var headingText =
                    titleHeading == null ? "" : plainText(titleHeading).strip();
            final var title = headingText.isEmpty() ? "Report" : headingText;

            html.raw("""
                    <!doctype html>
                    <html lang="en">
                    <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    """);
            textElement("title", title);
            inlineAsset("style", Assets.CSS);
            html.raw("</head>\n<body>\n<main>\n<header>\n");
            textElement("h1", title);
            html.raw("</header>\n");

            var inSection = false;
            for (var child = document.getFirstChild(); child != null; child = child.getNext()) {
                if (child == titleHeading) {
                    continue;
                }
                if (child instanceof Heading heading && heading.getLevel() == 2) {
                    if (inSection) {
                        html.raw("</section>\n");
                    }
                    html.raw("<section>\n");
                    inSection = true;
                }
                context.render(child);
            }
            if (inSection) {
                html.raw("</section>\n");
            }
            html.raw("</main>\n");
            inlineAsset("script", Assets.TABLES);
            if (hasCharts) {
                inlineAsset("script", ChartAssets.CHARTS);
            }
            html.raw("</body>\n</html>\n");
        }

        private void textElement(final String tag, final String value) {
            html.tag(tag);
            html.text(value);
            html.tag("/" + tag);
            html.line();
        }

        private void inlineAsset(final String tag, final String content) {
            html.tag(tag);
            html.line();
            html.raw(content);
            html.line();
            html.tag("/" + tag);
            html.line();
        }
    }

    private static String plainText(final Node node) {
        final var text = new StringBuilder();
        node.accept(new AbstractVisitor() {
            @Override
            public void visit(final Text node) {
                text.append(node.getLiteral());
            }

            @Override
            public void visit(final Code node) {
                text.append(node.getLiteral());
            }

            @Override
            public void visit(final HtmlInline node) {
                text.append(node.getLiteral());
            }

            @Override
            public void visit(final SoftLineBreak node) {
                text.append(' ');
            }

            @Override
            public void visit(final HardLineBreak node) {
                text.append(' ');
            }
        });
        return text.toString();
    }

    private static final class Assets {
        private static final String CSS = readAsset("report.css");
        private static final String TABLES = readAsset("tables.js");
    }

    private static final class ChartAssets {
        private static final String CHARTS = readAsset("charts.js");
    }

    private static String readAsset(final String name) {
        final var path = "/io/yupiik/ia/agent/report/" + name;
        try (final var stream = HtmlReportRenderer.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing report asset: " + path);
            }
            return new String(stream.readAllBytes(), UTF_8);
        } catch (final IOException e) {
            throw new IllegalStateException("Could not read report asset: " + path, e);
        }
    }

    private enum WidgetKind {
        KPIS("kpis"),
        BAR("bar"),
        LINE("line"),
        PIE("pie");

        private final String tagName;

        WidgetKind(final String tagName) {
            this.tagName = tagName;
        }
    }

    private static final class WidgetBlock extends CustomBlock {
        private final WidgetKind kind;
        private final String title;
        private final int openingLine;
        private final List<String> lines = new ArrayList<>();

        private WidgetBlock(final WidgetKind kind, final String title, final int openingLine) {
            this.kind = kind;
            this.title = title;
            this.openingLine = openingLine;
        }

        private String render() {
            try {
                return ReportWidgets.render(kind.tagName, title, lines);
            } catch (final IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "Markdoc line " + openingLine + " (" + kind.tagName + "): " + e.getMessage(), e);
            }
        }
    }

    private static final class WidgetBlockParser extends AbstractBlockParser {
        private static final Pattern TAG = Pattern.compile(
                "\\{%[ \\t]*(/)?([a-z]+)(?:[ \\t]+title[ \\t]*=[ \\t]*\"((?:[^\"\\\\]|\\\\[\"\\\\])*+)\")?[ \\t]*%\\}[ \\t]*");
        private static final Pattern TITLE_ESCAPE = Pattern.compile("\\\\([\"\\\\])");

        private final WidgetBlock block;
        private boolean opening = true;
        private boolean closed;

        private WidgetBlockParser(final Tag tag, final int openingLine) {
            this.block = new WidgetBlock(tag.kind(), tag.title(), openingLine);
        }

        private static BlockStart tryStart(final ParserState state) {
            final var tag = tag(state);
            if (tag == null) {
                return BlockStart.none();
            }
            if (tag.closing()) {
                throw invalid(lineNumber(state), "unexpected closing tag: " + tag.kind().tagName);
            }
            return BlockStart.of(new WidgetBlockParser(tag, lineNumber(state)))
                    .atIndex(state.getLine().getContent().length());
        }

        @Override
        public WidgetBlock getBlock() {
            return block;
        }

        @Override
        public BlockContinue tryContinue(final ParserState state) {
            final var tag = tag(state);
            if (tag == null) {
                // The widget is a leaf block: don't interpret Markdown inside its raw rows.
                return BlockContinue.atIndex(state.getIndex());
            }
            if (!tag.closing()) {
                throw invalid(lineNumber(state), "nested tags are not supported");
            }
            if (tag.kind() != block.kind) {
                throw invalid(lineNumber(state), "expected closing tag for " + block.kind.tagName);
            }
            closed = true;
            return BlockContinue.finished();
        }

        @Override
        public void addLine(final SourceLine line) {
            if (opening) {
                opening = false;
            } else {
                block.lines.add(line.getContent().toString());
            }
        }

        @Override
        public void closeBlock() {
            if (!closed) {
                throw invalid(block.openingLine, "missing closing tag for " + block.kind.tagName);
            }
        }

        private static Tag tag(final ParserState state) {
            if (state.getIndent() >= 4) {
                return null;
            }
            final var line = state.getLine().getContent();
            final var start = state.getNextNonSpaceIndex();
            if (start + 1 >= line.length() || line.charAt(start) != '{' || line.charAt(start + 1) != '%') {
                return null;
            }
            final var matcher = TAG.matcher(line).region(start, line.length());
            if (!matcher.matches()) {
                throw invalid(lineNumber(state), "expected a standalone tag with at most a double-quoted title");
            }
            final var name = matcher.group(2);
            final WidgetKind kind;
            try {
                kind = WidgetKind.valueOf(name.toUpperCase(Locale.ROOT));
            } catch (final IllegalArgumentException e) {
                throw invalid(lineNumber(state), "unknown tag: " + name);
            }
            final var closing = matcher.group(1) != null;
            final var title = matcher.group(3);
            if (title != null && (closing || kind == WidgetKind.KPIS)) {
                throw invalid(lineNumber(state), "titles are only supported on opening chart tags");
            }
            if (!closing && kind != WidgetKind.KPIS && (title == null || title.isBlank())) {
                throw invalid(lineNumber(state), "expected a non-blank chart title");
            }
            return new Tag(
                    kind,
                    closing,
                    title == null ? null : TITLE_ESCAPE.matcher(title).replaceAll("$1"));
        }

        private static int lineNumber(final ParserState state) {
            return state.getLine().getSourceSpan().getLineIndex() + 1;
        }

        private static IllegalArgumentException invalid(final int line, final String message) {
            return new IllegalArgumentException("Markdoc line " + line + ": " + message);
        }

        private record Tag(WidgetKind kind, boolean closing, String title) {}
    }
}
