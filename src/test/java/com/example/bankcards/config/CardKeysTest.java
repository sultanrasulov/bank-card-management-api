package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.example.bankcards.util.AesGcmCipher;
import com.example.bankcards.util.KeyedHash;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.validation.FieldError;

@Tag("R16")
@ExtendWith(OutputCaptureExtension.class)
class CardKeysTest {

  private static final String ENCRYPTION_KEY = key(1);
  private static final String HASH_KEY = key(2);
  private static final String FORM = "32 bytes in base64url without padding, 43 characters";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SettingsConfiguration.class, CardConfiguration.class)
          .withPropertyValues("bank.time-zone=Europe/Moscow");

  @Test
  void theCipherAndTheHashAreBuiltFromTheirKeys() {
    runner
        .withPropertyValues(
            "bank.card.encryption-key=" + ENCRYPTION_KEY, "bank.card.hash-key=" + HASH_KEY)
        .run(context -> {
          byte[] stored = context.getBean(AesGcmCipher.class).encrypt("4000001234567899");

          assertThat(new AesGcmCipher(bytes(ENCRYPTION_KEY)).decrypt(stored))
              .isEqualTo("4000001234567899");
          assertThat(context.getBean(KeyedHash.class).hash("4000001234567899"))
              .isEqualTo(new KeyedHash(bytes(HASH_KEY)).hash("4000001234567899"));
        });
  }

  @ParameterizedTest
  @ValueSource(strings = {"31 bytes", "33 bytes", "padding", "plus", "slash", "non-canonical"})
  void aKeyOutOfFormStopsTheStartNamingTheExpectedForm(String defect) {
    String key = malformed(defect);

    runner
        .withPropertyValues("bank.card.encryption-key=" + key, "bank.card.hash-key=" + HASH_KEY)
        .run(context -> {
          assertThat(errors(context)).containsExactly("card.encryptionKey: must be " + FORM);
          assertThat(context.getStartupFailure()).hasMessageNotContaining(key);
        });
  }

  @Test
  void equalKeysStopTheStart() {
    runner
        .withPropertyValues(
            "bank.card.encryption-key=" + ENCRYPTION_KEY, "bank.card.hash-key=" + ENCRYPTION_KEY)
        .run(context -> {
          assertThat(errors(context))
              .containsExactly("card: the encryption key and the hash key must differ");
          assertThat(context.getStartupFailure()).hasMessageNotContaining(ENCRYPTION_KEY);
        });
  }

  @Test
  void aKeyWrittenWithPaddingIsNotASecondSpellingOfTheOther() {
    runner
        .withPropertyValues(
            "bank.card.encryption-key=" + ENCRYPTION_KEY,
            "bank.card.hash-key=" + ENCRYPTION_KEY + "=")
        .run(context ->
            assertThat(errors(context)).containsExactly("card.hashKey: must be " + FORM));
  }

  @Test
  void withoutAnyCardKeyTheRefusalNamesBothOnce() {
    runner.run(context ->
        assertThat(errors(context))
            .containsExactlyInAnyOrder(
                "card.encryptionKey: must not be null", "card.hashKey: must not be null"));
  }

  @Test
  void aMalformedFirstKeyIsNamedAloneAndTheComparisonIsSkipped() {
    runner
        .withPropertyValues("bank.card.encryption-key=short", "bank.card.hash-key=" + HASH_KEY)
        .run(context ->
            assertThat(errors(context)).containsExactly("card.encryptionKey: must be " + FORM));
  }

  @Test
  void twoInvalidKeysStopTheStartOnceWithBothNamed() {
    runner
        .withPropertyValues(
            "bank.card.encryption-key=" + malformed("31 bytes"),
            "bank.card.hash-key=" + malformed("33 bytes"))
        .run(context ->
            assertThat(errors(context))
                .containsExactlyInAnyOrder(
                    "card.encryptionKey: must be " + FORM, "card.hashKey: must be " + FORM));
  }

  @Test
  void theReportOfAFailedStartShowsNoKey(CapturedOutput output) {
    String key = malformed("non-canonical");
    SpringApplicationBuilder application =
        new SpringApplicationBuilder(SettingsConfiguration.class, CardConfiguration.class)
            .web(WebApplicationType.NONE)
            .properties(
                "bank.card.encryption-key=" + key,
                "bank.card.hash-key=" + HASH_KEY,
                "spring.main.banner-mode=off");

    assertThat(catchThrowable(() -> application.run())).isNotNull();
    // Spring Boot's report prints the rejected value on its Value line: the Secret hides it.
    assertThat(output.getAll())
        .contains("bank.card.encryptionKey", FORM, "Secret[hidden]")
        .doesNotContain(key)
        .doesNotContain(HASH_KEY);
  }

  @Test
  void theDevelopmentKeysAreValidDifferentAndAcceptedOnlyInTheDevProfile() throws IOException {
    Map<String, String> example = environmentExample();
    String encryption = example.get("BANK_CARD_ENCRYPTION_KEY");
    String hash = example.get("BANK_CARD_HASH_KEY");

    assertThat(encryption).startsWith("dev-only-");
    assertThat(hash).startsWith("dev-only-");
    runner
        .withPropertyValues(
            "spring.profiles.active=dev",
            "bank.card.encryption-key=" + encryption,
            "bank.card.hash-key=" + hash)
        .run(context -> assertThat(context).hasNotFailed());
    runner
        .withPropertyValues("bank.card.encryption-key=" + encryption, "bank.card.hash-key=" + hash)
        .run(context ->
            assertThat(context)
                .hasFailed()
                .getFailure()
                .hasMessageContainingAll("bank.card.encryption-key", "bank.card.hash-key")
                .hasMessageNotContainingAny(encryption, hash));
  }

  // Each refusal of the start as "field: message", from the binder's structured report.
  private static List<String> errors(AssertableApplicationContext context) {
    for (Throwable cause = context.getStartupFailure(); cause != null; cause = cause.getCause()) {
      if (cause instanceof BindValidationException validation) {
        return validation.getValidationErrors().getAllErrors().stream()
            .map(error ->
                (error instanceof FieldError field ? field.getField() : error.getObjectName())
                    + ": "
                    + error.getDefaultMessage())
            .toList();
      }
    }
    throw new AssertionError(
        "The start did not fail on validation: " + context.getStartupFailure());
  }

  // The committed development values, as Compose reads them.
  private static Map<String, String> environmentExample() throws IOException {
    return Files.readAllLines(Path.of(".env.example"), StandardCharsets.UTF_8).stream()
        .filter(line -> !line.isBlank() && !line.startsWith("#"))
        .map(line -> line.split("=", 2))
        .collect(Collectors.toMap(pair -> pair[0], pair -> pair[1]));
  }

  private static String malformed(String defect) {
    Function<String, String> replaceLast =
        last -> ENCRYPTION_KEY.substring(0, ENCRYPTION_KEY.length() - 1) + last;
    return switch (defect) {
      case "31 bytes" -> encode(new byte[31]);
      case "33 bytes" -> encode(new byte[33]);
      case "padding" -> ENCRYPTION_KEY + "=";
      case "plus" -> "+" + ENCRYPTION_KEY.substring(1);
      case "slash" -> "/" + ENCRYPTION_KEY.substring(1);
      // The spare bits of the last character changed: the same 32 bytes, written another way.
      case "non-canonical" ->
          replaceLast.apply(String.valueOf((char) (lastOf(ENCRYPTION_KEY) + 1)));
      default -> throw new IllegalArgumentException(defect);
    };
  }

  private static char lastOf(String text) {
    return text.charAt(text.length() - 1);
  }

  static String key(int seed) {
    byte[] key = new byte[32];
    Arrays.fill(key, (byte) seed);
    return encode(key);
  }

  private static String encode(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static byte[] bytes(String key) {
    return Base64.getUrlDecoder().decode(key);
  }
}
