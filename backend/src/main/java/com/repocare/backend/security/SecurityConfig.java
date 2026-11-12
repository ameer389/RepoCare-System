package com.repocare.backend.security;

import com.repocare.backend.sensor.googlehealth.GoogleHealthController;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final FirebaseAuthenticationFilter firebaseAuthenticationFilter;
    private final RepoCareAuthenticationEntryPoint authenticationEntryPoint;
    private final RepoCareAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(
            FirebaseAuthenticationFilter firebaseAuthenticationFilter,
            RepoCareAuthenticationEntryPoint authenticationEntryPoint,
            RepoCareAccessDeniedHandler accessDeniedHandler
    ) {
        this.firebaseAuthenticationFilter = firebaseAuthenticationFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .anonymous(Customizer.withDefaults())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        // Container forwards to /error after the original request passed (or failed) security;
                        // a direct client request to /error is a REQUEST dispatch and still needs authentication.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // Google redirects the user's browser here without a Firebase token; the single-use,
                        // hashed OAuth state authenticates the request instead.
                        .requestMatchers(HttpMethod.GET, GoogleHealthController.CALLBACK_PATH).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(
                        firebaseAuthenticationFilter,
                        org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    FilterRegistrationBean<FirebaseAuthenticationFilter> firebaseAuthenticationFilterRegistration(
            FirebaseAuthenticationFilter filter
    ) {
        FilterRegistrationBean<FirebaseAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
