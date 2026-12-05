package com.example.bankcards.security;

import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.UserId;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/**
 * Issues the service's tokens. A token names its user and the fingerprint of the password it was
 * issued for, and nothing else: the role and the status are read from the database on every
 * request, so a change to either applies at once.
 */
public final class TokenIssuer {

  private final JwtEncoder encoder;
  private final TokenSettings settings;
  private final PasswordFingerprint fingerprints;

  public TokenIssuer(JwtEncoder encoder, TokenSettings settings, PasswordFingerprint fingerprints) {
    this.encoder = encoder;
    this.settings = settings;
    this.fingerprints = fingerprints;
  }

  /** A token for the user, issued at the use case's one moment. */
  public AccessToken issue(UserId user, PasswordHash hash, Instant now) {
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(TokenCodecs.ISSUER)
            .subject(user.value().toString())
            .issuedAt(now)
            .expiresAt(now.plus(settings.ttl()))
            .claim(PasswordFingerprint.CLAIM, fingerprints.of(hash))
            .build();
    String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new AccessToken(value, settings.ttl());
  }
}
