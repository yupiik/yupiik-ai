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
    @Test
    void registersAsAnEditToolWithRequiredArguments(@Fusion final ToolRegistry registry, @TempDir final Path root) {
        final var tool = registry.tool("do_html_report");
        assertNotNull(tool);
        assertEquals(ToolCategory.EDIT, tool.category());
        assertFalse(tool.readonly());
        assertEquals("Write an HTML report from Markdown.", tool.description(root));
        assertTrue(tool.loadedBySkill());
        final var schema = tool.schema();
        assertEquals("object", schema.get("type"));
        assertEquals(List.of("path", "content"), schema.get("required"));
        assertEquals(
                Map.of(
                        "path", Map.of("type", "string"),
                        "content",
                                Map.of(
                                        "type", "string",
                                        "description", "Report content in Markdown with Markdoc widgets.")),
                schema.get("properties"));
    }

    @Test
    void defaultsMissingTitle(@Fusion final HtmlReportTool tool, @TempDir final Path root) throws IOException {
        final var result = tool.execute(
                Map.of("path", "report.html", "content", "Content"),
                ToolContext.empty(root, new DisabledSandbox(root)));
        assertTrue(result.success(), result.output());
        final var html = Files.readString(root.resolve("report.html"));
        assertTrue(html.contains("<title>Report</title>"));
        assertTrue(html.contains("<h1>Report</h1>"));
    }

    @Test
    void rejectsMissingOrNonStringContent(@Fusion final HtmlReportTool tool, @TempDir final Path root) {
        final var context = ToolContext.empty(root, new DisabledSandbox(root));
        final var path = "nested/report.html";
        for (final var args :
                List.of(Map.<String, Object>of("path", path), Map.<String, Object>of("path", path, "content", 42))) {
            final var result = tool.execute(args, context);
            assertTrue(result.error(), result.output());
            assertTrue(result.output().contains("content"), result.output());
            assertTrue(result.fileMutations().isEmpty());
            assertFalse(Files.exists(root.resolve("nested")));
        }
    }

    @Test
    void writesRenderedHtmlUnderTheSessionRootWithMutationMetadata(
            @Fusion final HtmlReportTool tool, @Fusion final HtmlReportRenderer renderer, @TempDir final Path root)
            throws IOException {
        final var context = ToolContext.empty(root, new DisabledSandbox(root));
        final var content = """
                # Deployment status

                Check service latency.

                {% kpis %}
                Checks passed:success | 42
                {% /kpis %}
                """;
        final var target = root.resolve("reports/deployment.HTML");
        final var result = tool.execute(Map.of("path", "reports/deployment.HTML", "content", content), context);

        assertTrue(result.success(), result.output());
        final var html = Files.readString(target);
        assertEquals(renderer.render(new HtmlReport(content)), html);
        assertTrue(html.contains("<title>Deployment status</title>"), html);
        assertTrue(html.contains("Checks passed"), html);
        assertFalse(html.contains("{% kpis %}"), html);
        final var mutation = result.fileMutations().getFirst();
        assertEquals(FileMutation.Kind.CREATE, mutation.kind());
        assertEquals(target, mutation.path());
    }

    @Test
    void malformedWidgetsLeaveAnExistingReportUntouched(@Fusion final HtmlReportTool tool, @TempDir final Path root)
            throws IOException {
        final var target = Files.writeString(root.resolve("report.html"), "previous report");
        final var context = ToolContext.empty(root, new DisabledSandbox(root));
        for (final var content : List.of(
                "{% kpis %}\nChecks passed:success | 42\n{% /table %}",
                "{% kpis %}\nChecks passed:success\n{% /kpis %}")) {
            final var result = tool.execute(Map.of("path", "report.html", "content", content), context);

            assertTrue(result.error(), result.output());
            assertTrue(result.fileMutations().isEmpty());
            assertEquals("previous report", Files.readString(target));
        }
    }

    @Test
    void rejectsNonHtmlDestination(@Fusion final HtmlReportTool tool, @TempDir final Path root) {
        final var result = tool.execute(
                Map.of("path", "nested/report.txt", "content", "Content"),
                ToolContext.empty(root, new DisabledSandbox(root)));

        assertTrue(result.error(), result.output());
        assertTrue(result.output().contains(".html"), result.output());
        assertFalse(Files.exists(root.resolve("nested")));
    }
}
