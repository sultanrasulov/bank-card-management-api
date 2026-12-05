package com.example.bankcards.controller;

import com.example.bankcards.dto.LoginRequest;
import com.example.bankcards.dto.TokenResponse;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Username;
import com.example.bankcards.security.AccessToken;
import com.example.bankcards.security.Login;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Logging in: the one public operation of the API. */
@RestController
@RequestMapping("/api/v1/auth")
public final class AuthController {

  private final Login login;

  public AuthController(Login login) {
    this.login = login;
  }

  /** Issues an access token for a username and a password. */
  @Operation(
      summary = "Log in",
      description =
          "Issues an access token for a username and a password. A wrong password, an unknown"
              + " username and a suspended user get one answer. Requirements: R4.")
  @SecurityRequirements
  @PostMapping("/login")
  public TokenResponse logIn(
      @Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
    // The socket's address: a forwarded header is not trusted.
    AccessToken token =
        login.logIn(
            new Username(request.username()),
            new Password(request.password()),
            servletRequest.getRemoteAddr());
    return TokenResponse.bearer(token.value(), token.expiresIn().toSeconds());
  }
}
