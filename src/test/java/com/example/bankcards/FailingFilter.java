package com.example.bankcards;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A filter of the one test context that fails on its own paths, as a filter of the service could:
 * by throwing or by sending an error. Such a fault happens outside Spring MVC, so only the
 * container's error page can answer it.
 */
public final class FailingFilter extends OncePerRequestFilter {

  public static final String PATTERN = "/test/*";
  public static final String THROWS = "/test/failing-filter";
  public static final String THROWS_AFTER_AUTHENTICATION = "/api/v1/me/failing-filter";
  public static final String SENDS_400 = "/test/send-error-400";
  public static final String SECRET = "text-of-the-exception-a-client-must-not-see";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    switch (request.getRequestURI()) {
      case THROWS, THROWS_AFTER_AUTHENTICATION -> throw new IllegalStateException(SECRET);
      case SENDS_400 -> response.sendError(HttpServletResponse.SC_BAD_REQUEST, SECRET);
      default -> chain.doFilter(request, response);
    }
  }
}
