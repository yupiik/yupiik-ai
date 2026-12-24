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

import io.yupiik.fusion.framework.api.event.Emitter;
import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.memory.CanonicalKnowledgeAccess;
import io.yupiik.ia.agent.core.memory.CanonicalKnowledgeAccess.Access;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Resolves skills (SKILL.md files) from the project hierarchy (searched upwards from the
 * working directory) and from the global skill directories. Shared by the system prompt
 * builder and the skill tool.
 */
@ApplicationScoped
public class SkillLocator {
    private final List<SkillLoader> loaders;
    private final Emitter emitter;

    public SkillLocator(final List<SkillLoader> loaders) {
        this(loaders, null);
    }

    public SkillLocator(final List<SkillLoader> loaders, final Emitter emitter) {
        this.loaders = loaders;
        this.emitter = emitter;
    }

    public List<Path> skillDirectories(
            final CodingAgentConfiguration configuration,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection) {
        Objects.requireNonNull(selection, "knowledgeSelection");
        if (selection.canonicalRequired()) {
            throw new UnsupportedOperationException("Canonical skills have no filesystem directory");
        }
        return skillDirectories(configuration, workingDir);
    }

    public Path find(
            final CodingAgentConfiguration configuration,
            final String name,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection) {
        Objects.requireNonNull(selection, "knowledgeSelection");
        if (selection.canonicalRequired()) {
            throw new UnsupportedOperationException(
                    "Canonical skills have no filesystem path; load their body explicitly");
        }
        return find(configuration, name, workingDir);
    }

    public List<String> skillNames(
            final CodingAgentConfiguration configuration,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection) {
        Objects.requireNonNull(selection, "knowledgeSelection");
        return selection.canonicalRequired()
                ? canonicalCatalog(selection.access(), workingDir).stream()
                        .map(SkillDescriptor::name)
                        .toList()
                : skillNames(configuration, workingDir);
    }

    public List<Path> skillDirectories(final CodingAgentConfiguration configuration, final Path workingDir) {
        return CanonicalKnowledgeAccess.resolve(configuration) != null
                ? List.of()
                : filesystem()
                        .map(loader -> loader.skillDirectories(configuration, workingDir))
                        .orElseGet(List::of);
    }

    public List<String> skillNames(final CodingAgentConfiguration configuration, final Path workingDir) {
        final var canonical = CanonicalKnowledgeAccess.resolve(configuration);
        if (canonical != null) {
            return canonicalCatalog(canonical, workingDir).stream()
                    .map(SkillDescriptor::name)
                    .toList();
        }
        return filesystem()
                .map(loader -> loader.skillNames(configuration, workingDir))
                .orElseGet(List::of);
    }

    public Path find(final CodingAgentConfiguration configuration, final String name, final Path workingDir) {
        return CanonicalKnowledgeAccess.resolve(configuration) != null
                ? null
                : filesystem()
                        .map(loader -> loader.find(configuration, name, workingDir))
                        .orElse(null);
    }

    private Optional<DefaultSkillLoader> filesystem() {
        return loaders.stream()
                .filter(DefaultSkillLoader.class::isInstance)
                .map(DefaultSkillLoader.class::cast)
                .findFirst();
    }

    /**
     * The {@code name} and {@code description} of an available skill, read from the SKILL.md frontmatter
     * (or derived from the directory name and first meaningful line when the frontmatter is absent).
     */
    public record SkillDescriptor(String name, String description) {}

    /**
     * Enumerate every discovered skill with its {@code name} and {@code description} (frontmatter only,
     * never the full SKILL.md body). Mirrors opencode's {@code <available_skills>} discovery so the model
     * can decide which skill to load on demand via the {@code skill} tool.
     */
    public List<SkillDescriptor> availableSkills(final CodingAgentConfiguration configuration, final Path workingDir) {
        final var canonical = CanonicalKnowledgeAccess.resolve(configuration);
        if (canonical != null) {
            return canonicalCatalog(canonical, workingDir);
        }
        return filesystem()
                .map(loader -> loader.catalog(configuration, workingDir))
                .orElseGet(List::of);
    }

