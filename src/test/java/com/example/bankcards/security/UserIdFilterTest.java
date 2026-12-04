package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserId;
import jakarta.servlet.FilterChain;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class UserIdFilterTest {

  private final List<@Nullable String> seen = new ArrayList<>();
  private final FilterChain chain = (request, response) -> seen.add(MDC.get("user.id"));

  @AfterEach
  void clearTheContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void theCallersIdIsInTheContextForTheRestOfTheRequestOnly() throws Exception {
    UserId id = new UserId(UUID.randomUUID());
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                new CurrentUser(id, Role.USER), null, List.of()));

    new UserIdFilter().doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

    assertThat(seen).containsExactly(id.value().toString());
    assertThat(MDC.get("user.id")).isNull();
  }

  @Test
  void anAnonymousCallerAddsNoId() throws Exception {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new AnonymousAuthenticationToken(
                "key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

    new UserIdFilter().doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

    assertThat(seen).containsExactly((String) null);
  }

  @Test
  void theIdIsRemovedWhenTheRequestFails() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                new CurrentUser(new UserId(UUID.randomUUID()), Role.ADMIN), null, List.of()));
    FilterChain failing =
        (request, response) -> {
          throw new IllegalStateException("fault");
        };

    assertThatThrownBy(() ->
            new UserIdFilter()
                .doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), failing))
        .hasMessage("fault");
    assertThat(MDC.get("user.id")).isNull();
  }
}
