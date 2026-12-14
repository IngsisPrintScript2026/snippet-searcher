package com.ingsis.snippetManager.dto.snippet;

import com.ingsis.snippetManager.model.permission.AuthorizationActions;

public record ShareDTO(String userId, AuthorizationActions action) {}
