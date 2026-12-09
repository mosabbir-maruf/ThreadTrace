package com.threadtrace.adapters.security;

import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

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
        BCryptPasswordEncoder delegate = new BCryptPasswordEncoder();
        byte[] hmacKey = new byte[32];
        new SecureRandom().nextBytes(hmacKey);
        SecretKeySpec secretKey = new SecretKeySpec(hmacKey, "HmacSHA256");
        Cache<String, Boolean> verifiedCache =
                Caffeine.newBuilder().maximumSize(2_000).expireAfterWrite(Duration.ofSeconds(15)).build();
        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                return delegate.encode(rawPassword);
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                if (rawPassword == null || encodedPassword == null) {
                    return false;
                }
                String digestKey = hmacKeyedDigest(secretKey, rawPassword, encodedPassword);
                if (Boolean.TRUE.equals(verifiedCache.getIfPresent(digestKey))) {
                    return true;
                }
                boolean matched = delegate.matches(rawPassword, encodedPassword);
                if (matched) {
                    verifiedCache.put(digestKey, Boolean.TRUE);
                }
                return matched;
            }
        };
    }

    @Bean
    UserDetailsService userDetailsService(JdbcTemplate jdbc) {
        Cache<String, CachedAccount> userCache =
                Caffeine.newBuilder().maximumSize(1_000).expireAfterWrite(Duration.ofSeconds(15)).build();
        return username -> {
            String normalized = username == null ? "" : username.toLowerCase(Locale.ROOT);
            CachedAccount account = userCache.getIfPresent(normalized);
            if (account == null) {
                account = jdbc.query(
                                """
                                select u.username,
                                       u.password_hash,
                                       u.enabled,
                                       coalesce(array_agg(distinct r.role_code) filter (where r.role_code is not null), '{}') as roles,
                                       coalesce(array_agg(distinct m.role_code) filter (where m.role_code is not null), '{}') as membership_roles
                                from app.app_users u
                                left join app.user_roles r on r.user_id=u.id
                                left join app.user_brand_memberships m on m.user_id=u.id
                                where lower(u.username)=lower(?)
                                group by u.id
                                """,
                                (rs, row) -> {
                                    List<String> authorities = new ArrayList<>(textArray(rs.getArray("roles")));
                                    List<String> memberships = textArray(rs.getArray("membership_roles"));
                                    if (!memberships.isEmpty()) {
                                        authorities.add("ROLE_BRAND");
                                        if (memberships.stream().anyMatch(role ->
                                                role.equalsIgnoreCase("FACTORY_USER")
                                                        || role.equalsIgnoreCase("ROLE_FACTORY"))) {
                                            authorities.add("ROLE_FACTORY");
                                        }
                                    }
                                    return new CachedAccount(
                                            rs.getString("username"),
                                            rs.getString("password_hash"),
                                            rs.getBoolean("enabled"),
                                            List.copyOf(authorities));
                                },
                                username)
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new UsernameNotFoundException("User not found"));
                userCache.put(normalized, account);
            }
            return User.withUsername(account.username())
                    .password(account.passwordHash())
                    .disabled(!account.enabled())
                    .authorities(account.authorities().toArray(String[]::new))
                    .build();
        };
    }

    private static List<String> textArray(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object[] values = (Object[]) array.getArray();
        List<String> items = new ArrayList<>(values.length);
        for (Object value : values) {
            if (value != null) {
                items.add(value.toString());
            }
        }
        return items;
    }

    private static String hmacKeyedDigest(
            SecretKeySpec key, CharSequence rawPassword, String encodedPassword) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update(rawPassword.toString().getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0);
            mac.update(encodedPassword.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to hash credential cache key", exception);
        }
    }

    private record CachedAccount(
            String username, String passwordHash, boolean enabled, List<String> authorities) {}
}
