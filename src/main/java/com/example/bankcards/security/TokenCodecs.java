package com.example.bankcards.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Builds the encoder and the decoder of the service's tokens from the signing key. The service both
 * issues and checks its tokens, so one HMAC key serves both and never leaves it.
 */
public final class TokenCodecs {

  static final String ISSUER = "bank-card-management-api";

  // The one failure the audit log tells apart from the others; its text is the service's own.
  static final OAuth2Error EXPIRED =
      new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "expired", null);

  private static final String HMAC_SHA256 = "HmacSHA256";

  private TokenCodecs() {}

  public static JwtEncoder encoder(byte[] signingKey) {
    return NimbusJwtEncoder.withSecretKey(secretKey(signingKey)).build();
  }

  /**
   * A decoder that accepts only HS256 with the key, then checks every claim the service writes. The
   * library's default checks are replaced, not extended, so each check is listed here.
   */
  public static JwtDecoder decoder(byte[] signingKey, Clock clock) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(secretKey(signingKey))
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
    decoder.setClaimSetConverter(withoutDerivedIssuedAt());
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            // Without a list of types, or with an empty typ allowed, a token without it would pass.
            new JwtTypeValidator("JWT"),
            new JwtIssuerValidator(ISSUER),
            new JwtClaimValidator<Instant>(JwtClaimNames.IAT, Objects::nonNull),
            new JwtClaimValidator<Object>(PasswordFingerprint.CLAIM, Objects::nonNull),
            expiry(clock)));
    return decoder;
  }

  // The process that issues a token also checks it, on one clock, so no skew is allowed. A token is
  // refused from its exp on, as RFC 7519 section 4.1.4 requires the current time to be before it,
  // while the library's validator accepts a token at its exp. Any other failed time check, a
  // missing exp or an nbf ahead, marks a token the service never issued: invalid, not expired.
  private static OAuth2TokenValidator<Jwt> expiry(Clock clock) {
    JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
    timestamps.setClock(clock);
    timestamps.setAllowEmptyExpiryClaim(false);
    return jwt -> {
      Instant expiresAt = jwt.getExpiresAt();
      if (expiresAt != null && !clock.instant().isBefore(expiresAt)) {
        return OAuth2TokenValidatorResult.failure(EXPIRED);
      }
      return timestamps.validate(jwt);
    };
  }

  // The library's converter fills a missing iat with exp minus one second, so a token without iat
  // would pass the check that iat is present and escape revocation by a password change.
  private static Converter<Map<String, Object>, Map<String, Object>> withoutDerivedIssuedAt() {
    MappedJwtClaimSetConverter defaults = MappedJwtClaimSetConverter.withDefaults(Map.of());
    return claims -> {
      Map<String, Object> mapped = defaults.convert(claims);
      if (!claims.containsKey(JwtClaimNames.IAT)) {
        mapped.remove(JwtClaimNames.IAT);
      }
      return mapped;
    };
  }

  private static SecretKey secretKey(byte[] key) {
    return new SecretKeySpec(key, HMAC_SHA256);
  }
}
