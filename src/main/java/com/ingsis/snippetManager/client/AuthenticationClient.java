package com.ingsis.snippetManager.client;

import com.ingsis.snippetManager.filter.CorrelationIdInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class AuthenticationClient {

    private final RestTemplate restTemplate;
    private final String authServiceUrl;

    @Autowired
    public AuthenticationClient(@Value("${auth.service.base-url}") String authServiceUrl) {
        this(authServiceUrl, CorrelationIdInterceptor.restTemplate());
    }

    AuthenticationClient(String authServiceUrl, RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
        this.authServiceUrl = authServiceUrl;
    }

    public String getUserNameById(String userId, Jwt jwt) {
        try {
            String url = authServiceUrl + "/users/" + userId;

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(jwt.getTokenValue());
            HttpEntity<Void> request = new HttpEntity<>(headers);
            ResponseEntity<String> response =
                    restTemplate.exchange(url, HttpMethod.GET, request, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            return "Unknown";
        } catch (Exception e) {
            return "Unknown";
        }
    }

    public boolean userExists(String userId, Jwt jwt) {
        try {
            String url = authServiceUrl + "/users/exists/" + userId;

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(jwt.getTokenValue());
            HttpEntity<Void> request = new HttpEntity<>(headers);
            ResponseEntity<Boolean> response =
                    restTemplate.exchange(url, HttpMethod.GET, request, Boolean.class);
            return Boolean.TRUE.equals(response.getBody());
        } catch (Exception e) {
            throw new RuntimeException(
                    "Error checking user existence for " + userId + ": " + e.getMessage(), e);
        }
    }
}
