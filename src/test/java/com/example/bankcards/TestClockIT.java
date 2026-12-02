package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;

/** The context's clock is the test clock, and every test starts at the same instant. */
@IntegrationTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestClockIT {

  @Autowired private Clock clock;

  @Test
  @Order(1)
  void theApplicationReadsTheTestClock() {
    assertThat(clock).isInstanceOf(MutableClock.class);

    ((MutableClock) clock).advance(Duration.ofDays(400));
  }

  @Test
  @Order(2)
  void theNextTestStartsAtTheStartAgain() {
    assertThat(clock.instant()).isEqualTo(MutableClock.START);
  }
}
