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

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import java.util.List;

/** Renders ordered report items as a standalone HTML document. */
@ApplicationScoped
public class HtmlReportRenderer {
    private static final String STYLE = """
            <style>
              :root {
                color-scheme: light;
                font-family: system-ui, sans-serif;
                line-height: 1.6;
                color: #17243b;
                background: #f2f5fa;
              }
              * { box-sizing: border-box; }
              body { margin: 0; }
              main {
                display: grid;
                gap: 1rem;
                max-width: 72rem;
                margin: auto;
                padding: clamp(1rem, 4vw, 3rem);
                overflow-wrap: anywhere;
              }
              header {
                padding: clamp(1.25rem, 5vw, 3.5rem);
                border-radius: 1rem;
                background: linear-gradient(125deg, #162840, #214f79);
                color: #fff;
              }
              h1, h2, p, dl, dd { margin: 0; }
              h1 { font-size: clamp(1.8rem, 5vw, 3.25rem); line-height: 1.15; }
              h2 { margin-top: 0.75rem; line-height: 1.25; }
              p { max-width: 75ch; white-space: pre-wrap; }
              .kpis {
                display: grid;
                grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
                gap: 0.75rem;
              }
              .kpis > div, .table-wrap {
                min-width: 0;
                border: 1px solid #d5deeb;
                border-radius: 0.75rem;
                background: #fff;
              }
              .kpis > div { padding: 1rem; }
              dt { color: #435773; font-weight: 600; }
              dd { color: #174875; font-size: 1.65rem; font-weight: 700; }
              .table-wrap { overflow-x: auto; }
              .table-wrap:focus-visible { outline: 2px solid #174875; outline-offset: 3px; }
              table { width: 100%; border-collapse: collapse; }
              th, td { padding: 0.65rem 1rem; text-align: start; vertical-align: top; }
              th { background: #e6eef8; }
              td { border-top: 1px solid #d5deeb; }
              tbody tr:nth-child(even) { background: #f7f9fc; }
              @media print {
                :root, header { background: #fff; color: #17243b; }
                main, header { padding: 0; }
                .kpis > div { break-inside: avoid; }
              }
            </style>
            """;

    /**
     * Renders the report in item order.
     *
     * @throws IllegalArgumentException if the report or an item does not match the report format
     */
    public String render(final HtmlReport report) {
        if (report == null || report.items() == null) {
            throw new IllegalArgumentException("Expected a report with an items array");
        }
        final var title = report.title() == null || report.title().isBlank() ? "Report" : report.title();
        final var html = new StringBuilder("""
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                """);
        appendElement(html, "title", title);
        html.append(STYLE).append("</head>\n<body>\n<main>\n<header>\n");
        appendElement(html, "h1", title);
        html.append("</header>\n");

        var index = 0;
        for (final var value : report.items()) {
            final var path = "items[" + index++ + "]";
            final var item = array(value, path);
            if (item.isEmpty()) {
                throw invalid(path, "expected an item kind");
            }
            switch (string(item.getFirst(), path + " kind")) {
                case "heading" -> appendElement(html, "h2", text(item, path));
                case "text" -> appendElement(html, "p", text(item, path));
                case "kpis" -> appendKpis(html, item.subList(1, item.size()), path);
                case "table" -> appendTable(html, item, path);
                default -> throw invalid(path, "unknown item kind");
            }
        }
        return html.append("</main>\n</body>\n</html>\n").toString();
    }

    private String text(final List<?> item, final String path) {
        if (item.size() != 2) {
            throw invalid(path, "expected a kind and one string");
        }
        return string(item.get(1), path);
    }

    private void appendKpis(final StringBuilder html, final List<?> entries, final String path) {
        if (entries.isEmpty()) {
            throw invalid(path, "expected at least one KPI pair");
        }
        html.append("<dl class=\"kpis\">\n");
        if (entries.getFirst() instanceof String) {
            if (entries.size() % 2 != 0) {
                throw invalid(path, "expected an even number of KPI labels and values");
            }
            for (var i = 0; i < entries.size(); i += 2) {
                appendKpi(html, entries.get(i), entries.get(i + 1), path);
            }
        } else {
            for (final var entry : unwrapOnce(entries)) {
                final var pair = array(entry, path + " KPI pair");
                if (pair.size() != 2) {
                    throw invalid(path, "expected a KPI label and value in each pair");
                }
                appendKpi(html, pair.getFirst(), pair.getLast(), path);
            }
        }
        html.append("</dl>\n");
    }

    private void appendKpi(final StringBuilder html, final Object label, final Object value, final String path) {
        html.append("<div>\n");
        appendElement(html, "dt", string(label, path + " KPI label"));
        appendElement(html, "dd", string(value, path + " KPI value"));
        html.append("</div>\n");
    }

    private void appendTable(final StringBuilder html, final List<?> item, final String path) {
        if (item.size() < 2) {
            throw invalid(path, "expected a table header");
        }
        final var headers = array(item.get(1), path + " table header");
        if (headers.isEmpty()) {
            throw invalid(path, "expected at least one table column");
        }
        html.append("<div class=\"table-wrap\" role=\"region\" aria-label=\"Report table\" tabindex=\"0\">\n")
                .append("<table>\n<thead>\n<tr>\n");
        for (final var header : headers) {
            html.append("<th scope=\"col\">");
            appendEscaped(html, string(header, path + " column header"));
            html.append("</th>\n");
        }
        html.append("</tr>\n</thead>\n<tbody>\n");
        for (final var entry : unwrapOnce(item.subList(2, item.size()))) {
            final var row = array(entry, path + " table row");
            if (row.size() != headers.size()) {
                throw invalid(path, "expected " + headers.size() + " cells in each table row");
            }
            html.append("<tr>\n");
            for (final var cell : row) {
                appendElement(html, "td", string(cell, path + " table cell"));
            }
            html.append("</tr>\n");
        }
        html.append("</tbody>\n</table>\n</div>\n");
    }

    private List<?> unwrapOnce(final List<?> entries) {
        // A regular row or pair starts with a string; a wrapper starts with another array.
        if (entries.size() == 1
                && entries.getFirst() instanceof List<?> nested
                && !nested.isEmpty()
                && nested.getFirst() instanceof List<?>) {
            return nested;
        }
        return entries;
    }

    private List<?> array(final Object value, final String path) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw invalid(path, "expected an array");
    }

    private String string(final Object value, final String path) {
        if (value instanceof String text) {
            return text;
        }
        throw invalid(path, "expected a string");
    }

    private IllegalArgumentException invalid(final String path, final String message) {
        return new IllegalArgumentException(path + ": " + message);
    }

    private void appendElement(final StringBuilder html, final String tag, final String text) {
        html.append('<').append(tag).append('>');
        appendEscaped(html, text);
        html.append("</").append(tag).append(">\n");
    }

    private void appendEscaped(final StringBuilder html, final String text) {
        for (var i = 0; i < text.length(); i++) {
            final var c = text.charAt(i);
            switch (c) {
                case '&' -> html.append("&amp;");
                case '<' -> html.append("&lt;");
                case '>' -> html.append("&gt;");
                case '"' -> html.append("&quot;");
                case '\'' -> html.append("&#39;");
                default -> html.append(c);
            }
        }
    }
}
