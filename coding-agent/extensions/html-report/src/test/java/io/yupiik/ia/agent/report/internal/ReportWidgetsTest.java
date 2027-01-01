/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package io.yupiik.ia.agent.report.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class ReportWidgetsTest {
    @Test
    void rendersKpisInOrderWithOnlyRecognizedStatusClasses() {
        assertEquals(
                "<dl class=\"kpis\">"
                        + "<div class=\"success\"><dt>Passed | skipped</dt><dd>007</dd></div>"
                        + "<div class=\"danger\"><dt>Failed</dt><dd>2</dd></div>"
                        + "<div class=\"warning\"><dt>Retries</dt><dd>4</dd></div>"
                        + "<div class=\"info\"><dt>Retries</dt><dd>5</dd></div>"
                        + "<div><dt>Source</dt><dd>C:\\logs</dd></div>"
                        + "<div><dt>Note:custom</dt><dd>Ends in |</dd></div></dl>",
                ReportWidgets.render(
                        "kpis",
                        null,
                        List.of(
                                "  | Passed \\| skipped:success | 007 | ",
                                "Failed:danger | 2",
                                " \t ",
                                "| Retries:warning | 4",
                                "Retries:info | 5 |",
                                "Source | C:\\logs",
                                "Note:custom | Ends in \\|")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bar", "line", "pie"})
    void rendersAccessibleChartFallbackWithoutScripts(final String name) {
        assertEquals(
                "<figure data-chart=\"" + name + "\"><figcaption>Runs</figcaption>"
                        + "<table><thead><tr><th>Label</th><th>Total</th></tr></thead>"
                        + "<tbody><tr><td>Test</td><td>+007</td></tr><tr><td>Prod | Canaries</td><td>0.5e2</td></tr>"
                        + "</tbody></table></figure>",
                ReportWidgets.render(
                        name, "Runs", List.of("| Label | Total |", "Test | +007", "", "Prod \\| Canaries | 0.5e2")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bar", "line"})
    void rendersMultipleSeries(final String name) {
        assertEquals(
                "<figure data-chart=\"" + name + "\"><figcaption>Changes</figcaption>"
                        + "<table><thead><tr><th>Label</th><th>Before</th><th>After</th></tr></thead>"
                        + "<tbody><tr><td>Test</td><td>-1.5</td><td>.2</td></tr></tbody></table></figure>",
                ReportWidgets.render(name, "Changes", List.of("Label | Before | After", "Test | -1.5 | .2")));
    }

    @Test
    void escapesAllTextFields() {
        final var payload = "<script>alert(\"x\", 'y')</script> &amp;";
        final var escaped = "&lt;script&gt;alert(&quot;x&quot;, &#39;y&#39;)&lt;/script&gt; &amp;amp;";
        assertEquals(
                "<dl class=\"kpis\"><div class=\"info\"><dt>" + escaped + "</dt><dd>" + escaped + "</dd></div></dl>",
                ReportWidgets.render("kpis", null, List.of(payload + ":info | " + payload)));
        assertEquals(
                "<figure data-chart=\"bar\"><figcaption>" + escaped + "</figcaption>"
                        + "<table><thead><tr><th>" + escaped + "</th><th>" + escaped + "</th></tr></thead>"
                        + "<tbody><tr><td>" + escaped + "</td><td>3</td></tr></tbody></table></figure>",
                ReportWidgets.render("bar", payload, List.of(payload + " | " + payload, payload + " | 3")));
    }

    @ParameterizedTest
    @MethodSource("malformedWidgets")
    void rejectsMalformedWidgets(final String name, final String title, final List<String> lines) {
        assertThrows(IllegalArgumentException.class, () -> ReportWidgets.render(name, title, lines));
    }

    static Stream<Arguments> malformedWidgets() {
        return Stream.of(
                arguments(null, null, List.of("A | B")),
                arguments("BAR", "Title", List.of("Label | Total", "A | 1")),
                arguments("kpis", null, null),
                arguments("kpis", null, Collections.singletonList(null)),
                arguments("kpis", null, List.of("", " \t ")),
                arguments("kpis", null, List.of("no separator")),
                arguments("kpis", null, List.of("| A | B | C |")),
                arguments("kpis", null, List.of("| A | |")),
                arguments("kpis", null, List.of("| | B |")),
                arguments("kpis", null, List.of(":success | B")),
                arguments("kpis", null, List.of("A | B\nC | D")),
                arguments("bar", null, List.of("Label | Total", "A | 1")),
                arguments("line", " \t ", List.of("Label | Total", "A | 1")),
                arguments("bar", "Title", List.of("Label | Total")),
                arguments("line", "Title", List.of("| Label |", "| A |")),
                arguments("line", "Title", List.of("Label | ", "A | 1")),
                arguments("bar", "Title", List.of("Label | Total | Extra", "A | 1")),
                arguments("line", "Title", List.of("Label | Total", "A | 1 | 2")),
                arguments("pie", "Title", List.of("Label | Total | Extra", "A | 1 | 2")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NaN", "Infinity", "-Infinity", "1e309", "two", "1f", "0x1p0", "1,000"})
    void rejectsInvalidNumbersInAnyValueColumn(final String value) {
        assertThrows(
                IllegalArgumentException.class,
                () -> ReportWidgets.render("line", "Title", List.of("Label | First | Second", "A | 1 | " + value)));
    }
}
