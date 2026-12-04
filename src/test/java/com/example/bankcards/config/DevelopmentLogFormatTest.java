package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/** A developer at a terminal reads an event's fields and the request's context on its line. */
@ExtendWith(OutputCaptureExtension.class)
class DevelopmentLogFormatTest {

  @Test
  void aDevLineShowsTheContextAndTheEventsFields(CapturedOutput output) {
    ConfigurableApplicationContext context =
        new SpringApplicationBuilder(Empty.class)
            .web(WebApplicationType.NONE)
            .profiles("dev")
            .properties("spring.main.banner-mode=off")
            .run();
    try {
      MDC.put("http.request.id", "the-request");
      MDC.put("client.address", "192.0.2.1");
      MDC.put("user.id", "the-user");
      try {
        LoggerFactory.getLogger("audit")
            .atInfo()
            .addKeyValue("event.action", "token.refused")
            .addKeyValue("event.reason", "expired")
            .log("Refused a token");
        LoggerFactory.getLogger("audit").info("A line without fields");
      } finally {
        MDC.clear();
      }
    } finally {
      context.close();
    }

    assertThat(output.getOut().lines().filter(line -> line.contains("Refused a token")))
        .singleElement()
        .asString()
        .doesNotStartWith("{")
        .contains("[the-request 192.0.2.1 the-user event.action=\"token.refused\"")
        .contains("event.reason=\"expired\"]");
    assertThat(output.getOut().lines().filter(line -> line.contains("A line without fields")))
        .singleElement()
        .asString()
        .contains("[the-request 192.0.2.1 the-user]");
  }

  @Configuration(proxyBeanMethods = false)
  static class Empty {}
}
