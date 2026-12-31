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
package io.yupiik.ia.agent.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import io.yupiik.fusion.framework.api.ConfiguringContainer;
import io.yupiik.fusion.json.JsonMapper;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class HtmlReportRendererTest {
    private final HtmlReportRenderer renderer = new HtmlReportRenderer();

    @Test
    void preservesItemOrderDuplicatesAndStringValues() {
        final var html = renderer.render(new HtmlReport(
                "Deployment",
                List.of(
                        List.of("heading", "Environment"),
                        List.of("kpis", List.of("Failed", "002"), List.of("Failed", "003")),
                        List.of("text", "Check service latency."),
                        List.of("table", List.of("Service", "Latency"), List.of("web", "010"), List.of("api", "001")),
                        List.of("heading", "Environment"),
                        List.of("kpis", List.of("Failed", "000")),
                        List.of("text", "Check service latency."))));

        assertTrue(html.contains("<table"), html);
        assertInOrder(
                html,
                ">Environment<",
                ">Failed<",
                ">002<",
                ">Failed<",
                ">003<",
                ">Check service latency.<",
                ">Service<",
                ">Latency<",
                ">web<",
                ">010<",
                ">api<",
                ">001<",
                ">Environment<",
                ">Failed<",
                ">000<",
                ">Check service latency.<");
    }

    @Test
    void escapesEveryUserSuppliedTextField() {
        final var payload = "<script>alert(1)</script> & more";
        final var escaped = "&lt;script&gt;alert(1)&lt;/script&gt; &amp; more";
        final var html = renderer.render(new HtmlReport(
                "Title " + payload,
                List.of(
                        List.of("heading", "Heading " + payload),
                        List.of("text", "Text " + payload),
                        List.of("kpis", List.of("Label " + payload, "Value " + payload)),
                        List.of("table", List.of("Header " + payload), List.of("Cell " + payload)))));

        assertFalse(html.contains("<script>alert(1)</script>"), html);
        assertInOrder(
                html,
                "Title " + escaped,
                "Heading " + escaped,
                "Text " + escaped,
                "Label " + escaped,
                "Value " + escaped,
                "Header " + escaped,
                "Cell " + escaped);
    }

    @Test
    void normalizesFlatAndWrappedKpisAndWrappedTableRows() {
        final var firstPair = List.of("Failed", "02");
        final var secondPair = List.of("Failed", "00");
        final var headers = List.of("Service", "Latency");
        final var firstRow = List.of("web", "010");
        final var secondRow = List.of("api", "001");
        final var canonical = renderer.render(new HtmlReport(
                "Deployment",
                List.of(List.of("kpis", firstPair, secondPair), List.of("table", headers, firstRow, secondRow))));

        assertEquals(
                canonical,
                renderer.render(new HtmlReport(
                        "Deployment",
                        List.of(
                                List.of("kpis", "Failed", "02", "Failed", "00"),
                                List.of("table", headers, firstRow, secondRow)))));
        assertEquals(
                canonical,
                renderer.render(new HtmlReport(
                        "Deployment",
                        List.of(
                                List.of("kpis", List.of(firstPair, secondPair)),
                                List.of("table", headers, firstRow, secondRow)))));
        assertEquals(
                canonical,
                renderer.render(new HtmlReport(
                        "Deployment",
                        List.of(
                                List.of("kpis", firstPair, secondPair),
                                List.of("table", headers, List.of(firstRow, secondRow))))));
    }

    @Test
    void roundTripsOrderedTuplesThroughFusionJson() {
        final var report = new HtmlReport(
                "Deployment",
                List.of(
                        List.of("heading", "Environment"),
                        List.of("text", "Check service latency."),
                        List.of("kpis", List.of("Failed", "02"), List.of("Failed", "00")),
                        List.of("table", List.of("Service", "Latency"), List.of("api", "001")),
                        List.of("heading", "Environment")));
        try (final var container = ConfiguringContainer.of().start();
                final var mapper = container.lookup(JsonMapper.class)) {
            final var json = mapper.instance();
            final var decoded = json.fromString(HtmlReport.class, json.toString(report));

            assertEquals(report, decoded);
            assertEquals(renderer.render(report), renderer.render(decoded));
        }
    }

    @Test
    void defaultsMissingOrBlankTitle() {
        final var expected = renderer.render(new HtmlReport("Report", List.of()));
        assertEquals(expected, renderer.render(new HtmlReport(null, List.of())));
        assertEquals(expected, renderer.render(new HtmlReport("  ", List.of())));
    }

    @Test
    void rejectsMissingItems() {
        assertThrows(IllegalArgumentException.class, () -> renderer.render(new HtmlReport("Deployment", null)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedItems")
    void rejectsMalformedItems(final String description, final Object item) {
        final var report = new HtmlReport("Deployment", Collections.singletonList(item));
        assertThrows(IllegalArgumentException.class, () -> renderer.render(report), description);
    }

    private static Stream<Arguments> malformedItems() {
        return Stream.of(
                arguments("null item", null),
                arguments("scalar item", "text"),
                arguments("empty tuple", List.of()),
                arguments("non-string kind", List.of(1, "Heading")),
                arguments("unknown kind", List.of("unknown", "content")),
                arguments("missing heading", List.of("heading")),
                arguments("extra text field", List.of("text", "first", "second")),
                arguments("non-string text", List.of("text", 12)),
                arguments("null text", Arrays.asList("text", null)),
                arguments("short KPI pair", List.of("kpis", List.of("Failed"))),
                arguments("long KPI pair", List.of("kpis", List.of("Failed", "0", "extra"))),
                arguments("odd flat KPI fields", List.of("kpis", "Failed", "0", "Pending")),
                arguments("non-string KPI label", List.of("kpis", List.of(1, "0"))),
                arguments("non-string KPI value", List.of("kpis", List.of("Failed", 0))),
                arguments("missing table headers", List.of("table")),
                arguments("non-array table headers", List.of("table", "Service")),
                arguments("non-string table header", List.of("table", List.of(1), List.of("web"))),
                arguments("non-array table row", List.of("table", List.of("Service"), "web")),
                arguments("short table row", List.of("table", List.of("Service", "Latency"), List.of("web"))),
                arguments("long table row", List.of("table", List.of("Service"), List.of("web", "010"))),
                arguments("non-string table cell", List.of("table", List.of("Latency"), List.of(10))));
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
