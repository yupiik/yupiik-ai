/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.yupiik.ia.agent.bestie.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Only the child needs the session factory and its Fusion container. */
class TaskTransportPreflightTest {
    @ParameterizedTest
    @ValueSource(strings = {"missing", "wrong", "native-missing", "native-wrong"})
    void taskTransportPreflightDoesNotDependOnJvmRetryProperties(final String variant, @TempDir final Path root)
            throws Exception {
        final var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.addAll(List.of("-XX:TieredStopAtLevel=1", "-XX:ActiveProcessorCount=2", "-XX:+UseSerialGC"));
        if (variant.startsWith("native")) {
            command.add("-Dorg.graalvm.nativeimage.imagecode=runtime");
        }
        if (variant.endsWith("wrong")) {
            command.add("-Djdk.httpclient.disableRetryConnect=false");
            command.add("-Djdk.httpclient.enableAllMethodRetry=true");
        }
        command.add("-cp");
        command.add(System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        command.add(BestieWorkerSessionFactoryTest.TaskTransportProbe.class.getName());
        command.add(root.toString());
        final var log = root.resolve("transport-guard.log");
        final var builder =
                new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        builder.environment().remove("JDK_JAVA_OPTIONS");
        builder.environment().remove("_JAVA_OPTIONS");
        final var process = builder.start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "guard subprocess timeout");
            assertEquals(0, process.exitValue(), Files.readString(log));
        } finally {
            process.destroyForcibly();
        }
    }
}
