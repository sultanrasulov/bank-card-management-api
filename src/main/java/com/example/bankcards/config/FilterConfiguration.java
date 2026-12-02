package com.example.bankcards.config;

import com.example.bankcards.security.RequestIdFilter;
import com.example.bankcards.security.RequestSizeFilter;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Places the filters of the HTTP boundary before every other filter, Spring Security's chain
 * included, so they see every request, error pages too, before anything can refuse it.
 */
@Configuration(proxyBeanMethods = false)
class FilterConfiguration {

  @Bean
  FilterRegistrationBean<RequestIdFilter> requestIdFilterRegistration() {
    FilterRegistrationBean<RequestIdFilter> registration =
        new FilterRegistrationBean<>(new RequestIdFilter());
    // First of all, so its id and its line cover whatever any later filter does.
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
    registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
    return registration;
  }

  @Bean
  FilterRegistrationBean<RequestSizeFilter> requestSizeFilterRegistration() {
    FilterRegistrationBean<RequestSizeFilter> registration =
        new FilterRegistrationBean<>(new RequestSizeFilter());
    // Right after the request id, so a refusal carries it, and before authentication, so an
    // oversized body is refused before anything else is done for it.
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
    // An error page reads no body, and a once-per-request filter skips it anyway.
    registration.setDispatcherTypes(DispatcherType.REQUEST);
    return registration;
  }
}
