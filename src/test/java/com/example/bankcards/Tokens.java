package com.example.bankcards;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.function.Consumer;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Tokens the service would never issue, each changed in one way from a valid one, so a test shows
 * that exactly that change is refused.
 */
public final class Tokens {

  /** The issuer the service writes and expects. */
  public static final String ISSUER = "bank-card-management-api";

  // A fingerprint of no password: a token that carries it is refused as revoked, once every other
  // check has passed.
  private static final String FINGERPRINT = "AAAAAAAAAAAAAAAAAAAAAA";

  private Tokens() {}

  /**
   * A token signed with the key and algorithm given, its header and claims those of a valid token
   * for the subject issued at the instant, then changed by the two customizers.
   */
  public static String signed(
      byte[] key,
      MacAlgorithm algorithm,
      String subject,
      Instant issuedAt,
      Consumer<JwsHeader.Builder> header,
      Consumer<JwtClaimsSet.Builder> claims) {
    JwsHeader.Builder headerBuilder = JwsHeader.with(algorithm).type("JWT");
    header.accept(headerBuilder);
    JwtClaimsSet.Builder claimsBuilder =
        JwtClaimsSet.builder()
            .issuer(ISSUER)
            .subject(subject)
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plusSeconds(1800))
            .claim("pfp", FINGERPRINT);
    claims.accept(claimsBuilder);
    NimbusJwtEncoder encoder =
        NimbusJwtEncoder.withSecretKey(
                new SecretKeySpec(key, "Hmac" + algorithm.getName().substring(2)))
            .algorithm(algorithm)
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(headerBuilder.build(), claimsBuilder.build()))
        .getTokenValue();
  }

  /** A valid token's claims for the subject, with {@code alg: none} and no signature. */
  public static String unsigned(String subject, Instant issuedAt) {
    String header = "{\"alg\":\"none\",\"typ\":\"JWT\"}";
    String claims =
        "{\"iss\":\"%s\",\"sub\":\"%s\",\"iat\":%d,\"exp\":%d,\"pfp\":\"%s\"}"
            .formatted(
                ISSUER,
                subject,
                issuedAt.getEpochSecond(),
                issuedAt.getEpochSecond() + 1800,
                FINGERPRINT);
    return encode(header) + "." + encode(claims) + ".";
  }

  /** The bytes of a key as the settings hold it. */
  public static byte[] keyBytes(String key) {
    return Base64.getUrlDecoder().decode(key);
  }

  private static String encode(String json) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(json.getBytes(StandardCharsets.UTF_8));
  }
}