    /**
     * Render the discovered skills as an opencode-style {@code <available_skills>} catalog (name + description),
     * for session-specific prompt context. Returns {@code ""} when no skills are found.
     */
    /** Renders metadata only for the supplied session root; callers enforce the skills enabled setting. */
    public String availableSkillsCatalog(final CodingAgentConfiguration configuration, final Path workingDir) {
        return renderCatalog(availableSkills(configuration, workingDir));
    }

    public List<SkillDescriptor> availableSkills(
            final CodingAgentConfiguration configuration,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection) {
        Objects.requireNonNull(selection, "knowledgeSelection");
        return selection.canonicalRequired()
                ? canonicalCatalog(selection.access(), workingDir)
                : availableSkills(configuration, workingDir);
    }

    public String availableSkillsCatalog(
            final CodingAgentConfiguration configuration,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection) {
        return renderCatalog(availableSkills(configuration, workingDir, selection));
    }

    public String renderCatalog(final List<SkillDescriptor> skills) {
        if (skills.isEmpty()) {
            return "";
        }
        final var sb = new StringBuilder("<available_skills>\n");
        for (final var skill : skills) {
            sb.append("<skill><name>")
                    .append(skill.name())
                    .append("</name><description>")
                    .append(skill.description() == null ? "" : skill.description())
                    .append("</description></skill>\n");
        }
        return sb.append("</available_skills>").toString();
    }

    public String skill(
            final CodingAgentConfiguration configuration,
            final String name,
            final Path workingDir,
            final CanonicalKnowledgeAccess.Selection selection)
            throws IOException {
        final var canonical = canonical(configuration, selection);
        if (canonical != null) {
            return request(new CanonicalSkillRequest.Load(canonical, workingDir, name, null));
        }
        return load(configuration, workingDir, name, null);
    }

    public String skillResource(
            final CodingAgentConfiguration configuration,
            final String name,
            final String resource,
            final Path workdir,
            final CanonicalKnowledgeAccess.Selection selection)
            throws IOException {
        final var canonical = canonical(configuration, selection);
        if (canonical != null) {
            return request(new CanonicalSkillRequest.Load(canonical, workdir, name, resource));
        }
        return find(configuration, name, workdir) == null ? load(configuration, workdir, name, resource) : null;
    }

    private Access canonical(
            final CodingAgentConfiguration configuration, final CanonicalKnowledgeAccess.Selection selection) {
        Objects.requireNonNull(selection, "knowledgeSelection");
        return selection.canonicalRequired() ? selection.access() : CanonicalKnowledgeAccess.resolve(configuration);
    }

    private List<SkillDescriptor> canonicalCatalog(final Access access, final Path workdir) {
        return request(new CanonicalSkillRequest.Catalog(access, workdir));
    }

    private <T> T request(final CanonicalSkillRequest<T> request) {
        if (emitter != null) {
            emitter.emit(request);
        }
        return request.result();
    }

    private String load(
            final CodingAgentConfiguration configuration,
            final Path projectDir,
            final String name,
            final String resource)
            throws IOException {
        for (final var loader : loaders) {
            final var content = loader.load(configuration, projectDir, name, resource);
            if (content != null) {
                return content;
            }
        }
        return null;
    }

    public List<SkillDescriptor> catalog(
            final CodingAgentConfiguration configuration,
            final Path projectDir,
            final CanonicalKnowledgeAccess.Selection selection)
            throws IOException {
        final var canonical = canonical(configuration, selection);
        if (canonical != null) {
            return canonicalCatalog(canonical, projectDir);
        }
        final var skills = new ArrayList<SkillDescriptor>();
        final var names = new HashSet<String>();
        for (final var loader : loaders) {
            for (final var skill : loader.catalog(configuration, projectDir)) {
                if (names.add(skill.name())) {
                    skills.add(skill);
                }
            }
        }
        return skills;
    }
}
