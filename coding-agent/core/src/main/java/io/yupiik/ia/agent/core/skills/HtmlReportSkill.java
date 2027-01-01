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
import io.yupiik.fusion.framework.build.api.event.OnEvent;
import io.yupiik.fusion.framework.build.api.order.Order;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Supplies the built-in report instructions on demand, without contributing to the catalog. */
@ApplicationScoped
public class HtmlReportSkill {
    // Let session-specific skill owners answer first, including authoritative absence.
    public void load(@OnEvent @Order(Integer.MAX_VALUE) final SkillLoadEvent event) {
        if (!"html-report".equals(event.name()) || event.vetoed() || event.answered()) {
            return;
        }
        event.respond(event.resource() == null ? readBody() : null);
    }

    private String readBody() {
        try (final var stream = HtmlReportSkill.class.getResourceAsStream("html-report/SKILL.md")) {
            if (stream == null) {
                throw new IOException("Missing packaged html-report/SKILL.md");
            }
            return new String(stream.readAllBytes(), UTF_8);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
