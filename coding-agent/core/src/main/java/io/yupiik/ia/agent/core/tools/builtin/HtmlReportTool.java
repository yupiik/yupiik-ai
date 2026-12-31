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

import static io.yupiik.ia.agent.core.tools.Schemas.arrayOf;
import static io.yupiik.ia.agent.core.tools.Schemas.str;

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.ia.agent.core.tools.EmbeddedTool;
import io.yupiik.ia.agent.core.tools.Schemas;
import io.yupiik.ia.agent.core.tools.ToolCategory;
import io.yupiik.ia.agent.core.tools.ToolContext;
import io.yupiik.ia.agent.core.tools.ToolResult;
import io.yupiik.ia.agent.report.HtmlReport;
import io.yupiik.ia.agent.report.HtmlReportRenderer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@ApplicationScoped
public class HtmlReportTool implements EmbeddedTool {
    private static final String ITEMS_DESCRIPTION =
            "Ordered items: [\"heading\",title], [\"text\",paragraph], [\"kpis\",[label,value],...], "
                    + "[\"table\",[headers...],[row...],...]. Repeat items as needed.";

    private final HtmlReportRenderer renderer;
    private final WriteFileTool writer;

    public HtmlReportTool(final HtmlReportRenderer renderer, final WriteFileTool writer) {
        this.renderer = renderer;
        this.writer = writer;
    }

    @Override
    public String name() {
        return "do_html_report";
    }

    @Override
    public String description(final Path workdir) {
        return ITEMS_DESCRIPTION;
    }

    @Override
    public ToolCategory category() {
        return ToolCategory.EDIT;
    }

    @Override
    public Map<String, Object> schema() {
        return Schemas.object(
                Map.of(
                        "path", str("Output .html file path, absolute or relative to the working directory."),
                        "title", str("Report title."),
                        "items", arrayOf("Use strings for all values.", Map.of("type", "array", "items", Map.of()))),
                "path",
                "title",
                "items");
    }

    @Override
    public ToolResult execute(final Map<String, Object> args, final ToolContext context) {
        if (!(args.get("path") instanceof final String path) || path.isBlank()) {
            return ToolResult.error("path is required and must be a non-empty string");
        }
        if (!path.toLowerCase(Locale.ROOT).endsWith(".html")) {
            return ToolResult.error("path must end in .html");
        }
        if (!(args.get("title") instanceof final String title)) {
            return ToolResult.error("title is required and must be a string");
        }
        if (!(args.get("items") instanceof final List<?> items)) {
            return ToolResult.error("items is required and must be an array");
        }

        final String html;
        try {
            html = renderer.render(new HtmlReport(title, new ArrayList<>(items)));
        } catch (final IllegalArgumentException e) {
            return ToolResult.error(e.getMessage());
        }
        return writer.execute(Map.of("path", path, "content", html), context);
    }
}
