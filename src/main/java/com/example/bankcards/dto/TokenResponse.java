package com.example.bankcards.dto;

/**
 * An access token and how to use it.
 *
 * @param accessToken the token, sent back in the {@code Authorization} header
 * @param tokenType always {@code Bearer}
 * @param expiresIn the seconds the token stays valid
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

  private static final String BEARER = "Bearer";

  /** A bearer token valid for the seconds given. */
  public static TokenResponse bearer(String accessToken, long expiresIn) {
    return new TokenResponse(accessToken, BEARER, expiresIn);
  }

  // Spring MVC writes the value it returns at DEBUG; a token must never reach a log.
  @Override
  public String toString() {
    return "TokenResponse[hidden]";
  }
}
