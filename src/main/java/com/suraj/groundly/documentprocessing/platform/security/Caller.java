package com.suraj.groundly.documentprocessing.platform.security;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Who is calling, read from the token that groundly-auth-service signed. People see only their own
 * documents; other services and admins see all of them, and so does everyone when login is off.
 */
@Component
public class Caller {

    public static final String ROLES_CLAIM = "roles";
    public static final String EMAIL_CLAIM = "email";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_SERVICE = "SERVICE";

    private static final Set<String> SEES_EVERYTHING = Set.of(ROLE_ADMIN, ROLE_SERVICE);

    /** The signed-in person's id, when the call carries a person's token. */
    public Optional<String> id() {
        return token().map(token -> token.getToken().getSubject());
    }

    /** The signed-in person's id, only when a person (not another service) is calling. */
    public Optional<String> personId() {
        return token().filter(token -> !roles(token).contains(ROLE_SERVICE))
                .map(token -> token.getToken().getSubject());
    }

    /**
     * The signed-in person's email in lower case, used to find what teammates shared with them.
     * Empty for other services and while login is off.
     */
    public Optional<String> email() {
        return token().filter(token -> !roles(token).contains(ROLE_SERVICE))
                .map(token -> token.getToken().getClaimAsString(EMAIL_CLAIM))
                .filter(email -> !email.isBlank())
                .map(email -> email.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * The owner whose documents this caller may see, or empty when the caller may see every
     * document.
     */
    public Optional<String> ownerScope() {
        return token().filter(token -> !seesEverything(roles(token)))
                .map(t -> t.getToken().getSubject());
    }

    /** Whether this caller may see a document that {@code ownerId} owns. */
    public boolean canSee(String ownerId) {
        return ownerScope().map(scope -> scope.equals(ownerId)).orElse(true);
    }

    /**
     * Whether this caller may change or delete what {@code ownerId} owns: the owner or an admin, or
     * anyone while login is off. Other services may read documents but not delete them.
     */
    public boolean canManage(String ownerId) {
        return token().map(
                        token ->
                                roles(token).contains(ROLE_ADMIN)
                                        || (!roles(token).contains(ROLE_SERVICE)
                                                && token.getToken().getSubject().equals(ownerId)))
                .orElse(true);
    }

    private static Optional<JwtAuthenticationToken> token() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof JwtAuthenticationToken token
                ? Optional.of(token)
                : Optional.empty();
    }

    private static Collection<String> roles(JwtAuthenticationToken token) {
        List<String> roles = token.getToken().getClaimAsStringList(ROLES_CLAIM);
        return roles == null ? List.of() : roles;
    }

    private static boolean seesEverything(Collection<String> roles) {
        return roles.stream().anyMatch(SEES_EVERYTHING::contains);
    }
}
