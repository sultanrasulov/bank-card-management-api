package com.example.bankcards.config;

import com.example.bankcards.security.PasswordFingerprint;
import com.example.bankcards.security.TokenCodecs;
import com.example.bankcards.security.TokenIssuer;
import com.example.bankcards.security.TokenSettings;
import java.time.Clock;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

/** The encoder, the decoder and the issuer of tokens, built from the validated signing key. */
@Configuration(proxyBeanMethods = false)
class TokenConfiguration {

  @Bean
  JwtEncoder jwtEncoder(BankProperties properties) {
    return TokenCodecs.encoder(signingKey(properties));
  }

  @Bean
  JwtDecoder jwtDecoder(BankProperties properties, Clock clock) {
    return TokenCodecs.decoder(signingKey(properties), clock);
  }

  @Bean
  PasswordFingerprint passwordFingerprint(BankProperties properties) {
    return new PasswordFingerprint(signingKey(properties));
  }

  @Bean
  TokenIssuer tokenIssuer(
      JwtEncoder encoder, BankProperties properties, PasswordFingerprint fingerprints) {
    return new TokenIssuer(encoder, new TokenSettings(properties.token().ttl()), fingerprints);
  }

  // Validation has passed by the time a bean is built, so the key is there and well formed.
  private static byte[] signingKey(BankProperties properties) {
    return Objects.requireNonNull(
        Base64UrlKey.decode(properties.token().signingKey()), "a validated key");
  }
}
