package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** Each behavior the API's JSON relies on is set explicitly, and each has its own test. */
class JsonWriteSettingsTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class));

  record Resource(@Nullable String decidedAt) {}

  record Moment(Instant at) {}

  // Its text form differs from its name, so a test tells which of the two is written.
  enum Colour {
    RED;

    @Override
    public String toString() {
      return "red";
    }
  }

  record Painted(Colour colour) {}

  // A class with fields, as a problem document is; record components keep their order anyway.
  static final class Declared {
    private final String zebra = "z";
    private final String apple = "a";

    public String getZebra() {
      return zebra;
    }

    public String getApple() {
      return apple;
    }
  }

  @Test
  void anAbsentValueIsWrittenAsNull() {
    runner.run(context ->
        assertThat(context.getBean(JsonMapper.class).writeValueAsString(new Resource(null)))
            .isEqualTo("{\"decidedAt\":null}"));
  }

  @Test
  void anInstantIsWrittenAsIsoText() {
    runner.run(context ->
        assertThat(
                context
                    .getBean(JsonMapper.class)
                    .writeValueAsString(new Moment(Instant.parse("2026-06-15T09:00:00.123456Z"))))
            .isEqualTo("{\"at\":\"2026-06-15T09:00:00.123456Z\"}"));
  }

  @Test
  void anEnumIsWrittenByItsName() {
    runner.run(context ->
        assertThat(context.getBean(JsonMapper.class).writeValueAsString(new Painted(Colour.RED)))
            .isEqualTo("{\"colour\":\"RED\"}"));
  }

  @Test
  void membersKeepTheOrderTheirTypeDeclares() {
    runner.run(context ->
        assertThat(context.getBean(JsonMapper.class).writeValueAsString(new Declared()))
            .isEqualTo("{\"zebra\":\"z\",\"apple\":\"a\"}"));
  }
}
