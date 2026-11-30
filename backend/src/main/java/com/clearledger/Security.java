package com.clearledger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
@EnableMethodSecurity
class Security {
  @Bean
  org.springframework.security.crypto.password.PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService users(@Value("${clearledger.demo-enabled}") boolean demo) {
    if (!demo)
      throw new IllegalStateException(
          "This release supports local fictional demo identities only. Configure a real identity"
              + " provider before public hosting.");
    var encoder = new BCryptPasswordEncoder();
    return new org.springframework.security.provisioning.InMemoryUserDetailsManager(
        User.withUsername("alex")
            .password(encoder.encode("ClearDemo!2026"))
            .roles("ANALYST")
            .build(),
        User.withUsername("morgan")
            .password(encoder.encode("ClearDemo!2026"))
            .roles("SUPERVISOR")
            .build(),
        User.withUsername("jordan")
            .password(encoder.encode("ClearDemo!2026"))
            .roles("SUPERVISOR")
            .build(),
        User.withUsername("casey")
            .password(encoder.encode("ClearDemo!2026"))
            .roles("AUDITOR")
            .build());
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http.authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/api/csrf",
                        "/actuator/health",
                        "/",
                        "/index.html",
                        "/*.js",
                        "/*.css",
                        "/*.ico",
                        "/*.svg",
                        "/assets/**")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .csrf(c -> c.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
        .formLogin(
            f ->
                f.loginProcessingUrl("/api/login")
                    .successHandler((req, res, auth) -> res.setStatus(204))
                    .failureHandler(
                        (req, res, e) -> res.sendError(401, "Invalid demo credentials")))
        .logout(
            l ->
                l.logoutUrl("/api/logout")
                    .logoutSuccessHandler((req, res, a) -> res.setStatus(204)))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint((req, res, ex) -> res.sendError(401))
                    .accessDeniedHandler((req, res, ex) -> res.sendError(403)))
        .headers(
            h ->
                h.contentSecurityPolicy(
                    c ->
                        c.policyDirectives(
                            "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'"
                                + " data:; object-src 'none'; frame-ancestors 'none'; base-uri"
                                + " 'self'")))
        .build();
  }
}
