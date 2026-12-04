package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.StreamConstraintsException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each rule of reading a request body is set explicitly, and each has its own test on the mapper
 * the service configures.
 */
@Tag("R15")
class JsonReadSettingsTest {

  private static final int MAX_STRING = 1024;
  private static final int MAX_NESTING = 10;

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
          .withUserConfiguration(JsonConfiguration.class);

  record Named(String name) {}

  // Its text form differs from its name, so a test tells which of the two is read.
  enum Colour {
    RED;

    @Override
    public String toString() {
      return "red";
    }
  }

  record Painted(Colour colour) {}

  record Counted(int count) {}

  @Test
  void anUnknownPropertyFails() {
    refused(mapper -> mapper.readValue("{\"name\":\"anna\",\"role\":\"ADMIN\"}", Named.class));
  }

  @Test
  void aNumberIsNotReadAsAString() {
    refused(mapper -> mapper.readValue("{\"name\":12345}", Named.class));
  }

  @Test
  void aBooleanIsNotReadAsAString() {
    refused(mapper -> mapper.readValue("{\"name\":true}", Named.class));
  }

  @Test
  void aPropertyNamedTwiceFails() {
    refused(mapper -> mapper.readValue("{\"name\":\"anna\",\"name\":\"boris\"}", Named.class));
  }

  @Test
  void contentAfterTheValueFails() {
    refused(mapper -> mapper.readValue("{\"name\":\"anna\"}}{", Named.class));
  }

  @Test
  void anEnumIsReadByItsName() {
    withMapper(mapper -> {
      assertThat(mapper.readValue("{\"colour\":\"RED\"}", Painted.class).colour())
          .isEqualTo(Colour.RED);
      assertThatExceptionOfType(JacksonException.class)
          .isThrownBy(() -> mapper.readValue("{\"colour\":\"red\"}", Painted.class));
    });
  }

  @Test
  void anEnumNameMatchesOnlyInItsCase() {
    refused(mapper -> mapper.readValue("{\"colour\":\"Red\"}", Painted.class));
  }

  // A number would pick a constant by its position: the first role for 0.
  @Test
  void aNumberIsNotReadAsAnEnum() {
    refused(mapper -> mapper.readValue("{\"colour\":0}", Painted.class));
  }

  @Test
  void aFractionIsNotReadAsAWholeNumber() {
    refused(mapper -> mapper.readValue("{\"count\":1.9}", Counted.class));
  }

  @Test
  void aStringOfAtMostOneKilobyteIsRead() {
    withMapper(mapper -> {
      assertThat(mapper.readValue(named(MAX_STRING), Named.class).name()).hasSize(MAX_STRING);
      assertThatExceptionOfType(StreamConstraintsException.class)
          .isThrownBy(() -> mapper.readValue(named(MAX_STRING + 1), Named.class));
    });
  }

  @Test
  void tenLevelsOfNestingAreRead() {
    withMapper(mapper -> {
      assertThat(mapper.readTree(nested(MAX_NESTING)).isArray()).isTrue();
      assertThatExceptionOfType(StreamConstraintsException.class)
          .isThrownBy(() -> mapper.readTree(nested(MAX_NESTING + 1)));
    });
  }

  private void refused(Consumer<JsonMapper> read) {
    withMapper(mapper ->
        assertThatExceptionOfType(JacksonException.class).isThrownBy(() -> read.accept(mapper)));
  }

  private void withMapper(Consumer<JsonMapper> test) {
    runner.run(context -> test.accept(context.getBean(JsonMapper.class)));
  }

  private static String named(int length) {
    return "{\"name\":\"" + "a".repeat(length) + "\"}";
  }

  private static String nested(int depth) {
    return "[".repeat(depth) + "]".repeat(depth);
  }
}
