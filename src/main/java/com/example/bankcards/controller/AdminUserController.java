package com.example.bankcards.controller;

import com.example.bankcards.dto.PageMapper;
import com.example.bankcards.dto.PageResponse;
import com.example.bankcards.dto.RegisterUserRequest;
import com.example.bankcards.dto.UserListRequest;
import com.example.bankcards.dto.UserMapper;
import com.example.bankcards.dto.UserResponse;
import com.example.bankcards.dto.ValidIdentifier;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import com.example.bankcards.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
}
