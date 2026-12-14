package com.ingsis.snippetManager.service.permission;

import com.ingsis.snippetManager.client.PermissionClient;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class SnippetAccess {

    private final PermissionClient permissionClient;

    public SnippetAccess(PermissionClient permissionClient) {
        this.permissionClient = permissionClient;
    }

    public static String ownerId(Jwt jwt) {
        return jwt.getClaimAsString("sub");
    }

    public List<UUID> snippetsOf(Jwt jwt, AuthorizationActions action) {
        return permissionClient.getUserSnippets(ownerId(jwt), action, jwt.getTokenValue());
    }

    public boolean has(Jwt jwt, UUID snippetId, AuthorizationActions action) {
        return snippetsOf(jwt, action).contains(snippetId);
    }

    public boolean isOwner(Jwt jwt, UUID snippetId) {
        return has(jwt, snippetId, AuthorizationActions.ALL);
    }

    public boolean canRead(Jwt jwt, UUID snippetId) {
        return isOwner(jwt, snippetId) || has(jwt, snippetId, AuthorizationActions.READ);
    }

    public ResponseEntity<String> grant(
            String userId, AuthorizationActions action, UUID snippetId, Jwt jwt) {
        return permissionClient.createUser(userId, action, snippetId, jwt.getTokenValue());
    }

    public String revokeAll(Jwt jwt, UUID snippetId) {
        if (!isOwner(jwt, snippetId)) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        return permissionClient
                .deleteSnippetUserAuthorization(snippetId, jwt.getTokenValue())
                .getBody();
    }

    public String ownerOf(UUID snippetId, Jwt jwt) {
        return permissionClient.getUserIdBySnippetId(snippetId, jwt.getTokenValue());
    }
}
