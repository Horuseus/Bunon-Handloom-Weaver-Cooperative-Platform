package com.bunon.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The rulebook: who may open which address. Rules are checked from top to bottom, first match wins.
 * Every form we post is protected against forged requests (CSRF) automatically, because Thymeleaf's
 * th:action adds a hidden token to each form.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(rules -> rules
                        // 1. Public pages: landing, shop, QR passports, login, signup
                        .requestMatchers("/", "/shop", "/error", "/css/**", "/uploads/**", "/login", "/signup").permitAll()
                        .requestMatchers("/passport", "/passport/*", "/passport/*/qr.png").permitAll()
                        // 2. Weaver tools: weavers and cooperative members
                        .requestMatchers("/passport/*/entries", "/looms/**", "/jobs/**", "/designs/**",
                                "/price/**", "/availability/**", "/verification/**",
                                "/quote-requests/**", "/weaver-orders/**", "/weaver/orders/**", "/yield/**", "/loans/**")
                        .hasAnyRole("WEAVER", "COOPERATIVE_MEMBER")
                        // 3. Cooperative tools: cooperative members only
                        .requestMatchers("/group-buys/**", "/price-tracker/**", "/ledger/**")
                        .hasRole("COOPERATIVE_MEMBER")
                        // 4. Customer tools: domestic and international customers
                        .requestMatchers("/disputes/**", "/cart/**", "/checkout/**", "/orders/**", "/payments/**", "/custom-requests/**")
                        .hasRole("CUSTOMER")
                        // 5. Administrator pages and health check endpoints
                        .requestMatchers("/admin/**", "/health").hasRole("ADMIN")
                        // 6. Everything else (such as /dashboard and /account): any logged-in user
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/dashboard")
                        .permitAll())
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll());
        return http.build();
    }
}
