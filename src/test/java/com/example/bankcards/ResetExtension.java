package com.example.bankcards;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Returns the one context to the state a test expects after every integration test, since tests
 * share it and are never rolled back.
 */
final class ResetExtension implements AfterEachCallback {

  @Override
  public void afterEach(ExtensionContext context) {
    SpringExtension.getApplicationContext(context).getBean(MutableClock.class).reset();
  }
}
