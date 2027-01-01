/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package io.yupiik.ia.agent.core.agent;

import io.yupiik.fusion.json.JsonMapper;
import io.yupiik.ia.agent.core.llm.Message;
import io.yupiik.ia.agent.core.skills.FrontmatterParser;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Derive activation from retained call/result pairs, never from a summary or session-global flag. */
final class SkillToolActivations {
    private SkillToolActivations() {}

    static Set<String> retained(final List<Message> history, final List<Message> outbound, final JsonMapper mapper) {
        final var evidence = loads(history, mapper);
        if (!evidence.isEmpty() && history != outbound) {
            evidence.entrySet().retainAll(loads(outbound, mapper).entrySet());
        }
        return new HashSet<>(evidence.values());
    }

    private static Map<String, String> loads(final List<Message> history, final JsonMapper mapper) {
        final var pending = new HashMap<String, String>();
        final var active = new HashMap<String, String>();
        for (final var message : history) {
            if (!"tool".equals(message.role())) {
                pending.clear();
                if ("assistant".equals(message.role()) && message.toolCalls() != null) {
                    for (final var call : message.toolCalls()) {
                        if (call != null
                                && call.id() != null
                                && !call.id().isBlank()
                                && call.function() != null
                                && "skill".equals(call.function().name())) {
                            pending.put(call.id(), primaryName(call.function().arguments(), mapper));
                        }
                    }
                }
                continue;
            }
            final var name = pending.remove(message.toolCallId());
            if (name == null
                    || (message.name() != null && !"skill".equals(message.name()))
                    || (message.others() != null
                            && Boolean.TRUE.equals(message.others().get("is_error")))
                    || !(message.content() instanceof String content)
                    || content.contains("[... output truncated (")
                    || content.contains(" chars elided ...]")
                    || content.contains("<pruned-context>")
                    || !FrontmatterParser.asTool(content)) {
                continue;
            }
            active.put(message.toolCallId(), name);
        }
        return active;
    }

    private static String primaryName(final String arguments, final JsonMapper mapper) {
        try {
            if (mapper.fromString(Object.class, arguments) instanceof Map<?, ?> args
                    && args.get("name") instanceof String name
                    && !name.isBlank()
                    && (args.get("resource") == null
                            || args.get("resource") instanceof String path && path.isBlank())) {
                return name;
            }
        } catch (final RuntimeException ignored) {
            // Malformed historical calls are not activation evidence.
        }
        return null;
    }
}
