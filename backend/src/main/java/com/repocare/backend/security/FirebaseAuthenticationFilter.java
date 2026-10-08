package com.repocare.backend.security;

import com.repocare.backend.common.logging.RequestLoggingFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class FirebaseAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private final FirebaseTokenVerifier tokenVerifier;
    private final AuthenticationEntryPoint authenticationEntryPoint;

    public FirebaseAuthenticationFilter(
            FirebaseTokenVerifier tokenVerifier,
            AuthenticationEntryPoint authenticationEntryPoint
    ) {
        this.tokenVerifier = tokenVerifier;
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authorization = request.getHeader(AUTHORIZATION_HEADER);

        if (authorization == null || authorization.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String idToken = extractBearerToken(authorization);
            AuthenticatedFirebasePrincipal principal = tokenVerifier.verify(idToken);
            // Cleared by RequestLoggingFilter so the request summary line still carries the uid.
            MDC.put(RequestLoggingFilter.UID_MDC_KEY, principal.uid());
            Authentication authentication = new FirebaseAuthenticationToken(principal, List.of());
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            filterChain.doFilter(request, response);
        } catch (FirebaseTokenVerificationException exception) {
            SecurityContextHolder.clearContext();
            authenticationEntryPoint.commence(request, response, exception);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String extractBearerToken(String authorization) {
        if (!authorization.startsWith(BEARER_PREFIX)) {
            throw new FirebaseTokenVerificationException("Malformed authorization header.");
        }

        String idToken = authorization.substring(BEARER_PREFIX.length()).trim();
        if (idToken.isBlank() || idToken.contains(" ")) {
            throw new FirebaseTokenVerificationException("Malformed authorization header.");
        }

        return idToken;
    }
}
