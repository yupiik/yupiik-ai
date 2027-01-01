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
package io.yupiik.ia.agent.core.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yupiik.fusion.framework.api.ConfiguringContainer;
import io.yupiik.fusion.framework.api.RuntimeContainer;
import io.yupiik.fusion.framework.api.container.FusionListener;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.configuration.ConfigurationTestModule;
import io.yupiik.ia.agent.core.sandbox.DisabledSandbox;
import io.yupiik.ia.agent.core.tools.ToolContext;
import io.yupiik.ia.agent.core.tools.ToolResult;
import io.yupiik.ia.agent.core.tools.builtin.SkillTool;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HtmlReportSkillTest {
    private static final String NAME = "html-report";

    @TempDir
    Path workdir;

    @Test
    void loadsByNameWithoutListingTheSkill() {
        try (final var container = container(true).start();
                final var configuration = container.lookup(CodingAgentConfiguration.class);
                final var locator = container.lookup(SkillLocator.class);
                final var tool = container.lookup(SkillTool.class)) {
            assertFalse(locator.instance()
                    .skillNames(configuration.instance(), workdir)
                    .contains(NAME));
            final var context = ToolContext.empty(workdir, new DisabledSandbox(workdir));
            final var result = tool.instance().execute(Map.of("name", NAME), context);
            assertTrue(result.success(), result::output);
            assertTrue(result.output().contains("`do_html_report`"));
            assertTrue(result.output().contains("{% /pie %}"));
            assertEquals(
                    ToolResult.error("Skill resource not found: SKILL.md"),
                    tool.instance().execute(Map.of("name", NAME, "resource", "SKILL.md"), context));
            assertFalse(tool.instance()
                    .execute(Map.of("name", "other-skill"), context)
                    .success());
        }
    }

    @Test
    void respectsDisabledSkills() {
        try (final var container = container(false).start();
                final var tool = container.lookup(SkillTool.class)) {
            final var context = ToolContext.empty(workdir, new DisabledSandbox(workdir));
            assertEquals(
                    ToolResult.error("Skills are disabled."), tool.instance().execute(Map.of("name", NAME), context));
        }
    }

    @Test
    void defersToSessionPolicy() throws IOException {
        try (final var container = container(true)
                        .register(new FusionListener<SkillLoadEvent>() {
                            @Override
                            public Type eventType() {
                                return SkillLoadEvent.class;
                            }

                            @Override
                            public void onEvent(final RuntimeContainer container, final SkillLoadEvent event) {
                                switch (event.sessionId()) {
                                    case "denied" -> event.veto();
                                    case "missing" -> event.respond(null);
                                    case "owned" -> event.respond("Session-owned instructions");
                                    default -> throw new IllegalArgumentException(event.sessionId());
                                }
                            }
                        })
                        .start();
                final var configuration = container.lookup(CodingAgentConfiguration.class);
                final var locator = container.lookup(SkillLocator.class)) {
            assertNull(locator.instance().skill(configuration.instance(), NAME, workdir, "denied"));
            assertNull(locator.instance().skill(configuration.instance(), NAME, workdir, "missing"));
            assertEquals(
                    "Session-owned instructions",
                    locator.instance().skill(configuration.instance(), NAME, workdir, "owned"));
        }
    }

    private ConfiguringContainer container(final boolean enabled) {
        return ConfiguringContainer.of()
                .register(
                        new ConfigurationTestModule(Map.of(
                                "yca.workingDir", workdir.toString(),
                                "yca.home", workdir.toString(),
                                "yca.storageHome", workdir.resolve("storage").toString(),
                                "yca.skills.enabled", Boolean.toString(enabled))) {
                            @Override
                            public BiPredicate<RuntimeContainer, FusionListener<?>> listenerFilter() {
                                return (container, listener) -> listener.eventType() == SkillLoadEvent.class;
                            }
                        });
    }
}
