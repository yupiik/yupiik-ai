/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.yupiik.ia.agent.report;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import io.yupiik.fusion.framework.api.ConfiguringContainer;
import io.yupiik.fusion.json.JsonMapper;
import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class HtmlReportRendererTest {
    private final HtmlReportRenderer renderer = new HtmlReportRenderer();

    @Test
    void rendersMarkdownAndGroupsTopLevelH2SectionsInOrder() {
        final var html = render("""
                # **Sprint** `42` & [status](https://example.test/)

                Summary with *emphasis* and **strong** text.

                ## Test `blue`
                - First
                - Second

                ### Details
                > ## Quoted heading

                1. One
                2. Two

                ## Prod

                | Service | Count |
                | ------- | ----: |
                | **web** | 002   |
                """);

        assertInOrder(
                html,
                "<title>Sprint 42 &amp; status</title>",
                "<main>\n<header>\n<h1>Sprint 42 &amp; status</h1>\n</header>",
                "<p>Summary with <em>emphasis</em> and <strong>strong</strong> text.</p>",
                "<section>\n<h2>Test <code>blue</code></h2>",
                "<ul>\n<li>First</li>\n<li>Second</li>\n</ul>",
                "<h3>Details</h3>",
                "<blockquote>\n<h2>Quoted heading</h2>\n</blockquote>",
                "<ol>\n<li>One</li>\n<li>Two</li>\n</ol>",
                "</section>\n<section>\n<h2>Prod</h2>",
                "<table>\n<thead>",
                "<td><strong>web</strong></td>",
                ">002</td>",
                "</table>\n</section>\n</main>");
        assertEquals(1, count(html, "<h1>"), html);
        assertEquals(2, count(html, "<section>"), html);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  \n", "#\n", "> # Not the title\n"})
    void defaultsToReportWithoutANonBlankTopLevelH1(final String content) {
        final var html = render(content);
        assertTrue(html.contains("<title>Report</title>"), html);
        assertTrue(html.contains("<header>\n<h1>Report</h1>\n</header>"), html);
    }

    @Test
    void escapesHtmlSanitizesLinksAndReplacesImagesWithAltText() {
        final var html = render("""
                # Unsafe <img src=x onerror=alert(1)> & text

                <script>alert(1)</script>

                [safe](https://example.test/) [relative](#result) [unsafe](jav&#x61;script:alert(1))
                [data](data:text/html;base64,AAAA) ![Remote *alt* & text](https://example.test/pixel.png)
                ![Relative alt](local.png)
                """);
        assertInOrder(
                html,
                "<title>Unsafe &lt;img src=x onerror=alert(1)&gt; &amp; text</title>",
                "&lt;script&gt;alert(1)&lt;/script&gt;",
                "href=\"https://example.test/\"",
                "href=\"#result\"",
                "href=\"\">unsafe</a>",
                "href=\"\">data</a>",
                "Remote alt &amp; text",
                "Relative alt");
        assertFalse(html.contains("<img"), html);
        assertFalse(html.contains("pixel.png"), html);
        assertFalse(html.contains("href=\"javascript:"), html);
        assertFalse(html.contains("<script>alert(1)"), html);
    }

    @Test
    void parsesWidgetsAsMarkdownBlocksAndKeepsRowsLiteral() {
        final var html = render("""
                ## Test
                Before the KPIs.
                {% kpis %}
                | **Failed** | 002 |
                | Pending | <unused> |
                {% /kpis %}
                After the KPIs.

                > {% kpis %}
                > Passing | 003
                > {% /kpis %}
                """);
        assertInOrder(
                html,
                "<p>Before the KPIs.</p>",
                "<dl class=\"kpis\">",
                "<dt>**Failed**</dt><dd>002</dd>",
                "<dt>Pending</dt><dd>&lt;unused&gt;</dd>",
                "</dl>",
                "<p>After the KPIs.</p>",
                "<blockquote>\n<dl class=\"kpis\">",
                "<dt>Passing</dt><dd>003</dd>",
                "</dl>\n</blockquote>");
    }

    @Test
    void treatsWidgetSyntaxAsLiteralInMarkdownCode() {
        final var html = render("""
                ````markdown
                ```
                {% invalid %}
                {% /pie %}
                ````

                > ~~~
                > {% bar title="Not a chart" %}
                > ~~~

                    {% /line %}

                Inline `{% /kpis %}` and in prose {% /kpis %}.
                """);
        assertInOrder(
                html,
                "<pre><code class=\"language-markdown\">```\n{% invalid %}\n{% /pie %}\n</code></pre>",
                "<pre><code>{% bar title=&quot;Not a chart&quot; %}\n</code></pre>",
                "<pre><code>{% /line %}\n</code></pre>",
                "<code>{% /kpis %}</code> and in prose {% /kpis %}.");
        assertFalse(html.contains("<figure data-chart"), html);
    }

    @Test
    void inlinesSharedAssetsAndOnlyLoadsTheChartScriptForCharts() throws IOException {
        final var css = asset("report.css");
        final var tables = asset("tables.js");
        final var charts = asset("charts.js");
        final var prose = render("# Report text");
        assertInOrder(prose, "<style>\n" + css, "<script>\n" + tables);
        assertFalse(prose.contains(charts), prose);

        final var html = render("""
                {% bar title="Latency \\"p95\\" & <baseline>" %}
                Service | ms
                api | 12
                {% /bar %}

                {% line title="Deployments" %}
                Week | Test | Prod
                one | 12 | 15
                {% /line %}

                {% pie title="Traffic" %}
                Service | Requests
                web | 23
                {% /pie %}
                """);
        assertInOrder(
                html,
                "<figure data-chart=\"bar\"><figcaption>Latency &quot;p95&quot; &amp; &lt;baseline&gt;</figcaption>",
                "<tr><td>api</td><td>12</td></tr>",
                "<figure data-chart=\"line\"><figcaption>Deployments</figcaption>",
                "<figure data-chart=\"pie\"><figcaption>Traffic</figcaption>",
                "</main>",
                "<script>\n" + tables,
                "<script>\n" + charts);
        assertEquals(1, count(html, charts));
        assertFalse(html.contains("<script src="), html);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedWidgets")
    void rejectsMalformedWidgets(final String description, final String content, final String message) {
        final var failure = assertThrows(IllegalArgumentException.class, () -> render(content), description);
        assertTrue(failure.getMessage().contains(message), failure::getMessage);
    }

    private static Stream<Arguments> malformedWidgets() {
        return Stream.of(
                arguments("unknown tag", "# Title\n{% other %}", "Markdoc line 2: unknown tag"),
                arguments("stray closing tag", "{% /kpis %}", "unexpected closing tag"),
                arguments("mismatched close", "{% kpis %}\na | b\n{% /pie %}", "expected closing tag for kpis"),
                arguments("missing close", "{% kpis %}\na | b", "missing closing tag for kpis"),
                arguments("nesting", "{% kpis %}\n{% kpis %}", "nested tags"),
                arguments("attributes on KPIs", "{% kpis title=\"x\" %}", "only supported on opening chart tags"),
                arguments(
                        "attributes on closing tag", "{% /bar title=\"x\" %}", "only supported on opening chart tags"),
                arguments("missing chart title", "{% bar %}", "expected a non-blank chart title"),
                arguments("dynamic chart title", "{% bar title=$value %}", "double-quoted title"),
                arguments("unknown attribute", "{% bar title=\"x\" custom=\"y\" %}", "double-quoted title"),
                arguments("malformed delimiter", "{% kpis }", "standalone tag"),
                arguments("trailing text", "{% kpis %} trailing text", "standalone tag"),
                arguments("invalid KPI row", "{% kpis %}\nonly one column\n{% /kpis %}", "widget row"),
                arguments(
                        "invalid chart row",
                        "{% bar title=\"Bad\" %}\nLabel | Value\na | abc\n{% /bar %}",
                        "finite numbers"));
    }

    @Test
    void rejectsMissingContent() {
        assertThrows(IllegalArgumentException.class, () -> renderer.render(null));
        assertThrows(IllegalArgumentException.class, () -> renderer.render(new HtmlReport(null)));
    }

    @Test
    void roundTripsContentThroughFusionJsonAndUsesTheManagedRenderer() {
        final var report = new HtmlReport("# Deployment\n\nCheck service latency.");
        try (final var container = ConfiguringContainer.of().start();
                final var mapper = container.lookup(JsonMapper.class);
                final var managedRenderer = container.lookup(HtmlReportRenderer.class)) {
            final var json = mapper.instance();
            final var decoded = json.fromString(HtmlReport.class, json.toString(report));
            assertEquals(report, decoded);
            assertEquals(renderer.render(report), managedRenderer.instance().render(decoded));
        }
    }

    private String render(final String content) {
        return renderer.render(new HtmlReport(content));
    }

    private static String asset(final String name) throws IOException {
        try (final var stream = HtmlReportRenderer.class.getResourceAsStream("/io/yupiik/ia/agent/report/" + name)) {
            assertNotNull(stream, name);
            return new String(stream.readAllBytes(), UTF_8);
        }
    }

    private static int count(final String html, final String fragment) {
        var count = 0;
        var offset = 0;
        while ((offset = html.indexOf(fragment, offset)) != -1) {
            count++;
            offset += fragment.length();
        }
        return count;
    }

    private static void assertInOrder(final String html, final String... fragments) {
        var offset = 0;
        for (final var fragment : fragments) {
            final var next = html.indexOf(fragment, offset);
            assertTrue(next >= offset, "Missing or out of order: " + fragment + " in " + html);
            offset = next + fragment.length();
        }
    }
}
