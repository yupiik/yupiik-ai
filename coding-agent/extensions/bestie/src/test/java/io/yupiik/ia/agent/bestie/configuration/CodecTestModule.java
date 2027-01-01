/*
 * Copyright (c) 2026 - Yupiik SAS - https://yupiik.io/
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.yupiik.ia.agent.bestie.configuration;

import io.yupiik.fusion.framework.api.RuntimeContainer;
import io.yupiik.fusion.framework.api.container.FusionBean;
import io.yupiik.fusion.framework.api.container.FusionModule;
import io.yupiik.fusion.framework.api.container.Types.ParameterizedTypeImpl;
import io.yupiik.fusion.framework.api.container.bean.DelegatingBean;
import io.yupiik.fusion.json.serialization.JsonCodec;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.function.BiFunction;

/** Fusion 1.3.1 sorts codecs by type name on every mapper bootstrap. Keep beans and mappers fixture-local. */
public class CodecTestModule implements FusionModule {
    public static boolean isCodec(final FusionBean<?> bean) {
        return bean.type() instanceof ParameterizedType type && type.getRawType() == JsonCodec.class;
    }

    @Override
    public BiFunction<RuntimeContainer, FusionBean<?>, FusionBean<?>> beanMapper() {
        return (runtime, bean) -> {
            if (bean.type() instanceof ParameterizedTypeImpl type && type.getRawType() == JsonCodec.class) {
                return named(bean, type);
            }
            return bean;
        };
    }

    private static <T> FusionBean<T> named(final FusionBean<T> bean, final ParameterizedTypeImpl type) {
        final var named = new ParameterizedTypeImpl(type.getRawType(), type.getActualTypeArguments()) {
            private final String name = type.getTypeName();

            @Override
            public String getTypeName() {
                return name;
            }
        };
        return new DelegatingBean<>(bean) {
            @Override
            public Type type() {
                return named;
            }
        };
    }
}
