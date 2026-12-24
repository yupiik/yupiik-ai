/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.yupiik.ia.agent.skillsjar;

import io.yupiik.fusion.framework.api.scope.ApplicationScoped;
import io.yupiik.ia.agent.core.wiring.HttpClientProducer.SessionCapableClient;
import io.yupiik.ia.agent.maven.MavenTransport;
import java.net.http.HttpClient;

@ApplicationScoped
public class YcaMavenTransport implements MavenTransport {
    private final SessionCapableClient client;

    /** Fusion proxy constructor; the active instance uses the injected YCA client. */
    protected YcaMavenTransport() {
        this.client = null;
    }

    public YcaMavenTransport(final SessionCapableClient client) {
        this.client = client;
    }

    @Override
    public HttpClient client() {
        return client.noRedirectTransport();
    }
}
