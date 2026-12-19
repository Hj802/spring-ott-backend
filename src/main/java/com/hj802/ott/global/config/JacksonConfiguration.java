package com.hj802.ott.global.config;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

/**
 * Jackson accepts {@code 12345} or {@code true} for a String field by default. The API contract
 * treats a wrong JSON type as 400, so these coercions fail. Other strict input settings are in
 * application.yml under spring.jackson.
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfiguration {
  @Bean
  JsonMapperBuilderCustomizer rejectScalarToTextCoercion() {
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
