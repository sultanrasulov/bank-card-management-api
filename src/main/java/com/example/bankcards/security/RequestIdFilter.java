package com.example.bankcards.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id that ties its response, its error and its log lines together, puts the
 * id and the client address into the MDC, and writes one line per request once the response is
 * complete.
 *
 * <p>An incoming {@code X-Request-Id} is ignored: a client could put anything into it, a line break
 * or a value meant to collide with another request's lines. The client address is the socket's, as
 * forwarded headers are not trusted.
 */
public final class RequestIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Request-Id";
  public static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".requestId";

  private static final String REQUEST_ID = "http.request.id";
  private static final String CLIENT_ADDRESS = "client.address";
  private static final int SERVER_ERROR = 500;
  private static final String HEALTH = "/actuator/health";

  private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

  // The container renders an error page in a second dispatch, after the first one has cleared the
  // MDC; the filter runs again there, so the error's lines carry the same id.
  @Override
  protected boolean shouldNotFilterErrorDispatch() {
    return false;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    boolean errorDispatch = request.getDispatcherType() == DispatcherType.ERROR;
    String requestId = errorDispatch ? keptRequestId(request) : UUID.randomUUID().toString();
    request.setAttribute(ATTRIBUTE, requestId);
    response.setHeader(HEADER, requestId);
    MDC.put(REQUEST_ID, requestId);
    MDC.put(CLIENT_ADDRESS, request.getRemoteAddr());
    long start = System.nanoTime();
    boolean completed = false;
    try {
      chain.doFilter(request, response);
      completed = true;
    } finally {
      if (!errorDispatch) {
        // An exception leaving the chain becomes a 500 only after this filter has returned.
        logLine(request, completed ? response.getStatus() : SERVER_ERROR, start);
      }
      MDC.remove(REQUEST_ID);
      MDC.remove(CLIENT_ADDRESS);
    }
  }

  private static String keptRequestId(HttpServletRequest request) {
    return request.getAttribute(ATTRIBUTE) instanceof String kept
        ? kept
        : UUID.randomUUID().toString();
  }

  // The path is the raw request URI: without the query, which may hold values a log must not keep,
  // and still percent-encoded, so an encoded line break cannot split the line.
  private static void logLine(HttpServletRequest request, int status, long start) {
    long durationNanos = System.nanoTime() - start;
    // Compose asks for health every five seconds; those lines would bury the requests a reader
    // seeks.
    String path = request.getRequestURI();
    boolean health = path.equals(HEALTH) || path.startsWith(HEALTH + "/");
    log.atLevel(health ? Level.DEBUG : Level.INFO)
        .addKeyValue("http.request.method", request.getMethod())
        .addKeyValue("url.path", request.getRequestURI())
        .addKeyValue("http.response.status_code", status)
        .addKeyValue("event.duration", durationNanos)
        .log(
            "{} {} {} {} ms",
            request.getMethod(),
            request.getRequestURI(),
            status,
            TimeUnit.NANOSECONDS.toMillis(durationNanos));
  }
}
