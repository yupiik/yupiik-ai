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

import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** A source of skills outside the canonical knowledge authority. */
public interface SkillLoader {
    List<SkillLocator.SkillDescriptor> catalog(CodingAgentConfiguration configuration, Path workdir) throws IOException;

    /** Loads the skill body when {@code resource} is null; returns null if the skill is not declared. */
    String load(CodingAgentConfiguration configuration, Path workdir, String name, String resource) throws IOException;
}
