package com.example.bankcards.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;

/**
 * Imports the service's filter chain into a slice of Spring MVC, so a controller test meets the
 * same path rules and refusals as a client. The chain's own collaborators, the decoder and the
 * users, are the test's to provide.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(SecurityConfiguration.class)
public @interface WithSecurityChain {}
