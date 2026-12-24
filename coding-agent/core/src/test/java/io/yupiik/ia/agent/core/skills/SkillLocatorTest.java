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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yupiik.fusion.testing.Fusion;
import io.yupiik.fusion.testing.FusionSupport;
import io.yupiik.ia.agent.core.configuration.CodingAgentConfiguration;
import io.yupiik.ia.agent.core.configuration.ConfigurationTestModule;
import io.yupiik.ia.agent.core.memory.CanonicalKnowledgeAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkillLocatorTest {
    private static final SkillLocator LOCATOR =
            new SkillLocator(List.of(new DefaultSkillLoader(new FrontmatterParser())));

    @Test
    void parsesBomCrLfAndQuotedFrontmatterWithoutReformattingTheBody() {
        final var body = "\r\n# Heading\r\nInstructions.\r\n";
        assertEquals(
                new FrontmatterParser.ParsedSkill("declared", "Description: quoted", body),
                new FrontmatterParser()
                        .parse(
                                "\uFEFF---\r\nname: 'declared'\r\ndescription: \"Description: quoted\"\r\n---\r\n"
                                        + body,
                                "fallback"));
    }

    @Test
    void fallsBackToTheDirectoryNameAndFirstMeaningfulLine() {
        final var body = "\n# Heading\n  First instruction.  \nAnother instruction.";
        final var expected = new FrontmatterParser.ParsedSkill("fallback", "First instruction.", body);
        assertEquals(expected, new FrontmatterParser().parse(body, "fallback"));
        assertEquals(expected, new FrontmatterParser().parse("---\nname: ''\ndescription: \n---\n" + body, "fallback"));

        final var unclosed = "---\nname: ignored\n";
        assertEquals(
                new FrontmatterParser.ParsedSkill("fallback", "---", unclosed),
                new FrontmatterParser().parse(unclosed, "fallback"));
    }

    @Nested
    @FusionSupport(modules = IsolatesNamesFilesDescriptorsAndCatalogsAcrossRoots.Module.class)
    class IsolatesNamesFilesDescriptorsAndCatalogsAcrossRoots {
        @TempDir
        static Path temp;

        public static class Module extends ConfigurationTestModule {
            public Module() {
                super(Map.of(
                        "yca.workingDir",
                        temp.resolve("first").toString(),
                        "yca.home",
                        temp.resolve("home").toString(),
                        "yca.storageHome",
                        temp.resolve("storage").toString()));
            }
        }

        @Test
        void combinesLoadersInOrder(final @Fusion CodingAgentConfiguration configuration) throws IOException {
            final var root = temp.resolve("loader-project");
            final var locator = new SkillLocator(List.of(
                    loader(Map.of("duplicate", "first")), loader(Map.of("duplicate", "second", "extra", "other"))));
            final var selection = CanonicalKnowledgeAccess.Selection.legacy();
            assertEquals(
                    List.of("duplicate", "extra"),
                    locator.catalog(configuration, root, selection).stream()
                            .map(SkillLocator.SkillDescriptor::name)
                            .toList());
            assertEquals("first", locator.skill(configuration, "duplicate", root, selection));
            assertEquals("other", locator.skill(configuration, "extra", root, selection));
        }

        @Test
        void isolatesNamesFilesDescriptorsAndCatalogsAcrossRoots(@Fusion final CodingAgentConfiguration configuration)
                throws IOException {
            final var first = temp.resolve("first");
            final var second = temp.resolve("second");
            final var firstShared = skill(first.resolve(".opencode/skills"), "shared", "First description");
            final var secondShared = skill(second.resolve(".opencode/skills"), "shared", "Second description");
            skill(first.resolve(".yca/skills"), "only-first", "First only");
            skill(second.resolve(".claude/skills"), "only-second", "Second only");
            for (final var root : List.of(first, second, first)) {
                final var isFirst = root.equals(first);
                assertEquals(isFirst ? firstShared : secondShared, LOCATOR.find(configuration, "shared", root));
                assertNull(LOCATOR.find(configuration, isFirst ? "only-second" : "only-first", root));
                final var names = LOCATOR.skillNames(configuration, root);
                assertTrue(names.containsAll(List.of("shared", isFirst ? "only-first" : "only-second")));
                assertFalse(names.contains(isFirst ? "only-second" : "only-first"));
                final var descriptors = LOCATOR.availableSkills(configuration, root);
                assertTrue(descriptors.contains(new SkillLocator.SkillDescriptor(
                        "shared", isFirst ? "First description" : "Second description")));
                final var catalog = LOCATOR.availableSkillsCatalog(configuration, root);
                assertTrue(catalog.contains(isFirst ? "First description" : "Second description"));
                assertFalse(catalog.contains(isFirst ? "Second description" : "First description"));
                assertFalse(catalog.contains("private body"));
            }
        }
    }

    @Nested
    @FusionSupport(modules = RequiresExplicitRootAndRetainsGlobalSkillDirectories.Module.class)
    class RequiresExplicitRootAndRetainsGlobalSkillDirectories {
        @TempDir
        static Path temp;

        public static class Module extends ConfigurationTestModule {
            public Module() {
                super(Map.of(
                        "yca.workingDir",
                        temp.resolve("project").toString(),
                        "yca.home",
                        temp.resolve("home").toString(),
                        "yca.storageHome",
                        temp.resolve("storage").toString()));
            }
        }

        @Test
        void requiresExplicitRootAndRetainsGlobalSkillDirectories(@Fusion final CodingAgentConfiguration configuration)
                throws IOException {
            final var root = temp.resolve("project");
            final var local = skill(root.resolve(".yca/skills"), "local", "Local description");
            final var globalDirs = List.of(
                    temp.resolve("storage/skills"),
                    temp.resolve("home/.agents/skills"),
                    temp.resolve("home/.config/opencode/skills"),
                    temp.resolve("home/.claude/skills"));
            for (var i = 0; i < globalDirs.size(); i++) {
                final var name = "global-" + i;
                final var file = skill(globalDirs.get(i), name, "Global description " + i);
                assertEquals(file, LOCATOR.find(configuration, name, configuration.resolveWorkingDir()));
                assertEquals(file, LOCATOR.find(configuration, name, temp.resolve("other")));
            }
            assertEquals(local, LOCATOR.find(configuration, "local", configuration.resolveWorkingDir()));
            assertThrows(NullPointerException.class, () -> LOCATOR.find(configuration, "local", null));
            assertThrows(NullPointerException.class, () -> LOCATOR.skillDirectories(configuration, null));
            assertThrows(NullPointerException.class, () -> LOCATOR.availableSkillsCatalog(configuration, null));
            assertThrows(
                    IllegalArgumentException.class, () -> LOCATOR.skillDirectories(configuration, Path.of("relative")));
            assertThrows(
                    IllegalArgumentException.class, () -> LOCATOR.find(configuration, "local", Path.of("relative")));
            final var directories = LOCATOR.skillDirectories(configuration, temp.resolve("other"));
            assertEquals(
                    globalDirs,
                    directories.stream().filter(globalDirs::contains).toList());
        }
    }

    @Nested
    @FusionSupport(modules = PreservesAncestorFirstAndDirectoryAndGlobalPrecedence.Module.class)
    class PreservesAncestorFirstAndDirectoryAndGlobalPrecedence {
        @TempDir
        static Path temp;

        public static class Module extends ConfigurationTestModule {
            public Module() {
                super(Map.of(
                        "yca.workingDir",
                        temp.resolve("unrelated").toString(),
                        "yca.home",
                        temp.resolve("home").toString(),
                        "yca.storageHome",
                        temp.resolve("storage").toString()));
            }
        }

        @Test
        void preservesAncestorFirstAndDirectoryAndGlobalPrecedence(@Fusion final CodingAgentConfiguration configuration)
                throws IOException {
            final var ancestor = temp.resolve("ancestor");
            final var nested = ancestor.resolve("nested");
            skill(ancestor.resolve(".opencode/skills"), "duplicate", "Ancestor opencode");
            skill(ancestor.resolve(".claude/skills"), "duplicate", "Ancestor claude");
            final var winner = skill(nested.resolve(".yca/skills"), "duplicate", "Nested YCA");
            skill(nested.resolve(".agents/skills"), "agents", "Project Agents");
            skill(temp.resolve("home/.agents/skills"), "agents", "User Agents");
            skill(ancestor.resolve(".opencode/skills"), "agents", "Compatibility");
            skill(nested.resolve(".opencode/skills"), "duplicate", "Nested opencode");
            skill(temp.resolve("storage/skills"), "duplicate", "Global duplicate");
            assertEquals(winner, LOCATOR.find(configuration, "duplicate", nested));
            assertEquals(
                    List.of(
                            new SkillLocator.SkillDescriptor("duplicate", "Nested YCA"),
                            new SkillLocator.SkillDescriptor("agents", "Project Agents")),
                    LOCATOR.availableSkills(configuration, nested));
            final var actual = LOCATOR.skillDirectories(configuration, nested.resolve("../nested"));
            assertEquals(
                    List.of(
                            ancestor.resolve(".yca/skills"),
                            nested.resolve(".yca/skills"),
                            temp.resolve("storage/skills"),
                            ancestor.resolve(".agents/skills"),
                            nested.resolve(".agents/skills"),
                            temp.resolve("home/.agents/skills"),
                            ancestor.resolve(".opencode/skills"),
                            ancestor.resolve(".claude/skills")),
                    actual.stream()
                            .filter(path -> path.startsWith(ancestor)
                                            && !path.startsWith(nested.resolve(".opencode"))
                                            && !path.startsWith(nested.resolve(".claude"))
                                    || path.equals(temp.resolve("storage/skills"))
                                    || path.equals(temp.resolve("home/.agents/skills")))
                            .toList());
        }
    }

    private static SkillLoader loader(final Map<String, String> skills) {
        return new SkillLoader() {
            @Override
            public List<SkillLocator.SkillDescriptor> catalog(
                    final CodingAgentConfiguration configuration, final Path projectDir) {
                return skills.entrySet().stream()
                        .map(entry -> new SkillLocator.SkillDescriptor(entry.getKey(), entry.getValue()))
                        .toList();
            }

            @Override
            public String load(
                    final CodingAgentConfiguration configuration,
                    final Path projectDir,
                    final String name,
                    final String resource) {
                return skills.get(name);
            }
        };
    }

    private static Path skill(final Path directory, final String name, final String description) throws IOException {
        final var file = directory.resolve(name).resolve("SKILL.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "---\nname: " + name + "\ndescription: " + description + "\n---\nprivate body");
        return file;
    }
}
