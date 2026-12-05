package com.example.bankcards.controller;

import com.example.bankcards.dto.PageMapper;
import com.example.bankcards.dto.PageResponse;
import com.example.bankcards.dto.RegisterUserRequest;
import com.example.bankcards.dto.SetPasswordRequest;
import com.example.bankcards.dto.SetRoleRequest;
import com.example.bankcards.dto.UserListRequest;
import com.example.bankcards.dto.UserMapper;
import com.example.bankcards.dto.UserResponse;
import com.example.bankcards.dto.ValidIdentifier;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import com.example.bankcards.security.CurrentUser;
import com.example.bankcards.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The users of the bank, as an admin manages them. */
@RestController
@RequestMapping(AdminUserController.USERS)
public final class AdminUserController {

  static final String USERS = "/api/v1/admin/users";

  private final UserService users;

  public AdminUserController(UserService users) {
    this.users = users;
  }

  /** Registers a user. */
  @Operation(
      summary = "Register a user",
      description =
          "Registers an active user with a role and a first password, which the admin knows until"
              + " the user changes it. Requirements: R7.")
  @ApiResponse(
      responseCode = "201",
      description = "The registered user",
      headers =
          @Header(
              name = "Location",
              description = "The path of the registered user",
              schema = @Schema(type = "string", format = "uri-reference")))
  @PostMapping
  public ResponseEntity<UserResponse> registerUser(
      @Valid @RequestBody RegisterUserRequest request) {
    User user =
        users.register(
            new Username(request.username()), new Password(request.password()), request.role());
    // A path, not an absolute URI: an absolute one would repeat the Host header the client sent.
    return ResponseEntity.created(URI.create(USERS + "/" + user.id().value()))
        .body(UserMapper.toResponse(user));
  }

  /** A page of users. */
  @Operation(
      summary = "List users",
      description =
          "Users, filtered by role, status and the start of their name, and paged."
              + " Requirements: R7, R14.")
  @GetMapping
  public PageResponse<UserResponse> listUsers(
      @Valid @ModelAttribute @ParameterObject UserListRequest request) {
    String username = request.username();
    return PageMapper.toResponse(
        users.users(
            request.role(),
            request.status(),
            username == null ? null : new Username.Prefix(username),
            request.pageRequest()),
        UserMapper::toResponse);
  }

  /** One user. */
  @Operation(summary = "Read a user", description = "One user, by identifier. Requirements: R7.")
  @GetMapping("/{userId}")
  public UserResponse readUser(@PathVariable @ValidIdentifier UUID userId) {
    return UserMapper.toResponse(users.user(new UserId(userId)));
  }

  /** Sets a user's role. */
  @Operation(
      summary = "Set a user's role",
      description =
          "Sets the role. The role the user has is set again without any check; otherwise an admin"
              + " does not demote themselves or the last active admin, and a user who holds an open"
              + " card does not become an admin. Requirements: R7.")
  @PutMapping("/{userId}/role")
  public UserResponse setRole(
      @PathVariable @ValidIdentifier UUID userId,
      @Valid @RequestBody SetRoleRequest request,
      @AuthenticationPrincipal CurrentUser caller) {
    return UserMapper.toResponse(users.changeRole(caller.id(), new UserId(userId), request.role()));
  }

  /** Sets another user's password. */
  @Operation(
      summary = "Set a user's password",
      description =
          "Sets another user's password, which ends every token issued to them before. An admin"
              + " changes their own password at /api/v1/me/password. Requirements: R7.")
  @ApiResponse(responseCode = "204", description = "The password is set")
  @PutMapping("/{userId}/password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void setPassword(
      @PathVariable @ValidIdentifier UUID userId,
      @Valid @RequestBody SetPasswordRequest request,
      @AuthenticationPrincipal CurrentUser caller) {
    users.resetPassword(caller.id(), new UserId(userId), new Password(request.password()));
  }

  /** Suspends a user. */
  @Operation(
      summary = "Suspend a user",
      description =
          "Suspends an active user, whose tokens stop working at once; their cards stay as they"
              + " are. An admin does not suspend themselves or the last active admin."
              + " Requirements: R7.")
  @PostMapping("/{userId}/suspend")
  public UserResponse suspendUser(
      @PathVariable @ValidIdentifier UUID userId, @AuthenticationPrincipal CurrentUser caller) {
    return UserMapper.toResponse(users.suspend(caller.id(), new UserId(userId)));
  }

  /** Reactivates a user. */
  @Operation(
      summary = "Reactivate a user",
      description = "Makes a suspended user active again. Requirements: R7.")
  @PostMapping("/{userId}/reactivate")
  public UserResponse reactivateUser(@PathVariable @ValidIdentifier UUID userId) {
    return UserMapper.toResponse(users.reactivate(new UserId(userId)));
  }
}
