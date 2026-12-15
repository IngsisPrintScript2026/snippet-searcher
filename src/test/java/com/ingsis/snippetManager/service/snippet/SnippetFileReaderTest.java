package com.ingsis.snippetManager.service.snippet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ingsis.snippetManager.dto.snippet.RequestFileDTO;
import com.ingsis.snippetManager.dto.snippet.RequestSnippetDTO;
import com.ingsis.snippetManager.exception.InvalidSnippetFileException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** US #1 and #2: the backend reads the uploaded file. */
class SnippetFileReaderTest {

    private final SnippetFileReader reader = new SnippetFileReader();

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, "text/plain", content);
    }

    private static MockMultipartFile file(String name, String content) {
        return file(name, content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheContentAndTakesNameAndLanguageFromTheFile() {
        RequestSnippetDTO read =
                reader.forCreate(
                        new RequestFileDTO(
                                null, "d", null, "1.1", file("saludo.pisp", "println(\"ñ\");")));
        assertEquals("saludo", read.name());
        assertEquals("printscript", read.language());
        assertEquals("1.1", read.version());
        assertEquals("d", read.description());
        assertEquals("println(\"ñ\");", read.content());
    }

    @Test
    void keepsWhatTheClientSent() {
        RequestSnippetDTO read =
                reader.forCreate(
                        new RequestFileDTO(
                                "otro", null, "PRINTSCRIPT", " ", file("a.PISP", "let x = 1;")));
        assertEquals("otro", read.name());
        assertEquals("PRINTSCRIPT", read.language());
        assertNull(read.version(), "a blank version means the default one");
    }

    @Test
    void anUpdateWithoutNameKeepsTheCurrentOne() {
        RequestSnippetDTO read =
                reader.forUpdate(
                        new RequestFileDTO(null, null, null, null, file("a.pisp", "let x = 1;")));
        assertNull(read.name());
        assertEquals("let x = 1;", read.content());
    }

    @Test
    void rejectsFilesThatCannotBeASnippet() {
        assertThrows(
                InvalidSnippetFileException.class,
                () -> reader.forCreate(new RequestFileDTO("a", null, null, null, null)));
        assertThrows(
                InvalidSnippetFileException.class,
                () ->
                        reader.forCreate(
                                new RequestFileDTO(
                                        "a", null, null, null, file("a.pisp", new byte[0]))));
        assertEquals(
                "Files .txt are not supported",
                assertThrows(
                                InvalidSnippetFileException.class,
                                () ->
                                        reader.forCreate(
                                                new RequestFileDTO(
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        file("a.txt", "x"))))
                        .getMessage());
        assertEquals(
                "Language cobol is not supported",
                assertThrows(
                                InvalidSnippetFileException.class,
                                () ->
                                        reader.forCreate(
                                                new RequestFileDTO(
                                                        null,
                                                        null,
                                                        "cobol",
                                                        null,
                                                        file("a.pisp", "x"))))
                        .getMessage());
        assertEquals(
                "The file is not UTF-8 text",
                assertThrows(
                                InvalidSnippetFileException.class,
                                () ->
                                        reader.forUpdate(
                                                new RequestFileDTO(
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        file(
                                                                "a.pisp",
                                                                new byte[] {
                                                                    (byte) 0xC3, (byte) 0x28
                                                                }))))
                        .getMessage());
        assertEquals(
                "The file has no extension",
                assertThrows(
                                InvalidSnippetFileException.class,
                                () ->
                                        reader.forCreate(
                                                new RequestFileDTO(
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        file("Makefile", "x"))))
                        .getMessage());
    }
}
