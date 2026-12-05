package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.example.bankcards.Tokens;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.UserId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

@Tag("R4")
class TokenCodecsTest {

  private static final byte[] KEY = filled(32, 7);
  private static final Instant ISSUED = Instant.parse("2026-12-04T10:00:00Z");
  private static final String SUBJECT = UUID.randomUUID().toString();
  private static final PasswordHash HASH = new PasswordHash("{bcrypt}$2a$12$hash-of-a-password");

  private final PasswordFingerprint fingerprints = new PasswordFingerprint(KEY);
  private final TokenIssuer issuer =
      new TokenIssuer(
          TokenCodecs.encoder(KEY), new TokenSettings(Duration.ofMinutes(30)), fingerprints);

  @Test
  void anIssuedTokenNamesItsUserAndLivesForItsLifetime() {
    UserId user = new UserId(UUID.randomUUID());

    AccessToken token = issuer.issue(user, HASH, ISSUED.plusMillis(700));

    assertThat(token.expiresIn()).isEqualTo(Duration.ofMinutes(30));
    Jwt jwt = decoderAt(ISSUED.plusSeconds(1799)).decode(token.value());
    assertThat(jwt.getHeaders()).containsEntry("alg", "HS256").containsEntry("typ", "JWT");
    assertThat(jwt.getClaims()).containsOnlyKeys("iss", "sub", "iat", "exp", "pfp");
    assertThat(jwt.getSubject()).isEqualTo(user.value().toString());
    assertThat(jwt.getClaimAsString("iss")).isEqualTo(Tokens.ISSUER);
    assertThat(jwt.getIssuedAt()).isEqualTo(ISSUED);
    assertThat(jwt.getExpiresAt()).isEqualTo(ISSUED.plusSeconds(1800));
    assertThat(jwt.getClaimAsString("pfp")).isEqualTo(fingerprints.of(HASH));
  }

  // A token is refused from the moment of its expiry on, and there is no clock skew.
  @Test
  void aTokenAtItsExpiryIsRefusedAsExpired() {
    String token = issuer.issue(new UserId(UUID.randomUUID()), HASH, ISSUED).value();

    assertThat(refusalAt(ISSUED.plusSeconds(1800), token)).isEqualTo(TokenRefusal.EXPIRED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"PT0.999S", "PT30M0.001S"})
  void aLifetimeOutsideOneSecondToThirtyMinutesIsRefused(String ttl) {
    Duration lifetime = Duration.parse(ttl);

    assertThatIllegalArgumentException().isThrownBy(() -> new TokenSettings(lifetime));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "alg none",
        "another algorithm",
        "another key",
        "another typ",
        "no typ",
        "another issuer",
        "no iat",
        "no exp",
        "no pfp",
        "nbf ahead",
        "not a token"
      })
  void aTokenChangedInOneWayIsRefusedAsInvalid(String change) {
    assertThat(refusalAt(ISSUED, forged(change))).isEqualTo(TokenRefusal.INVALID);
  }

  // An expired token that is wrong in another way too is no expired token of the service's.
  @Test
  void anExpiredTokenWithAnotherIssuerIsRefusedAsInvalid() {
    String token = signed(KEY, MacAlgorithm.HS256, header -> {}, claims -> claims.issuer("x"));

    assertThat(refusalAt(ISSUED.plusSeconds(3600), token)).isEqualTo(TokenRefusal.INVALID);
  }

  private static String forged(String change) {
    Consumer<JwsHeader.Builder> noHeaderChange = header -> {};
    Consumer<JwtClaimsSet.Builder> noClaimChange = claims -> {};
    return switch (change) {
      case "alg none" -> Tokens.unsigned(SUBJECT, ISSUED);
      case "another algorithm" ->
          signed(filled(48, 7), MacAlgorithm.HS384, noHeaderChange, noClaimChange);
      case "another key" ->
          signed(filled(32, 8), MacAlgorithm.HS256, noHeaderChange, noClaimChange);
      case "another typ" ->
          signed(KEY, MacAlgorithm.HS256, header -> header.type("at+jwt"), noClaimChange);
      case "no typ" ->
          signed(
              KEY,
              MacAlgorithm.HS256,
              header -> header.headers(h -> h.remove("typ")),
              noClaimChange);
      case "another issuer" ->
          signed(KEY, MacAlgorithm.HS256, noHeaderChange, claims -> claims.issuer("someone-else"));
      case "no iat" ->
          signed(
              KEY,
              MacAlgorithm.HS256,
              noHeaderChange,
              claims -> claims.claims(c -> c.remove("iat")));
      case "no exp" ->
          signed(
              KEY,
              MacAlgorithm.HS256,
              noHeaderChange,
              claims -> claims.claims(c -> c.remove("exp")));
      case "no pfp" ->
          signed(
              KEY,
              MacAlgorithm.HS256,
              noHeaderChange,
              claims -> claims.claims(c -> c.remove("pfp")));
      case "nbf ahead" ->
          signed(
              KEY,
              MacAlgorithm.HS256,
              noHeaderChange,
              claims -> claims.notBefore(ISSUED.plusSeconds(60)));
      case "not a token" -> "not.a.token";
      default -> throw new IllegalArgumentException(change);
    };
  }

  private static String signed(
      byte[] key,
      MacAlgorithm algorithm,
      Consumer<JwsHeader.Builder> header,
      Consumer<JwtClaimsSet.Builder> claims) {
    return Tokens.signed(key, algorithm, SUBJECT, ISSUED, header, claims);
  }

  private static TokenRefusal refusalAt(Instant now, String token) {
    Throwable failure = catchThrowable(() -> decoderAt(now).decode(token));
    assertThat(failure).isInstanceOf(JwtException.class);
    return TokenRefusal.of(failure);
  }

  private static JwtDecoder decoderAt(Instant now) {
    return TokenCodecs.decoder(KEY, Clock.fixed(now, ZoneOffset.UTC));
  }

  private static byte[] filled(int length, int value) {
    byte[] bytes = new byte[length];
    Arrays.fill(bytes, (byte) value);
    return bytes;
  }
}
