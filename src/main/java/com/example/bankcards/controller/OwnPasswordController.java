package com.example.bankcards.controller;

import com.example.bankcards.dto.ChangePasswordRequest;
import com.example.bankcards.entity.Password;
import com.example.bankcards.security.AttemptThrottle;
import com.example.bankcards.security.CurrentUser;
import com.example.bankcards.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own password, which every user, admin or cardholder, changes here. */
@RestController
@RequestMapping("/api/v1/me/password")
public final class OwnPasswordController {

  private final UserService users;
  private final AttemptThrottle throttle;

  public OwnPasswordController(UserService users, AttemptThrottle throttle) {
    this.users = users;
    this.throttle = throttle;
  }

  /** Changes the caller's own password. */
  @Operation(
      summary = "Change one's own password",
      description =
          "Changes the caller's own password, given the current one. Every token issued before"
              + " stops working, the caller's included, so the caller logs in again. Every attempt"
              + " counts toward the limit from one address, a success included. Requirements: R4.")
  @ApiResponse(responseCode = "204", description = "The password is changed")
  @PutMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void changeOwnPassword(
      @Valid @RequestBody ChangePasswordRequest request,
      @AuthenticationPrincipal CurrentUser caller,
      HttpServletRequest servletRequest) {
    // After validation, so a body that breaks a rule costs no attempt; the socket's address, since
    // a forwarded header is not trusted.
    throttle.reservePasswordChange(caller.id(), servletRequest.getRemoteAddr());
    users.changeOwnPassword(
        caller.id(), new Password(request.currentPassword()), new Password(request.newPassword()));
  }
}
