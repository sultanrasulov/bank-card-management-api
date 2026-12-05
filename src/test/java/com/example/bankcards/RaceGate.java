package com.example.bankcards;

import com.example.bankcards.repository.UserRepository;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.aopalliance.intercept.MethodInterceptor;
import org.jspecify.annotations.Nullable;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * Holds two transactions between their read and their write, so both read before either writes and
 * the guard under test meets a real race. It wraps the owner's repository; until a test arms it,
 * every call passes straight through. Arm it on a method only the use case under test calls: the
 * token check reads each caller with {@code findById}, and login reads with {@code findByUsername},
 * so a gate on either holds the requests before the use case starts, and {@link #assertRaced} would
 * pass on a race that never reached it. A barrier on the client side would align only the start of
 * two requests, and the first could commit before the second reads.
 */
public final class RaceGate implements BeanPostProcessor {

  private static final int PARTIES = 2;
  private static final Duration WAIT = Duration.ofSeconds(10);

  private final AtomicReference<@Nullable Armed> armed = new AtomicReference<>();

  /** Holds each of the next two calls of the method, after it returns, until both have returned. */
  public void arm(String method) {
    if (Arrays.stream(UserRepository.class.getMethods())
        .noneMatch(declared -> declared.getName().equals(method))) {
      throw new IllegalArgumentException("UserRepository has no method " + method);
    }
    armed.set(new Armed(method, new CountDownLatch(PARTIES)));
  }

  /** Fails unless both calls reached the gate: a race that never formed proves nothing. */
  public void assertRaced() {
    long missing = Objects.requireNonNull(armed.get(), "an armed gate").arrived().getCount();
    if (missing != 0) {
      throw new AssertionError(missing + " of " + PARTIES + " calls never reached the gate");
    }
  }

  void disarm() {
    armed.set(null);
  }

  @Override
  public Object postProcessAfterInitialization(Object bean, String name) {
    if (!(bean instanceof UserRepository)) {
      return bean;
    }
    ProxyFactory factory = new ProxyFactory();
    factory.setTarget(bean);
    factory.addInterface(UserRepository.class);
    factory.addAdvice(
        (MethodInterceptor)
            invocation -> {
              Object result = invocation.proceed();
              Armed current = armed.get();
              if (current != null && current.method().equals(invocation.getMethod().getName())) {
                current.hold();
              }
              return result;
            });
    return factory.getProxy();
  }

  private record Armed(String method, CountDownLatch arrived) {

    // A bounded wait, so a race that never forms fails the test instead of hanging it.
    void hold() throws InterruptedException {
      arrived.countDown();
      if (!arrived.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        throw new IllegalStateException("The second request never reached the gate");
      }
    }
  }
}
