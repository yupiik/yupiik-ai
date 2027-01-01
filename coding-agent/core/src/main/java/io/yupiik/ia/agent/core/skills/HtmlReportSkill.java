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

import static java.nio.charset.StandardCharsets.UTF_8;

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.fusion.framework.build.api.order.Order;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.skills.SkillLocator.SkillDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.List;

/** Supplies the packaged report skill after session, filesystem and extension skills. */
@ApplicationScoped
@Order(Integer.MAX_VALUE)
public class HtmlReportSkill implements SkillLoader {
    public static final String NAME = "do_html_report";
    private static final String RESOURCE = NAME + "/SKILL.md";

    private final FrontmatterParser parser;

    public HtmlReportSkill(final FrontmatterParser parser) {
        this.parser = parser;
    }

    @Override
    public List<SkillDescriptor> catalog(final CodingAgentConfiguration configuration, final Path workdir)
            throws IOException {
        if (!enabled(configuration)) {
            return List.of();
        }
        try (final var reader = new InputStreamReader(open(), UTF_8)) {
            return List.of(
                    new SkillDescriptor(NAME, parser.readMetadata(reader, NAME).description()));
        }
    }

    @Override
    public boolean owns(final CodingAgentConfiguration configuration, final Path workdir, final String name) {
        return NAME.equals(name) && enabled(configuration);
    }

    @Override
    public String load(
            final CodingAgentConfiguration configuration, final Path workdir, final String name, final String resource)
            throws IOException {
        if (resource != null || !owns(configuration, workdir, name)) {
            return null;
        }
        try (final var stream = open()) {
            return new String(stream.readAllBytes(), UTF_8);
        }
    }

    private boolean enabled(final CodingAgentConfiguration configuration) {
        if (configuration == null
                || configuration.skills() == null
                || !configuration.skills().enabled()
                || configuration.skills().exclusiveRoots()
                || configuration.tools() == null) {
            return false;
        }
        final var builtin = configuration.tools().builtin();
        return builtin != null && builtin.enabled() && builtin.keeps("skill") && builtin.keeps(NAME);
    }

    private InputStream open() throws IOException {
        final var stream = HtmlReportSkill.class.getResourceAsStream(RESOURCE);
        if (stream == null) {
            throw new IOException("Missing packaged " + RESOURCE);
        }
        return stream;
    }
}
