package com.example.bankcards.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

/**
 * The rule of reading JSON that no property of Spring Boot sets; every other one is in {@code
 * application.yml}.
 */
@Configuration(proxyBeanMethods = false)
class JsonConfiguration {

  // A string field takes only a JSON string. The mapper feature that refuses coercion of scalars
  // still turns a number or a boolean into text, so each shape is refused here.
  @Bean
  JsonMapperBuilderCustomizer noScalarIntoText() {
    return builder ->
        builder.withCoercionConfig(
            LogicalType.Textual,
            config ->
                config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
  }
}
