package io.github.shzcdt.jobbot.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

final class LocalTokenIntrospector implements OpaqueTokenIntrospector {

    private final List<Credential> credentials;

    LocalTokenIntrospector(LocalApiCredentials properties) {
        var configured = new ArrayList<Credential>();
        for (var account : properties.accounts()) {
            if (account.token() == null || account.token().isBlank()) {
                continue;
            }
            if (account.subject() <= 0 || account.role() == null || account.token().length() < 32) {
                throw new IllegalArgumentException("Invalid local API credential configuration");
            }
            byte[] fingerprint = fingerprint(account.token());
            if (configured.stream().anyMatch(existing -> MessageDigest.isEqual(existing.fingerprint(), fingerprint))) {
                throw new IllegalArgumentException("Duplicate local API credential");
            }
            configured.add(new Credential(Long.toString(account.subject()), account.role(), fingerprint));
        }
        credentials = List.copyOf(configured);
    }

    @Override
    public OAuth2AuthenticatedPrincipal introspect(String token) {
        byte[] candidate = fingerprint(token);
        Credential match = null;
        for (var credential : credentials) {
            if (MessageDigest.isEqual(credential.fingerprint(), candidate)) {
                match = credential;
            }
        }
        if (match == null) {
            throw new BadOpaqueTokenException("Invalid API credential");
        }
        return new DefaultOAuth2AuthenticatedPrincipal(match.subject(), Map.of("sub", match.subject()),
                List.of(new SimpleGrantedAuthority("ROLE_" + match.role().name())));
    }

    private byte[] fingerprint(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record Credential(String subject, LocalApiCredentials.Role role, byte[] fingerprint) {
    }
}
