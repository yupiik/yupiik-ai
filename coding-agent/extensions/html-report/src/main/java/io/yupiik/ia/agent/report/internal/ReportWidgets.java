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
package io.yupiik.ia.agent.report.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class ReportWidgets {
    private static final Pattern DECIMAL =
            Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");

    private ReportWidgets() {}

    /**
     * Renders raw widget body lines as HTML. Chart bodies start with a header row;
     * KPI bodies contain only label/value rows.
     */
    public static String render(final String name, final String title, final List<String> lines) {
        return switch (name) {
            case "kpis" -> renderKpis(rows(lines));
            case "bar", "line", "pie" -> renderChart(name, title, rows(lines));
            case null, default -> throw new IllegalArgumentException("Unsupported report widget");
        };
    }

    private static List<List<String>> rows(final List<String> lines) {
        if (lines == null) {
            throw new IllegalArgumentException("Widget body is required");
        }
        final var rows = new ArrayList<List<String>>();
        for (final var line : lines) {
            if (line == null || line.contains("\n") || line.contains("\r")) {
                throw new IllegalArgumentException("Expected one widget row per body line");
            }
            if (!line.isBlank()) {
                rows.add(splitRow(line.strip()));
            }
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Widget body must contain at least one row");
        }
        return rows;
    }

    private static List<String> splitRow(final String line) {
        final var cells = new ArrayList<String>();
        final var cell = new StringBuilder();
        for (int i = line.startsWith("|") ? 1 : 0; i < line.length(); i++) {
            final var ch = line.charAt(i);
            if (ch == '\\' && i + 1 < line.length() && (line.charAt(i + 1) == '|' || line.charAt(i + 1) == '\\')) {
                cell.append(line.charAt(++i));
            } else if (ch == '|') {
                cells.add(cell.toString().strip());
                if (i == line.length() - 1) {
                    return cells;
                }
                cell.setLength(0);
            } else {
                cell.append(ch);
            }
        }
        cells.add(cell.toString().strip());
        return cells;
    }

    private static void validateRow(final List<String> row, final int columns) {
        if (row.size() != columns || row.stream().anyMatch(String::isEmpty)) {
            throw new IllegalArgumentException("Expected a widget row with " + columns + " non-blank columns");
        }
    }

    private static String renderKpis(final List<List<String>> rows) {
        final var html = new StringBuilder("<dl class=\"kpis\">");
        for (final var row : rows) {
            validateRow(row, 2);
            var label = row.getFirst();
            final var suffix = label.lastIndexOf(':');
            final var classAttribute = suffix < 0
                    ? ""
                    : switch (label.substring(suffix + 1)) {
                        case "success" -> " class=\"success\"";
                        case "danger" -> " class=\"danger\"";
                        case "warning" -> " class=\"warning\"";
                        case "info" -> " class=\"info\"";
                        default -> "";
                    };
            if (!classAttribute.isEmpty()) {
                label = label.substring(0, suffix).stripTrailing();
                if (label.isEmpty()) {
                    throw new IllegalArgumentException("KPI status requires a label");
                }
            }
            html.append("<div").append(classAttribute).append("><dt>");
            escape(html, label);
            html.append("</dt><dd>");
            escape(html, row.get(1));
            html.append("</dd></div>");
        }
        return html.append("</dl>").toString();
    }

    private static String renderChart(final String name, final String title, final List<List<String>> rows) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Chart title is required");
        }
        final var header = rows.getFirst();
        final var columns = header.size();
        if (rows.size() < 2 || columns < 2 || ("pie".equals(name) && columns != 2)) {
            throw new IllegalArgumentException("Chart requires a label column, value columns and at least one data row"
                    + " (pie charts require exactly one value column)");
        }
        validateRow(header, columns);

        // The caller has already restricted name to the three fixed chart names.
        final var html = new StringBuilder("<figure data-chart=\"").append(name).append("\"><figcaption>");
        escape(html, title);
        html.append("</figcaption><table><thead>");
        appendRow(html, header, "th");
        html.append("</thead><tbody>");
        for (int i = 1; i < rows.size(); i++) {
            final var row = rows.get(i);
            validateRow(row, columns);
            for (int j = 1; j < columns; j++) {
                final var value = row.get(j);
                if (!DECIMAL.matcher(value).matches() || !Double.isFinite(Double.parseDouble(value))) {
                    throw new IllegalArgumentException("Chart values must be finite numbers");
                }
            }
            appendRow(html, row, "td");
        }
        return html.append("</tbody></table></figure>").toString();
    }

    private static void appendRow(final StringBuilder html, final List<String> row, final String tag) {
        html.append("<tr>");
        for (final var cell : row) {
            html.append('<').append(tag).append('>');
            escape(html, cell);
            html.append("</").append(tag).append('>');
        }
        html.append("</tr>");
    }

    private static void escape(final StringBuilder html, final String text) {
        for (int i = 0; i < text.length(); i++) {
            switch (text.charAt(i)) {
                case '&' -> html.append("&amp;");
                case '<' -> html.append("&lt;");
                case '>' -> html.append("&gt;");
                case '"' -> html.append("&quot;");
                case '\'' -> html.append("&#39;");
                default -> html.append(text.charAt(i));
            }
        }
    }
}
