package com.example.bankcards.config;

import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

/**
 * Refuses to start outside the {@code dev} profile while any setting still holds one of the
 * published development values, so a deployment can never run on them. It runs before any bean is
 * created, so nothing connects anywhere with such a value first.
 */
final class DevelopmentSecretGuard implements BeanFactoryPostProcessor {

  private static final String DEVELOPMENT_PROFILE = "dev";
  private static final String DEVELOPMENT_VALUE_PREFIX = "dev-only-";

  private final ConfigurableEnvironment environment;

  DevelopmentSecretGuard(ConfigurableEnvironment environment) {
    this.environment = environment;
  }

  @Override
  public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
    if (environment.matchesProfiles(DEVELOPMENT_PROFILE)) {
      return;
    }
    SortedSet<String> names = new TreeSet<>();
    for (PropertySource<?> source : environment.getPropertySources()) {
      if (source instanceof EnumerablePropertySource<?> enumerable) {
        for (String name : enumerable.getPropertyNames()) {
          if (enumerable.getProperty(name) instanceof CharSequence value
              && value.toString().startsWith(DEVELOPMENT_VALUE_PREFIX)) {
            names.add(name);
          }
        }
      }
    }
    if (!names.isEmpty()) {
      throw new IllegalStateException(
          "Development values (dev-only-…) are refused outside the dev profile; replace the"
              + " value of: "
              + String.join(", ", names));
    }
  }
}
