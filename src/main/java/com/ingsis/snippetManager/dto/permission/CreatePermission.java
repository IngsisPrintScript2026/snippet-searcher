package com.ingsis.snippetManager.dto.permission;

import com.ingsis.snippetManager.model.permission.AuthorizationActions;
import java.util.UUID;

public record CreatePermission(String userId, UUID snippetId, AuthorizationActions actions) {}
