package com.ashenox.starter.security.config;




import com.ashenox.starter.security.jwt.JwtRequestFilter;
import com.ashenox.starter.security.error.ApiAccessDeniedHandler;
import com.ashenox.starter.security.error.ApiAuthenticationEntryPoint;
import com.ashenox.starter.security.service.DatabaseUserDetailsService;
import com.ashenox.starter.shared.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig  {


    private final DatabaseUserDetailsService userDetailsService;
    private final JwtRequestFilter jwtRequestFilter;
    private final BCryptPasswordEncoder bCryptPasswordEncoder;
    private final ApiAuthenticationEntryPoint authenticationEntryPoint;
    private final ApiAccessDeniedHandler accessDeniedHandler;
    private final AppProperties appProperties;

    //Dao Authenticador provider

    @Bean
    public DaoAuthenticationProvider daoAuthenticationProvider() {

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);

        provider.setPasswordEncoder(bCryptPasswordEncoder);

        return provider;
    }



    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(List.of("http://localhost:5173"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN", "X-Metrics-Search-Id", "X-Metrics-Occurred-At", "X-Metrics-Session"));
        configuration.setAllowCredentials(true);

        // Opcional, pero útil si después querés leer headers específicos desde el front
        configuration.setExposedHeaders(List.of("X-Request-Id", "Retry-After"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }





    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception
    {
        return config.getAuthenticationManager();
    }



    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookieCustomizer(cookie -> cookie
                .path("/")
                .sameSite("Lax")
                .secure(appProperties.getSecurity().getCookies().isSecure()));
        CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();
        csrfRequestHandler.setCsrfRequestAttributeName(null);

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(csrfRequestHandler))
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authenticationProvider(daoAuthenticationProvider())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )

                .authorizeHttpRequests(auth -> auth
                        // Auth endpoints
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/forgot-password").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/reset-password").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/reset-password/validate").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/products", "/api/public/products/{id}",
                                "/api/public/products/{id}/related", "/api/public/catalog",
                                "/api/public/offers", "/api/public/combos", "/api/public/combos/{id}").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/subscriptions").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/metrics/session", "/api/public/metrics/session/confirm",
                                "/api/public/metrics/activity", "/api/public/metrics/events").permitAll()
                        .requestMatchers("/api/public/**").denyAll()
                        .requestMatchers("/api/admin/subscriptions", "/api/admin/subscriptions/**")
                        .hasAnyRole("ADMIN", "SUPER_ADMIN")
                        .requestMatchers("/api/admin/users", "/api/admin/users/**").hasRole("SUPER_ADMIN")
                        .requestMatchers("/api/admin/**")
                        .hasAnyRole("ADMIN", "SUPER_ADMIN")

                        .requestMatchers("/api/catalog/categories", "/api/catalog/categories/**")
                        .hasAnyRole("SUPER_ADMIN", "ADMIN", "USER")
                        .requestMatchers("/api/catalog/characteristics", "/api/catalog/characteristics/**")
                        .hasAnyRole("SUPER_ADMIN", "ADMIN", "USER")
                        .requestMatchers("/api/catalog/products", "/api/catalog/products/**")
                        .hasAnyRole("SUPER_ADMIN", "ADMIN", "USER")
                        .requestMatchers("/api/catalog/offers", "/api/catalog/offers/**")
                        .hasAnyRole("SUPER_ADMIN", "ADMIN", "USER")
                        .requestMatchers("/api/catalog/combos", "/api/catalog/combos/**")
                        .hasAnyRole("SUPER_ADMIN", "ADMIN", "USER")


                        .requestMatchers(HttpMethod.POST, "/api/auth/mfa/login/verify",
                                "/api/auth/mfa/login/resend", "/api/auth/mfa/cancel").permitAll()
                        .requestMatchers("/api/auth/mfa/**").authenticated()
                        .anyRequest().authenticated()
                )
               .addFilterBefore(jwtRequestFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

}
