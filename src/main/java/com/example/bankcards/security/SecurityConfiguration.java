package com.example.bankcards.security;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.repository.UserRepository;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The filter chain: the public paths are listed, each other path admits one role, and everything
 * else is denied. A token is checked and its user read on every request. Every refusal, the
 * firewall's included, is handed to Spring MVC, so it leaves as the same problem+json as every
 * other error, with its real status.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  // Each path is listed: "/swagger-ui/**" does not match "/swagger-ui.html", nor
  // "/v3/api-docs/**" match "/v3/api-docs.yaml".
  private static final String[] DOCUMENTATION = {
    "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml"
  };

  // The paths anyone reaches. The same matcher decides that their Authorization header is never
  // read, so a stale token sent along cannot turn them into a 401.
  private static final RequestMatcher PUBLIC = publicPaths();

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
      JwtDecoder decoder,
      UserRepository users,
      PasswordFingerprint fingerprints)
      throws Exception {
    return http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers(PUBLIC)
                .permitAll()
                .requestMatchers("/api/v1/me/password")
                .authenticated()
                .requestMatchers("/api/v1/me/**")
                .hasRole(Role.USER.name())
                .requestMatchers("/api/v1/admin/**")
                .hasRole(Role.ADMIN.name())
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server ->
            server
                .bearerTokenResolver(bearerTokenResolver())
                .authenticationEntryPoint((request, response, exception) -> {
                  SecurityAudit.tokenRefused(TokenRefusal.of(exception), refusedUser(exception));
                  handOver(resolver, request, response, exception);
                })
                .jwt(jwt ->
                    jwt.decoder(decoder)
                        .jwtAuthenticationConverter(new CurrentUserConverter(users, fingerprints))))
        .addFilterAfter(new UserIdFilter(), BearerTokenAuthenticationFilter.class)
        .exceptionHandling(handling ->
            handling
                .authenticationEntryPoint((request, response, exception) ->
                    handOver(resolver, request, response, exception))
                .accessDeniedHandler(accessDenied(resolver)))
        // A token travels only in the Authorization header, which a browser never attaches by
        // itself, so there is nothing to forge across sites and no session to keep.
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // The default logout would answer /logout with a redirect for anyone, by any method once
        // CSRF protection is off.
        .logout(AbstractHttpConfigurer::disable)
        .headers(headers ->
            headers
                .contentSecurityPolicy(policy -> policy.policyDirectives("frame-ancestors 'none'"))
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER)))
        .build();
  }

  // The firewall refuses a URL before the chain runs, such as one with an encoded line break.
  @Bean
  RequestRejectedHandler requestRejectedHandler(
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
    return (request, response, exception) -> handOver(resolver, request, response, exception);
  }

  private static RequestMatcher publicPaths() {
    PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
    RequestMatcher[] documentation = new RequestMatcher[DOCUMENTATION.length];
    for (int i = 0; i < DOCUMENTATION.length; i++) {
      documentation[i] = paths.matcher(HttpMethod.GET, DOCUMENTATION[i]);
    }
    return new OrRequestMatcher(
        // An error page keeps the status of the fault it renders.
        new DispatcherTypeRequestMatcher(DispatcherType.ERROR),
        paths.matcher(HttpMethod.POST, "/api/v1/auth/login"),
        paths.matcher(HttpMethod.GET, "/actuator/health"),
        new OrRequestMatcher(documentation));
  }

  // Only the header carries a token, never a query parameter or a form field.
  private static BearerTokenResolver bearerTokenResolver() {
    DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
    return request -> PUBLIC.matches(request) ? null : header.resolve(request);
  }

  private static AccessDeniedHandler accessDenied(HandlerExceptionResolver resolver) {
    return (request, response, exception) -> {
      Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
      if (authentication != null && authentication.getPrincipal() instanceof CurrentUser caller) {
        SecurityAudit.accessDenied(request.getRequestURI(), caller.role());
      }
      handOver(resolver, request, response, exception);
    };
  }

  private static @Nullable UserId refusedUser(AuthenticationException exception) {
    return exception instanceof RefusedTokenException refused ? refused.user() : null;
  }

  private static void handOver(
      HandlerExceptionResolver resolver,
      HttpServletRequest request,
      HttpServletResponse response,
      RuntimeException exception) {
    if (resolver.resolveException(request, response, null, exception) == null) {
      throw exception;
    }
  }
}
