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
    // Owned by the turn, not the registry. Only a skill batch can introduce new loads.
    private final Map<Integer, Message> evidence = new HashMap<>();
    private Set<String> active = Set.of();

    void refresh(final List<Message> messages, final JsonMapper mapper) {
        evidence.clear();
        active = Set.copyOf(loads(messages, mapper, evidence).values());
    }

    private boolean intact(final List<Message> messages) {
        for (final var entry : evidence.entrySet()) {
            if (entry.getKey() >= messages.size() || messages.get(entry.getKey()) != entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    Set<String> retained(final List<Message> history, final List<Message> outbound, final JsonMapper mapper) {
        if (active.isEmpty() || (intact(history) && (history == outbound || intact(outbound)))) {
            return active;
        }
        // A projection may be temporary. Never discard the original loads on its behalf.
        final var visible = loads(history, mapper, null);
        if (!visible.isEmpty() && history != outbound) {
            visible.entrySet().retainAll(loads(outbound, mapper, null).entrySet());
        }
        return new HashSet<>(visible.values());
    }

    private static Map<String, String> loads(
            final List<Message> history, final JsonMapper mapper, final Map<Integer, Message> evidence) {
        final var pending = new HashMap<String, String>();
        final var active = new HashMap<String, String>();
        int batch = 0;
        for (int i = 0; i < history.size(); i++) {
            final var message = history.get(i);
            if (!"tool".equals(message.role())) {
                batch = i;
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
            if (evidence != null) {
                for (int j = batch; j <= i; j++) {
                    evidence.put(j, history.get(j));
                }
            }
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
