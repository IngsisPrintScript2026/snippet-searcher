package com.ingsis.snippetManager.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ingsis.snippetManager.authentication.AuthenticationService;
import com.ingsis.snippetManager.intermediate.azureStorageConfig.AssetService;
import com.ingsis.snippetManager.intermediate.engine.EngineService;
import com.ingsis.snippetManager.intermediate.permissions.AuthorizationActions;
import com.ingsis.snippetManager.intermediate.permissions.UserPermissionService;
import com.ingsis.snippetManager.intermediate.rules.RuleService;
import com.ingsis.snippetManager.intermediate.test.TestingService;
import com.ingsis.snippetManager.redis.dto.status.SnippetStatus;
import com.ingsis.snippetManager.snippet.dto.PaginatedSnippets;
import com.ingsis.snippetManager.snippet.dto.SnippetListItemDTO;
import com.ingsis.snippetManager.snippet.dto.filters.Order;
import com.ingsis.snippetManager.snippet.dto.filters.Property;
import com.ingsis.snippetManager.snippet.dto.filters.SortBy;
import com.ingsis.snippetManager.snippet.dto.snippetDTO.SnippetFilterDTO;
import com.ingsis.snippetManager.snippet.formatted.SnippetFormattedInterface;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

class SnippetListingTest {

    private final SnippetRepo repository = mock(SnippetRepo.class);
    private final AssetService assetService = mock(AssetService.class);
    private final RuleService ruleService = mock(RuleService.class);
    private final UserPermissionService permissions = mock(UserPermissionService.class);
    private final AuthenticationService authentication = mock(AuthenticationService.class);
    private final EngineService engineService = mock(EngineService.class);

    private final SnippetService service =
            new SnippetService(
                    repository,
                    assetService,
                    ruleService,
                    permissions,
                    mock(TestingService.class),
                    authentication,
                    engineService,
                    mock(SnippetFormattedInterface.class));

    private final Jwt jwt =
            Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .subject("user-1")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(60))
                    .build();

    private final Snippet beta = snippet("beta", "printscript", SnippetStatus.FAILED);
    private final Snippet alpha = snippet("alpha", "printscript", SnippetStatus.PASSED);
    private final Snippet gamma = snippet("Gamma", "javascript", SnippetStatus.PENDING);

    @BeforeEach
    void setUp() {
        List<UUID> owned = List.of(beta.getId(), alpha.getId());
        List<UUID> shared = List.of(gamma.getId());
        when(permissions.getUserSnippets("user-1", AuthorizationActions.ALL, "token"))
                .thenReturn(owned);
        when(permissions.getUserSnippets("user-1", AuthorizationActions.READ, "token"))
                .thenReturn(shared);
        when(repository.findAllById(any()))
                .thenAnswer(
                        inv -> {
                            Iterable<UUID> ids = inv.getArgument(0);
                            List<UUID> idList = new java.util.ArrayList<>();
                            ids.forEach(idList::add);
                            return java.util.stream.Stream.of(beta, alpha, gamma)
                                    .filter(s -> idList.contains(s.getId()))
                                    .toList();
                        });
        when(assetService.getSnippet(any())).thenReturn(ResponseEntity.ok("println(1);"));
        when(permissions.getUserIdBySnippetId(any(), anyString())).thenReturn("user-1");
        when(authentication.getUserNameById(eq("user-1"), any())).thenReturn("Santi");
    }

    @Test
    void validityComesFromStoredLintStatusWithoutCallingTheEngine() {
        PaginatedSnippets result =
                list(new SnippetFilterDTO(null, null, "valid", null, null, Property.BOTH), 0, 10);

        assertEquals(List.of("alpha"), names(result));
        assertEquals(SnippetStatus.PASSED, result.snippets().get(0).status());
        verify(ruleService, never()).validateSnippet(any(), any());
        verify(engineService, never()).validate(any(), any());
    }

    @Test
    void sortsByRequestedFieldOnlyAndSupportsCompliance() {
        assertEquals(
                List.of("Gamma", "beta", "alpha"),
                names(
                        list(
                                new SnippetFilterDTO(
                                        null, null, null, SortBy.NAME, Order.DESC, Property.BOTH),
                                0,
                                10)));
        assertEquals(
                List.of("alpha", "beta", "Gamma"),
                names(
                        list(
                                new SnippetFilterDTO(
                                        null,
                                        null,
                                        null,
                                        SortBy.LANGUAGE,
                                        Order.DESC,
                                        Property.BOTH),
                                0,
                                10)));
        // enum order TO_DO, PENDING, PASSED, FAILED
        assertEquals(
                List.of("Gamma", "alpha", "beta"),
                names(
                        list(
                                new SnippetFilterDTO(
                                        null,
                                        null,
                                        null,
                                        SortBy.COMPLIANCE,
                                        Order.ASC,
                                        Property.BOTH),
                                0,
                                10)));
    }

    @Test
    void filtersByRelationNameAndLanguage() {
        assertEquals(
                List.of("Gamma"),
                names(
                        list(
                                new SnippetFilterDTO(null, null, null, null, null, Property.SHARED),
                                0,
                                10)));
        assertEquals(
                List.of("alpha"),
                names(
                        list(
                                new SnippetFilterDTO(
                                        "ALP", "PrintScript", null, null, null, Property.BOTH),
                                0,
                                10)));
        assertEquals(
                List.of(),
                names(list(new SnippetFilterDTO(null, "python", null, null, null, null), 0, 10)));
    }

    @Test
    void paginatesAfterFilteringAndOnlyLoadsTheRequestedPage() {
        PaginatedSnippets second =
                list(new SnippetFilterDTO(null, null, null, SortBy.NAME, Order.ASC, null), 1, 2);

        assertEquals(3, second.count());
        assertEquals(List.of("Gamma"), names(second));
        verify(assetService, times(1)).getSnippet(any());
    }

    @Test
    void complianceAliasesAndInvalidValues() {
        assertEquals(SnippetStatus.PASSED, SnippetService.parseCompliance("PASSED"));
        assertEquals(SnippetStatus.FAILED, SnippetService.parseCompliance("invalid"));
        assertEquals(SnippetStatus.FAILED, SnippetService.parseCompliance("NOT COMPILE"));
        assertNull(SnippetService.parseCompliance(" "));
        assertThrows(ResponseStatusException.class, () -> SnippetService.parseCompliance("maybe"));
    }

    private PaginatedSnippets list(SnippetFilterDTO filter, int page, int pageSize) {
        return service.getFilteredSnippets(filter, page, pageSize, jwt);
    }

    private static List<String> names(PaginatedSnippets result) {
        return result.snippets().stream().map(SnippetListItemDTO::name).toList();
    }

    private static Snippet snippet(String name, String language, SnippetStatus status) {
        Snippet snippet = new Snippet(UUID.randomUUID(), name, "", language, "1.0");
        snippet.setLintStatus(status);
        return snippet;
    }
}
