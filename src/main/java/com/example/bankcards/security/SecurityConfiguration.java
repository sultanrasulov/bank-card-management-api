package com.example.bankcards.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The filter chain: the public paths are listed, everything else is denied. Every refusal, the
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
  private static final String HEALTH = "/actuator/health";

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http, @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver)
      throws Exception {
    return http.authorizeHttpRequests(requests ->
            requests
                // An error page keeps the status of the fault it renders.
                .dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(HttpMethod.GET, HEALTH)
                .permitAll()
                .requestMatchers(HttpMethod.GET, DOCUMENTATION)
                .permitAll()
                .anyRequest()
                .denyAll())
        .exceptionHandling(handling ->
            handling
                .authenticationEntryPoint((request, response, exception) ->
                    handOver(resolver, request, response, exception))
                .accessDeniedHandler((request, response, exception) ->
                    handOver(resolver, request, response, exception)))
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
