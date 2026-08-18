package com.repocare.backend.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

public class FirebaseAuthenticationToken extends AbstractAuthenticationToken {

    private final AuthenticatedFirebasePrincipal principal;

    public FirebaseAuthenticationToken(
            AuthenticatedFirebasePrincipal principal,
            Collection<? extends GrantedAuthority> authorities
    ) {
        super(authorities);
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public AuthenticatedFirebasePrincipal getPrincipal() {
        return principal;
    }
}
