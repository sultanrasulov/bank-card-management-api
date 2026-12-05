package com.example.bankcards.security;

import com.example.bankcards.entity.User;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Imports the service's filter chain into a slice of Spring MVC, so a controller test meets the
 * same path rules and refusals as a client. The chain's own collaborators, the decoder and the
 * users, are the test's to provide; the fingerprint of a password is the real one, under a fixed
 * key, so a decoded token passes revocation only with the fingerprint of its user's hash.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({SecurityConfiguration.class, WithSecurityChain.Fingerprints.class})
public @interface WithSecurityChain {

  /** The fingerprints of the slice's chain. */
  @TestConfiguration(proxyBeanMethods = false)
  final class Fingerprints {

    private static final PasswordFingerprint FINGERPRINTS = new PasswordFingerprint(new byte[32]);

    /** The claim a token issued to the user now carries. */
    public static String of(User user) {
      return FINGERPRINTS.of(user.passwordHash());
    }

    @Bean
    PasswordFingerprint passwordFingerprint() {
      return FINGERPRINTS;
    }
  }
}
