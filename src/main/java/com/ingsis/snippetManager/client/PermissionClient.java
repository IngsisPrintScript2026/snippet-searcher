package com.ingsis.snippetManager.client;

import com.ingsis.snippetManager.dto.permission.CreatePermission;
import com.ingsis.snippetManager.dto.permission.FilterDTO;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

@Service
public class PermissionClient {

    private final RestTemplate restTemplate;
    private final String authorizationServiceUrl;

    private static final Logger logger = LoggerFactory.getLogger(PermissionClient.class);

    @Autowired
    public PermissionClient(@Value("${permission.service.base-url}") String authServiceUrl) {
        this(authServiceUrl, new RestTemplate());
    }

    PermissionClient(String authServiceUrl, RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
        this.authorizationServiceUrl = authServiceUrl;
    }

    private static <T> HttpEntity<T> json(T body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return new HttpEntity<>(body, headers);
    }

    public ResponseEntity<String> createUser(
            String userId, AuthorizationActions userAction, UUID snippetId, String token) {
        try {
            CreatePermission permission =
                    new CreatePermission(
                            userId, snippetId, AuthorizationActions.valueOf(userAction.name()));
            return ResponseEntity.ok(
                    restTemplate
                            .postForEntity(
                                    authorizationServiceUrl + "/permissions",
                                    json(permission, token),
                                    String.class)
                            .getBody());
        } catch (Exception e) {
            return permissionError("creating user permission", e);
        }
    }

    private ResponseEntity<String> permissionError(String what, Exception e) {
        String url = authorizationServiceUrl + "/permissions";
        if (e instanceof HttpClientErrorException http) {
            logger.error(
                    "Error {}: {} - Status {} - URL {}",
                    what,
                    e.getMessage(),
                    http.getStatusCode(),
                    url);
            return ResponseEntity.status(http.getStatusCode()).body(http.getResponseBodyAsString());
        }
        logger.error("Error {}: {} - URL {}", what, e.getMessage(), url);
        return ResponseEntity.internalServerError().body(e.getMessage());
    }

    public List<UUID> getUserSnippets(String userId, AuthorizationActions action, String token) {
        try {
            FilterDTO permissionDTO = new FilterDTO(action);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token);

            HttpEntity<FilterDTO> request = new HttpEntity<>(permissionDTO, headers);

            ResponseEntity<List<UUID>> response =
                    restTemplate.exchange(
                            authorizationServiceUrl + "/permissions/getSnippets?userId=" + userId,
                            HttpMethod.POST,
                            request,
                            new ParameterizedTypeReference<List<UUID>>() {});

            return response.getBody();
        } catch (Exception e) {
            return List.of();
        }
    }

    public boolean updateUserAuthorization(
            String userId, AuthorizationActions action, UUID snippetId, String token) {
        try {
            CreatePermission updatePermission =
                    new CreatePermission(
                            userId, snippetId, AuthorizationActions.valueOf(action.name()));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token);

            HttpEntity<CreatePermission> request = new HttpEntity<>(updatePermission, headers);

            ResponseEntity<String> response =
                    restTemplate.postForEntity(
                            authorizationServiceUrl + "/permissions/update", request, String.class);

            return response.getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            return false;
        }
    }

    public ResponseEntity<String> deleteUserAuthorization(
            String userId, UUID snippetId, String token) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token);

            HttpEntity<UUID> request = new HttpEntity<>(snippetId, headers);

            ResponseEntity<String> response =
                    restTemplate.exchange(
                            authorizationServiceUrl + "/permissions/delete?userId=" + userId,
                            HttpMethod.DELETE,
                            request,
                            String.class);

            return ResponseEntity.ok().body(response.getBody());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }

    public ResponseEntity<String> deleteSnippetUserAuthorization(UUID snippetId, String token) {
        try {
            ResponseEntity<String> response =
                    restTemplate.exchange(
                            authorizationServiceUrl + "/permissions",
                            HttpMethod.DELETE,
                            json(snippetId, token),
                            String.class);
            return ResponseEntity.ok().body(response.getBody());
        } catch (Exception e) {
            logger.error(
                    "Error deleting snippet permissions: {} at the url {}",
                    e.getMessage(),
                    authorizationServiceUrl + "/permissions");
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }

    public String getUserIdBySnippetId(UUID snippetId, String token) {
        try {
            String url = authorizationServiceUrl + "/permissions?snippetId=" + snippetId;

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);

            HttpEntity<Void> request = new HttpEntity<>(headers);

            ResponseEntity<String> response =
                    restTemplate.exchange(url, HttpMethod.GET, request, String.class);

            if (response.getBody() == null || response.getBody().isBlank()) {
                throw new RuntimeException("Not userId found for snippetId: " + snippetId);
            }

            return response.getBody();
        } catch (HttpClientErrorException e) {
            throw new RuntimeException("Error getting userId: " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            throw new RuntimeException("Error getting userId for SnippetId: " + e.getMessage(), e);
        }
    }
}
