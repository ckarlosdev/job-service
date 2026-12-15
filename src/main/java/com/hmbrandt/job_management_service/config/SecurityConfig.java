package com.hmbrandt.job_management_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.List;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${application.security.jwt.secret-key}")
    private String secretKey;

    // Endpoints de solo lectura accesibles sin JWT (solo GET, ruta exacta).
    // POST/PATCH/PUT/DELETE sobre las mismas rutas siguen requiriendo autenticación.
    private static final RequestMatcher PUBLIC_GET_ENDPOINTS = new OrRequestMatcher(
            antMatcher(HttpMethod.GET, "/api/v2/job-management/schedules"),
            antMatcher(HttpMethod.GET, "/api/v2/job-management/absences"),
            antMatcher(HttpMethod.GET, "/api/v2/job-management/published-days")
    );

    // -------------------------------------------------------------
    // PERFIL LOCAL / DEV: Desactiva la autenticación para todo
    // -------------------------------------------------------------
    @Bean
    @Profile({"dev", "local"}) // Solo se activa si el perfil activo es "dev" o "local"
    public SecurityFilterChain devSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().permitAll() // Permite TODO sin autenticar
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        return http.build();
    }

    // -------------------------------------------------------------
    // PERFIL PRODUCCIÓN: Tu configuración real con JWT
    // -------------------------------------------------------------
    @Bean
    @Profile("!dev & !local") // Se activa cuando NO estamos en dev ni local
    public SecurityFilterChain productionSecurityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_GET_ENDPOINTS).permitAll()
                        .requestMatchers(
                                "/v3/api-docs/**",
                                "/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/webjars/**",
                                "/error/**",
                                "/.well-known/**",
                                "/uploads/signatures/**"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(rs -> rs
                        .bearerTokenResolver(publicAwareBearerTokenResolver())
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                );

        return http.build();
    }

    // En los endpoints públicos se ignora el header Authorization: así un token
    // vencido o inválido no provoca 401 en una ruta que no requiere autenticación.
    private static BearerTokenResolver publicAwareBearerTokenResolver() {
        DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
        return request -> PUBLIC_GET_ENDPOINTS.matches(request) ? null : delegate.resolve(request);
    }

    @Bean
    public WebSecurityCustomizer webSecurityCustomizer() {
        // Le dice a Spring Security: "Ni te metas con estas rutas, déjalas pasar libremente sin filtros"
        return (web) -> web.ignoring().requestMatchers(
                "/uploads/signatures/**",
                "/favicon.ico"
        );
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of(
                "https://oleo-soft.com",
                "https://ckarlosdev.github.io",
                "https://hm-brandt.github.io", // GitHub Pages de HM-Brandt (el navegador envía el Origin en minúsculas)
                "http://localhost:5173"
        ));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin"));
        // Permite que el frontend lea el nombre de archivo de las descargas (reportes PDF).
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        // Decodifica Base64
        byte[] keyBytes = java.util.Base64.getDecoder().decode(secretKey);
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
//        SecretKey key = new SecretKeySpec(secretKey.getBytes(), "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(key).build();
    }
}
