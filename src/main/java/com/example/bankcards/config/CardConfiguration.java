package com.example.bankcards.config;

import com.example.bankcards.util.AesGcmCipher;
import com.example.bankcards.util.KeyedHash;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The cipher and the keyed hash of card numbers, built from their validated keys. */
@Configuration(proxyBeanMethods = false)
class CardConfiguration {

  @Bean
  AesGcmCipher cardNumberCipher(BankProperties properties) {
    return new AesGcmCipher(bytes(properties.card().encryptionKey()));
  }

  @Bean
  KeyedHash cardNumberHash(BankProperties properties) {
    return new KeyedHash(bytes(properties.card().hashKey()));
  }

  // Validation has passed by the time a bean is built, so the key is there and well formed.
  private static byte[] bytes(Secret key) {
    return Objects.requireNonNull(Base64UrlKey.decode(key), "a validated key");
  }
}
