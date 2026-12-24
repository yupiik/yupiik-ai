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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yupiik.fusion.framework.api.ConfiguringContainer;
import io.yupiik.fusion.framework.api.container.bean.ProvidedInstanceBean;
import io.yupiik.fusion.framework.api.main.ArgsConfigSource;
import io.yupiik.fusion.framework.api.scope.DefaultScoped;
import io.yupiik.fusion.json.internal.JsonMapperImpl;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.skills.FrontmatterParser;
import io.yupiik.ia.agent.maven.MavenConfiguration;
import io.yupiik.ia.agent.maven.MavenResolver;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectSkillJarsTest {
    @TempDir
    Path project;

    @Test
    void usesConventionalEntryUnlessExplicitlyOverridden() throws Exception {
        final var repository = project.resolve("repository");
        final var artifact = repository.resolve("example/skills/1/skills-1.jar");
        Files.createDirectories(artifact.getParent());
        try (final var jar = new JarOutputStream(Files.newOutputStream(artifact))) {
            for (final var entry : Map.of(
                            "META-INF/skills/review/SKILL.md", "Conventional instructions",
                            "custom/SKILL.md", "Custom instructions")
                    .entrySet()) {
                jar.putNextEntry(new JarEntry(entry.getKey()));
                jar.write(entry.getValue().getBytes(UTF_8));
                jar.closeEntry();
            }
        }
        final var manifest = project.resolve(".yca/skills-jars.json");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, """
                {"skills":[
                  {"name":"review","gav":"example:skills:1"},
                  {"name":"other","gav":"example:skills:1","entry":"custom/SKILL.md"}
                ]}
                """);
        final var settings = new SkillsJarConfiguration(SkillsJarConfiguration.DEFAULT_MAX_ENTRY_BYTES);
        try (final var mapper = new JsonMapperImpl(List.of(), ignored -> Optional.empty());
                final var http = HttpClient.newHttpClient();
                final var container = ConfiguringContainer.of()
                        .register(new ProvidedInstanceBean<>(
                                DefaultScoped.class,
                                ArgsConfigSource.class,
                                () -> new ArgsConfigSource(List.of("--yca.storageHome", project.toString()))))
                        .start();
                final var configuration = container.lookup(CodingAgentConfiguration.class)) {
            final var loader = new ProjectSkillJars(
                    mapper,
                    new MavenResolver(new MavenConfiguration(repository.toString(), List.of()), http),
                    new SkillJar(settings, new FrontmatterParser()),
                    settings);
            assertEquals("Conventional instructions", loader.load(configuration.instance(), project, "review", null));
            assertEquals("Custom instructions", loader.load(configuration.instance(), project, "other", null));
            assertEquals(2, loader.sync(configuration.instance(), project));

            Files.writeString(manifest, """
                    {"skills":[{"name":"review","gav":"example:skills:1","entry":""}]}
                    """);
            assertThrows(IOException.class, () -> loader.sync(configuration.instance(), project));
        }
    }
}
