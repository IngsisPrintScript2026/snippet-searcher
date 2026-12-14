package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.client.AssetClient;
import com.ingsis.snippetManager.client.AuthenticationClient;
import com.ingsis.snippetManager.dto.snippet.PaginatedSnippets;
import com.ingsis.snippetManager.dto.snippet.SnippetDetailDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetFilterDTO;
import com.ingsis.snippetManager.dto.snippet.SnippetListItemDTO;
import com.ingsis.snippetManager.dto.snippet.filter.Property;
import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import com.ingsis.snippetManager.model.snippet.Snippet;
import com.ingsis.snippetManager.repository.snippet.SnippetRepository;
import com.ingsis.snippetManager.service.permission.SnippetAccess;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class SnippetQueryService {

    private final SnippetRepository repository;
    private final AssetClient assetClient;
    private final SnippetAccess access;
    private final AuthenticationClient authenticationClient;

    public SnippetQueryService(
            SnippetRepository repository,
            AssetClient assetClient,
            SnippetAccess access,
            AuthenticationClient authenticationClient) {
        this.repository = repository;
        this.assetClient = assetClient;
        this.access = access;
        this.authenticationClient = authenticationClient;
    }

    private List<UUID> visibleSnippets(Jwt jwt, Property principal) {
        if (principal == Property.BOTH || principal == null) {
            return List.copyOf(
                    Stream.concat(
                                    access.snippetsOf(jwt, AuthorizationActions.ALL).stream(),
                                    access.snippetsOf(jwt, AuthorizationActions.READ).stream())
                            .collect(Collectors.toSet()));
        }
        return access.snippetsOf(
                jwt,
                principal == Property.OWNER ? AuthorizationActions.ALL : AuthorizationActions.READ);
    }

    public PaginatedSnippets getFilteredSnippets(
            SnippetFilterDTO filterDTO, int page, int pageSize, Jwt jwt) {
        SnippetFilterDTO filter =
                filterDTO != null
                        ? filterDTO
                        : new SnippetFilterDTO(null, null, null, null, null, Property.BOTH);
        List<Snippet> filtered =
                SnippetFilters.apply(
                                repository
                                        .findAllById(visibleSnippets(jwt, filter.property()))
                                        .stream(),
                                filter)
                        .sorted(SnippetFilters.comparatorFor(filter.sortBy(), filter.order()))
                        .toList();
        int safePageSize = Math.max(1, pageSize);
        List<SnippetListItemDTO> items =
                pageOf(filtered, page, safePageSize).stream().map(s -> listItem(s, jwt)).toList();
        return new PaginatedSnippets(page, safePageSize, filtered.size(), items);
    }

    private static List<Snippet> pageOf(List<Snippet> all, int page, int pageSize) {
        int from = Math.max(0, page) * pageSize;
        return from < all.size()
                ? all.subList(from, Math.min(from + pageSize, all.size()))
                : List.of();
    }

    private SnippetListItemDTO listItem(Snippet snippet, Jwt jwt) {
        return new SnippetListItemDTO(
                snippet.getId(),
                snippet.getName(),
                snippet.getLanguage(),
                snippet.getVersion(),
                findUserBySnippetId(snippet.getId(), jwt),
                SnippetFilters.lintStatusOf(snippet),
                assetClient.getSnippet(snippet.getId()).getBody());
    }

    public SnippetDetailDTO getSnippetById(UUID id, Jwt jwt) {
        if (!access.canRead(jwt, id)) {
            throw new NoSuchElementException(HttpStatus.FORBIDDEN.toString());
        }
        Snippet snippet =
                repository
                        .findById(id)
                        .orElseThrow(() -> new RuntimeException("Snippet not found"));
        return new SnippetDetailDTO(
                snippet.getId(),
                snippet.getName(),
                snippet.getDescription(),
                snippet.getLanguage(),
                snippet.getVersion(),
                findUserBySnippetId(snippet.getId(), jwt),
                assetClient.getSnippet(snippet.getId()).getBody(),
                SnippetFilters.lintStatusOf(snippet),
                snippet.getLintViolations());
    }

    public String findUserBySnippetId(UUID snippetId, Jwt jwt) {
        return authenticationClient.getUserNameById(access.ownerOf(snippetId, jwt), jwt);
    }
}
