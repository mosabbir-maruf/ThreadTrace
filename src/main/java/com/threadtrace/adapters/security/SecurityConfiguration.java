package com.threadtrace.adapters.security;

import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain publicPassportSecurity(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(
                        "/",
                        "/docs",
                        "/docs/**",
                        "/evidence",
                        "/evidence/**",
                        "/go/**",
                        "/p/**",
                        "/css/**",
                        "/favicon.svg",
                        "/favicon.ico",
                        "/actuator/health/**")
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .sessionManagement(session -> session.sessionCreationPolicy(STATELESS))
                .requestCache(cache -> cache.disable())
                .securityContext(context -> context.requireExplicitSave(true))
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(
                        "/api/**",
                        "/actuator/info",
                        "/actuator/metrics/**",
                        "/actuator/prometheus",
                        "/v3/api-docs/**",
                        "/swagger-ui.html",
                        "/swagger-ui/**")
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/actuator/info",
                                "/actuator/metrics/**",
                                "/actuator/prometheus",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .sessionManagement(session -> session.sessionCreationPolicy(STATELESS))
                .requestCache(cache -> cache.disable())
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> {})
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain portalSecurity(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/login", "/logout")
                        .permitAll()
                        .requestMatchers("/brand/**")
                        .hasAnyRole("BRAND", "AUDITOR")
                        .requestMatchers("/factory/**")
                        .hasAnyRole("FACTORY", "BRAND", "AUDITOR")
                        .requestMatchers("/auditor/**")
                        .hasRole("AUDITOR")
                        .anyRequest()
                        .denyAll())
                .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/brand/lots", true).permitAll())
                .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout").permitAll())
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(JdbcTemplate jdbc) {
        return username -> {
            var user = jdbc.query(
                            """
                            select username, password_hash, enabled
                            from app.app_users where lower(username)=lower(?)
                            """,
                            (rs, row) -> new Object[] {
                                rs.getString("username"), rs.getString("password_hash"), rs.getBoolean("enabled")
                            },
                            username)
                    .stream()
                    .findFirst()
                    .orElseThrow(() -> new org.springframework.security.core.userdetails.UsernameNotFoundException(
                            "User not found"));
            var authorities = new java.util.ArrayList<String>(jdbc.queryForList(
                    """
                    select r.role_code from app.user_roles r
                    join app.app_users u on u.id=r.user_id
                    where lower(u.username)=lower(?)
                    """,
                    String.class,
                    username));
            var membershipRoles = jdbc.queryForList(
                    """
                    select distinct m.role_code from app.user_brand_memberships m
                    join app.app_users u on u.id=m.user_id
                    where lower(u.username)=lower(?)
                    """,
                    String.class,
                    username);
            if (!membershipRoles.isEmpty()) {
                authorities.add("ROLE_BRAND");
                if (membershipRoles.stream().anyMatch(role -> role.equalsIgnoreCase("FACTORY_USER")
                        || role.equalsIgnoreCase("ROLE_FACTORY"))) {
                    authorities.add("ROLE_FACTORY");
                }
            }
            return User.withUsername((String) user[0])
                    .password((String) user[1])
                    .disabled(!(Boolean) user[2])
                    .authorities(authorities.toArray(String[]::new))
                    .build();
        };
    }
}
