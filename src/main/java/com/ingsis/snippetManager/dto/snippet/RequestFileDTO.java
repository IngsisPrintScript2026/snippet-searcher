package com.ingsis.snippetManager.dto.snippet;

import org.springframework.web.multipart.MultipartFile;

/**
 * A snippet uploaded as a file (US #1 and #2), sent as multipart/form-data. name and language are
 * optional: they are taken from the file name and its extension.
 */
public record RequestFileDTO(
        String name, String description, String language, String version, MultipartFile file) {}
