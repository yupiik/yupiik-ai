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

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import java.util.regex.Pattern;

/** Parses the metadata and body of skill Markdown. */
@ApplicationScoped
public class FrontmatterParser {
    private static final Pattern FRONTMATTER_DELIMITER = Pattern.compile("(?:\\A|(?<=\\n))---(?:\\r?\\n|\\z)");

    /** The parsed metadata and Markdown body, without the frontmatter or a leading BOM. */
    public record ParsedSkill(String name, String description, String body) {}

    /** Parses single-line frontmatter fields, leaving the Markdown body's whitespace and line endings intact. */
    public ParsedSkill parse(final String raw, final String fallbackName) {
        var content = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
        var name = fallbackName;
        var description = "";
        final var delimiter = FRONTMATTER_DELIMITER.matcher(content);
        if (delimiter.lookingAt()) {
            final var start = delimiter.end();
            if (delimiter.find()) {
                final var front = content.substring(start, delimiter.start());
                for (final var line : front.lines().toList()) {
                    if (line.startsWith("name:") && line.length() > "name:".length()) {
                        final var candidate = frontmatterValue(line.substring("name:".length()));
                        if (!candidate.isEmpty()) {
                            name = candidate;
                        }
                    } else if (line.startsWith("description:") && line.length() > "description:".length()) {
                        description = frontmatterValue(line.substring("description:".length()));
                    }
                }
                content = content.substring(delimiter.end());
            }
        }
        if (description.isEmpty()) {
            description = firstMeaningfulLine(content);
        }
        return new ParsedSkill(name, description, content);
    }

    private static String frontmatterValue(final String raw) {
        final var value = raw.strip();
        if (value.length() >= 2) {
            final var quote = value.charAt(0);
            if ((quote == '\'' || quote == '"') && value.charAt(value.length() - 1) == quote) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static String firstMeaningfulLine(final String content) {
        for (final var line : content.lines().toList()) {
            final var stripped = line.strip();
            if (!stripped.isEmpty() && !stripped.startsWith("#")) {
                return stripped;
            }
        }
        return content.strip();
    }
}
