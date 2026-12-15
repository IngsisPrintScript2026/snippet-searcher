package com.ingsis.snippetManager.service.snippet;

import com.ingsis.snippetManager.dto.engine.response.FileType;
import com.ingsis.snippetManager.dto.snippet.RequestFileDTO;
import com.ingsis.snippetManager.dto.snippet.RequestSnippetDTO;
import com.ingsis.snippetManager.exception.InvalidSnippetFileException;
import com.ingsis.snippetManager.model.snippet.SupportedLanguage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Reads an uploaded snippet file (US #1 and #2) into the same request the editor sends: the content
 * as UTF-8 text, the language from the extension and, when creating, the name from the file name.
 */
@Component
public class SnippetFileReader {

    /** Creating: a missing name is the file name without its extension. */
    public RequestSnippetDTO forCreate(RequestFileDTO dto) {
        MultipartFile file = requireFile(dto);
        String name = isBlank(dto.name()) ? baseName(file.getOriginalFilename()) : dto.name();
        return read(dto, file, name);
    }

    /** Updating: a missing name keeps the snippet's current one. */
    public RequestSnippetDTO forUpdate(RequestFileDTO dto) {
        MultipartFile file = requireFile(dto);
        return read(dto, file, isBlank(dto.name()) ? null : dto.name());
    }

    private RequestSnippetDTO read(RequestFileDTO dto, MultipartFile file, String name) {
        String extension = extensionOf(file.getOriginalFilename());
        if (extension.isEmpty()) {
            throw new InvalidSnippetFileException("The file has no extension");
        }
        String language = languageOf(dto.language(), extension);
        return new RequestSnippetDTO(
                name,
                dto.description(),
                language,
                isBlank(dto.version()) ? null : dto.version(),
                contentOf(file));
    }

    private static MultipartFile requireFile(RequestFileDTO dto) {
        if (dto == null || dto.file() == null || dto.file().isEmpty()) {
            throw new InvalidSnippetFileException("The file is empty");
        }
        return dto.file();
    }

    /** The language sent, which must match the extension, or the one of the extension. */
    private static String languageOf(String requested, String extension) {
        if (isBlank(requested)) {
            return byExtension(extension)
                    .map(language -> language.name().toLowerCase(Locale.ROOT))
                    .orElseThrow(
                            () ->
                                    new InvalidSnippetFileException(
                                            "Files ." + extension + " are not supported"));
        }
        FileType type = parse(requested).getFileType();
        if (!type.extension().equalsIgnoreCase(extension)) {
            throw new InvalidSnippetFileException(
                    String.format(
                            "A .%s file is not a %s snippet (expected .%s)",
                            extension, type.language(), type.extension()));
        }
        return requested;
    }

    private static SupportedLanguage parse(String language) {
        try {
            return SupportedLanguage.valueOf(language.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidSnippetFileException("Language " + language + " is not supported");
        }
    }

    private static Optional<SupportedLanguage> byExtension(String extension) {
        return Arrays.stream(SupportedLanguage.values())
                .filter(language -> language.getFileType().extension().equalsIgnoreCase(extension))
                .findFirst();
    }

    /** The bytes as UTF-8; anything else (a binary file, another encoding) is rejected. */
    private static String contentOf(MultipartFile file) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(file.getBytes()))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new InvalidSnippetFileException("The file is not UTF-8 text");
        } catch (IOException e) {
            throw new InvalidSnippetFileException("The file could not be read");
        }
    }

    private static String extensionOf(String fileName) {
        if (fileName == null || fileName.lastIndexOf('.') < 0) {
            return "";
        }
        return fileName.substring(fileName.lastIndexOf('.') + 1);
    }

    private static String baseName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "snippet";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
