package com.example.bankcards.exception;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Renders the container's error page as problem+json: a fault in a filter or an error a filter
 * sends never reaches Spring MVC's advice. The status stays the one the container reports, and the
 * code follows it. The exception's message never reaches the document. It renders failures of other
 * requests and is no operation of the API, so the specification leaves it out.
 */
@Hidden
@RestController
final class ProblemErrorController implements ErrorController {

  private static final Logger log = LoggerFactory.getLogger(ProblemErrorController.class);
  private static final int SERVER_ERROR = 500;

  @RequestMapping("${server.error.path:/error}")
  ResponseEntity<Object> error(HttpServletRequest request) {
    int status =
        request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer reported
            ? reported
            : SERVER_ERROR;
    String path =
        request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI) instanceof String original
            ? original
            : request.getRequestURI();
    Throwable cause =
        request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable thrown
            ? thrown
            : null;
    ErrorCode code = ErrorCode.forStatus(status);
    Problems.log(log, code, status, cause);
    return Problems.response(code, status, path, HttpHeaders.EMPTY);
  }
}
