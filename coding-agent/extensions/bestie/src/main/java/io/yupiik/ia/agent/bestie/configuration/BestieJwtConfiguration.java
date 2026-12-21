/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.yupiik.ia.agent.bestie.configuration;

import static io.yupiik.ia.agent.bestie.configuration.BestieConfigurationDocument.object;

import io.yupiik.fusion.framework.build.api.configuration.Property;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;

/** Global policy shared by all Bestie web listeners. */
public record BestieJwtConfiguration(
        String issuer,
        Algorithm algorithm,
        Duration accessLifetime,
        Duration refreshLifetime,
        boolean stateless,
        String privateKeyFile) {
    private static final String PATH = "bestie.jwt";
    private static final String DEFAULT_ISSUER = "bestie";
    private static final Algorithm DEFAULT_ALGORITHM = Algorithm.RS256;
    public static final Duration DEFAULT_ACCESS_LIFETIME = Duration.ofHours(1);
    private static final Duration DEFAULT_REFRESH_LIFETIME = Duration.ofDays(7);

    public enum Algorithm {
        @Property(documentation = "RSA with SHA-256 (default).")
        RS256,
        @Property(documentation = "RSA with SHA-384.")
        RS384,
        @Property(documentation = "RSA with SHA-512.")
        RS512
    }

    public BestieJwtConfiguration() {
        this(DEFAULT_ISSUER, DEFAULT_ALGORITHM, DEFAULT_ACCESS_LIFETIME, DEFAULT_REFRESH_LIFETIME);
    }

    public BestieJwtConfiguration(
            final String issuer,
            final Algorithm algorithm,
            final Duration accessLifetime,
            final Duration refreshLifetime) {
        this(issuer, algorithm, accessLifetime, refreshLifetime, true, "");
    }

    public BestieJwtConfiguration {
        if (issuer == null
                || issuer.isEmpty()
                || issuer.codePoints()
                        .anyMatch(c ->
                                Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c))) {
            throw new IllegalArgumentException(PATH + ".issuer must be nonempty and contain no whitespace or controls");
        }
        if (algorithm == null) {
            throw invalidAlgorithm();
        }
        requireLifetime("accessLifetime", accessLifetime);
        requireLifetime("refreshLifetime", refreshLifetime);
        requirePrivateKeyFile(privateKeyFile);
    }

    /** Reads the {@code bestie} section of the trusted configuration document. */
    public static BestieJwtConfiguration from(final Map<String, Object> bestie) {
        if (!bestie.containsKey("jwt")) {
            return new BestieJwtConfiguration();
        }
        if (!(bestie.get("jwt") instanceof Map<?, ?> value)
                || !Set.of("issuer", "algorithm", "accessLifetime", "refreshLifetime", "stateless", "privateKeyFile")
                        .containsAll(value.keySet())) {
            throw new IllegalArgumentException(PATH + " must be an object with supported settings");
        }
        final var jwt = object(value);
        final Algorithm algorithm;
        try {
            algorithm = Algorithm.valueOf(string(jwt, "algorithm", DEFAULT_ALGORITHM.name()));
        } catch (final IllegalArgumentException invalid) {
            throw invalidAlgorithm();
        }
        return new BestieJwtConfiguration(
                string(jwt, "issuer", DEFAULT_ISSUER),
                algorithm,
                duration(jwt, "accessLifetime", DEFAULT_ACCESS_LIFETIME),
                duration(jwt, "refreshLifetime", DEFAULT_REFRESH_LIFETIME),
                stateless(jwt),
                string(jwt, "privateKeyFile", ""));
    }

    private static boolean stateless(final Map<String, Object> jwt) {
        if (jwt.getOrDefault("stateless", true) instanceof Boolean value) {
            return value;
        }
        throw new IllegalArgumentException(PATH + ".stateless must be a boolean");
    }

    private static void requirePrivateKeyFile(final String path) {
        try {
            if (path != null && (path.isEmpty() || Path.of(path).isAbsolute())) {
                return;
            }
        } catch (final InvalidPathException invalid) {
            // Do not echo the configured value in diagnostics.
        }
        throw new IllegalArgumentException(PATH + ".privateKeyFile must be empty or an absolute path");
    }

    private static String string(final Map<String, Object> jwt, final String key, final String defaultValue) {
        if (jwt.getOrDefault(key, defaultValue) instanceof String value) {
            return value;
        }
        throw new IllegalArgumentException(PATH + '.' + key + " must be a string");
    }

    private static Duration duration(final Map<String, Object> jwt, final String key, final Duration defaultValue) {
        if (!jwt.containsKey(key)) {
            return defaultValue;
        }
        try {
            return Duration.parse(string(jwt, key, ""));
        } catch (final DateTimeParseException invalid) {
            throw new IllegalArgumentException(PATH + '.' + key + " must be an ISO-8601 duration");
        }
    }

    private static void requireLifetime(final String key, final Duration duration) {
        // JWT expiry uses epoch seconds; fractional durations would be silently rounded. Bound the
        // magnitude to the duration range representable in milliseconds, well inside the Instant range.
        if (duration == null
                || duration.getSeconds() <= 0
                || duration.getNano() != 0
                || duration.getSeconds() > Long.MAX_VALUE / 1_000) {
            throw new IllegalArgumentException(
                    PATH + '.' + key + " must be a positive, in-range whole-second duration");
        }
    }

    private static IllegalArgumentException invalidAlgorithm() {
        return new IllegalArgumentException(PATH + ".algorithm must be RS256, RS384, or RS512");
    }
}
