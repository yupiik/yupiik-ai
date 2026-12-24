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
package io.yupiik.ia.agent.skillsjar;

import io.yupiik.fusion.framework.api.scope.DefaultScoped;
import io.yupiik.fusion.json.JsonMapper;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.skills.SkillLoader;
import io.yupiik.ia.agent.core.skills.SkillLocator;
import io.yupiik.ia.agent.maven.MavenResolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Project declarations, with lazy resolution on first use. */
@DefaultScoped
public class ProjectSkillJars implements SkillLoader {
    private static final int MAX_MANIFEST = 64 * 1024;
    private static final Pattern NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    private final JsonMapper mapper;
    private final MavenResolver resolver;
    private final SkillJar archive;
    private final SkillsJarConfiguration configuration;

    public ProjectSkillJars(
            final JsonMapper mapper,
            final MavenResolver resolver,
            final SkillJar archive,
            final SkillsJarConfiguration configuration) {
        this.mapper = mapper;
        this.archive = archive;
        this.configuration = configuration;
        this.resolver = resolver;
    }

    @Override
    public List<SkillLocator.SkillDescriptor> catalog(
            final CodingAgentConfiguration agentConfiguration, final Path workdir) throws IOException {
        final var skills = new ArrayList<SkillLocator.SkillDescriptor>();
        for (final var entry : declarations(agentConfiguration, workdir).entrySet()) {
            final var selection = entry.getValue();
            try {
                final var skill = archive.read(resolver.local(selection.gav()), selection.entry());
                skills.add(new SkillLocator.SkillDescriptor(entry.getKey(), skill.description()));
            } catch (final IOException | IllegalArgumentException e) {
                skills.add(new SkillLocator.SkillDescriptor(
                        entry.getKey(), "Unavailable: " + selection.gav() + "; resolved on first use."));
            }
        }
        return skills;
    }

    @Override
    public String load(
            final CodingAgentConfiguration agentConfiguration,
            final Path workdir,
            final String name,
            final String resource)
            throws IOException {
        final var selection = declarations(agentConfiguration, workdir).get(name);
        if (selection == null) {
            return null;
        }
        final Path jar;
        try {
            jar = resolver.resolve(selection.gav());
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("SkillsJar resolution interrupted", e);
        }
        return resource == null
                ? archive.read(jar, selection.entry()).body()
                : archive.resource(jar, selection.entry(), resource);
    }

    public int sync(final CodingAgentConfiguration agentConfiguration, final Path workdir)
            throws IOException, InterruptedException {
        final var selections = declarations(agentConfiguration, workdir);
        for (final var selection : selections.values()) {
            archive.read(resolver.resolve(selection.gav()), selection.entry());
        }
        return selections.size();
    }

    private Map<String, Entry> declarations(final CodingAgentConfiguration agentConfiguration, final Path workdir)
            throws IOException {
        if (!configuration.enabled()
                || (agentConfiguration.skills() != null
                        && agentConfiguration.skills().exclusiveRoots())) {
            return Map.of();
        }
        final var manifest = workdir.resolve(".yca/skills-jars.json");
        if (Files.notExists(manifest)) {
            return Map.of();
        }
        try (final var input = Files.newInputStream(manifest)) {
            final var bytes = input.readNBytes(MAX_MANIFEST + 1);
            if (bytes.length > MAX_MANIFEST) {
                throw new IOException("SkillsJars manifest exceeds " + MAX_MANIFEST + " bytes: " + manifest);
            }
            final var root = mapper.fromString(Object.class, new String(bytes, StandardCharsets.UTF_8));
            if (!(root instanceof Map<?, ?> fields)
                    || !(fields.get("skills") instanceof List<?> skills)
                    || skills.size() > 128) {
                throw new IOException("Expected a skills array with at most 128 entries: " + manifest);
            }
            final var entries = new LinkedHashMap<String, Entry>();
            for (final var skill : skills) {
                if (!(skill instanceof Map<?, ?> row)
                        || !(row.get("name") instanceof String name)
                        || name.length() > 64
                        || !NAME_PATTERN.matcher(name).matches()
                        || !(row.get("gav") instanceof String gav)
                        || gav.isBlank()) {
                    throw new IOException("Expected name and gav for every skill: " + manifest);
                }
                final String entry;
                if (!row.containsKey("entry")) {
                    entry = "META-INF/skills/" + name + "/SKILL.md";
                } else if (row.get("entry") instanceof String override && !override.isBlank()) {
                    entry = override;
                } else {
                    throw new IOException("Expected a nonblank entry override for skill '" + name + "': " + manifest);
                }
                if (entries.putIfAbsent(name, new Entry(gav, entry)) != null) {
                    throw new IOException("Duplicate SkillsJar name '" + name + "': " + manifest);
                }
            }
            return entries;
        } catch (final IllegalArgumentException e) {
            throw new IOException("Invalid SkillsJars manifest: " + manifest, e);
        }
    }

    private record Entry(String gav, String entry) {}
}
