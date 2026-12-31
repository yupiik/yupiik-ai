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
package io.yupiik.ia.agent.core.tools.builtin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yupiik.fusion.testing.Fusion;
import io.yupiik.fusion.testing.FusionSupport;
import io.yupiik.ia.agent.core.configuration.ConfigurationTestModule;
import io.yupiik.ia.agent.core.sandbox.DisabledSandbox;
import io.yupiik.ia.agent.core.tools.FileMutation;
import io.yupiik.ia.agent.core.tools.ToolCategory;
import io.yupiik.ia.agent.core.tools.ToolContext;
import io.yupiik.ia.agent.core.tools.ToolRegistry;
import io.yupiik.ia.agent.report.HtmlReport;
import io.yupiik.ia.agent.report.HtmlReportRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@FusionSupport(modules = ConfigurationTestModule.class)
class HtmlReportToolTest {
    private static final String ITEMS_DESCRIPTION =
            "Ordered items: [\"heading\",title], [\"text\",paragraph], [\"kpis\",[label,value],...], "
                    + "[\"table\",[headers...],[row...],...]. Repeat items as needed.";

    @Test
    void registersAsAnEditToolWithRequiredArguments(@Fusion final ToolRegistry registry, @TempDir final Path root) {
        final var tool = registry.tool("do_html_report");
        assertNotNull(tool);
        assertEquals(ToolCategory.EDIT, tool.category());
        assertFalse(tool.readonly());
        assertEquals(ITEMS_DESCRIPTION, tool.description(root));
        final var schema = tool.schema();
        assertEquals(List.of("path", "items"), schema.get("required"));
        final var props = (Map<?, ?>) schema.get("properties");
        assertEquals("string", ((Map<?, ?>) props.get("path")).get("type"));
        assertEquals("string", ((Map<?, ?>) props.get("title")).get("type"));
        final var items = (Map<?, ?>) props.get("items");
        assertEquals("array", items.get("type"));
        assertEquals("array", ((Map<?, ?>) items.get("items")).get("type"));
    }

    @Test
    void defaultsMissingTitle(@Fusion final HtmlReportTool tool, @TempDir final Path root) throws IOException {
        final var result = tool.execute(
                Map.of("path", "report.html", "items", List.of(List.of("text", "Content"))),
                ToolContext.empty(root, new DisabledSandbox(root)));
        assertTrue(result.success(), result.output());
        final var html = Files.readString(root.resolve("report.html"));
        assertTrue(html.contains("<title>Report</title>"));
        assertTrue(html.contains("<h1>Report</h1>"));
    }

    @Test
    void rejectsNonStringTitle(@Fusion final HtmlReportTool tool, @TempDir final Path root) {
        final var result = tool.execute(
                Map.of("path", "report.html", "title", 42, "items", List.of(List.of("text", "Content"))),
                ToolContext.empty(root, new DisabledSandbox(root)));
        assertTrue(result.error(), result.output());
        assertFalse(Files.exists(root.resolve("report.html")));
    }

    @Test
    void writesRenderedHtmlUnderTheSessionRootWithMutationMetadata(
            @Fusion final HtmlReportTool tool, @Fusion final HtmlReportRenderer renderer, @TempDir final Path root)
            throws IOException {
        final var context = ToolContext.empty(root, new DisabledSandbox(root));
        final var title = "Deployment <status>";
        final List<Object> items = List.of(
                List.of("heading", "Test"),
                List.of("text", "Check service latency."),
                List.of("kpis", List.of("Failed", "0")),
                List.of("table", List.of("Service"), List.of("api")),
                List.of("heading", "Prod"));
        final var target = root.resolve("reports/deployment.HTML");
        final var result =
                tool.execute(Map.of("path", "reports/deployment.HTML", "title", title, "items", items), context);

        assertTrue(result.success(), result.output());
        assertEquals(renderer.render(new HtmlReport(title, items)), Files.readString(target));
        final var mutation = result.fileMutations().getFirst();
        assertEquals(FileMutation.Kind.CREATE, mutation.kind());
        assertEquals(target, mutation.path());
    }

    @Test
    void invalidItemsLeaveAnExistingReportUntouched(@Fusion final HtmlReportTool tool, @TempDir final Path root)
            throws IOException {
        final var target = Files.writeString(root.resolve("report.html"), "previous report");
        final var result = tool.execute(
                Map.of("path", "report.html", "title", "Report", "items", List.of(List.of("unknown", "content"))),
                ToolContext.empty(root, new DisabledSandbox(root)));

        assertTrue(result.error(), result.output());
        assertTrue(result.fileMutations().isEmpty());
        assertEquals("previous report", Files.readString(target));
    }

    @Test
    void rejectsNonHtmlDestination(@Fusion final HtmlReportTool tool, @TempDir final Path root) {
        final var result = tool.execute(
                Map.of("path", "nested/report.txt", "title", "Report", "items", List.of(List.of("text", "Content"))),
                ToolContext.empty(root, new DisabledSandbox(root)));

        assertTrue(result.error(), result.output());
        assertTrue(result.output().contains(".html"), result.output());
        assertFalse(Files.exists(root.resolve("nested")));
    }
}
