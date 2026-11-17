package com.ingsis.snippetManager.intermediate.rules.model;

import static com.ingsis.snippetManager.intermediate.rules.model.RuleKind.BOOLEAN;
import static com.ingsis.snippetManager.intermediate.rules.model.RuleKind.NUMBER;
import static com.ingsis.snippetManager.intermediate.rules.model.RuleKind.OPTION;
import static com.ingsis.snippetManager.intermediate.rules.model.RuleType.FORMATTING;
import static com.ingsis.snippetManager.intermediate.rules.model.RuleType.LINT;

import java.util.List;
import java.util.Optional;

/**
 * Every linting and formatting rule PrintScript supports (keys read by its YamlScaRulesLoader /
 * YamlFormatRulesLoader). Each user gets all of them, inactive, and turns on the ones they want (US
 * #11 and #14).
 */
public final class RuleCatalog {

    private static final List<String> PRINTLN_BREAKS = List.of("0", "1", "2");

    public static final List<RuleDefinition> ALL =
            List.of(
                    new RuleDefinition(
                            "identifier_format",
                            LINT,
                            OPTION,
                            "camel case",
                            List.of("camel case", "snake case"),
                            "Formato de los identificadores",
                            "identifierFormat"),
                    new RuleDefinition(
                            "mandatory-variable-or-literal-in-println",
                            LINT,
                            BOOLEAN,
                            "true",
                            null,
                            "println solo recibe una variable o un literal",
                            "mandatoryVariableOrLiteralInPrintln"),
                    new RuleDefinition(
                            "mandatory-variable-or-literal-in-readInput",
                            LINT,
                            BOOLEAN,
                            "true",
                            null,
                            "readInput solo recibe una variable o un literal",
                            "mandatoryVariableOrLiteralInReadInput"),
                    new RuleDefinition(
                            "enforce-spacing-before-colon-in-declaration",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Espacio antes de ':' en las declaraciones",
                            "hasPreAscriptionSpace"),
                    new RuleDefinition(
                            "enforce-spacing-after-colon-in-declaration",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Espacio después de ':' en las declaraciones",
                            "hasPostAscriptionSpace"),
                    new RuleDefinition(
                            "enforce-spacing-around-equals",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Espacios alrededor de '='",
                            "isAssignationSpaced"),
                    new RuleDefinition(
                            "enforce-no-spacing-around-equals",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Sin espacios alrededor de '='",
                            null),
                    new RuleDefinition(
                            "mandatory-space-surrounding-operations",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Espacios alrededor de los operadores",
                            null),
                    new RuleDefinition(
                            "enforce-spacing-after-comma-in-arguments",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Espacio después de ',' en los argumentos",
                            null),
                    new RuleDefinition(
                            "mandatory-single-space-separation",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Un solo espacio entre tokens",
                            null),
                    new RuleDefinition(
                            "mandatory-line-break-after-statement",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "Salto de línea después de cada sentencia",
                            null),
                    // Consigna (parte 1): "Puede haber 0, 1 o 2".
                    new RuleDefinition(
                            "line-breaks-before-println",
                            FORMATTING,
                            NUMBER,
                            "0",
                            PRINTLN_BREAKS,
                            "Saltos de línea antes de cada println",
                            null),
                    new RuleDefinition(
                            "line-breaks-after-println",
                            FORMATTING,
                            NUMBER,
                            "1",
                            PRINTLN_BREAKS,
                            "Saltos de línea después de cada println",
                            "printlnSeparationLines"),
                    // Consigna (parte 2): "El valor de n debe ser configurable" (libre).
                    new RuleDefinition(
                            "indent-inside-if",
                            FORMATTING,
                            NUMBER,
                            "4",
                            null,
                            "Espacios de indentación dentro de un if",
                            "indentationInsideConditionals"),
                    new RuleDefinition(
                            "if-brace-same-line",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "La llave del if en la misma línea",
                            null),
                    new RuleDefinition(
                            "if-brace-below-line",
                            FORMATTING,
                            BOOLEAN,
                            "true",
                            null,
                            "La llave del if en la línea de abajo",
                            null));

    private RuleCatalog() {}

    public static List<RuleDefinition> of(RuleType type) {
        return ALL.stream().filter(d -> d.type() == type).toList();
    }

    public static Optional<RuleDefinition> find(RuleType type, String name) {
        return ALL.stream().filter(d -> d.type() == type && d.name().equals(name)).findFirst();
    }

    public static Optional<RuleDefinition> byLegacyName(RuleType type, String legacyName) {
        return ALL.stream()
                .filter(d -> d.type() == type && legacyName.equals(d.legacyName()))
                .findFirst();
    }

    /** Kind of a rule outside the catalog (one the user added), from its value. */
    public static RuleKind inferKind(String value) {
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return BOOLEAN;
        }
        return value != null && value.matches("-?\\d+") ? NUMBER : RuleKind.TEXT;
    }

    /** The value as PrintScript expects it, or empty if it does not fit the kind. */
    public static Optional<Object> parse(RuleKind kind, List<String> options, String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String v = value.trim();
        return switch (kind) {
            case BOOLEAN ->
                    "true".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v)
                            ? Optional.of(Boolean.parseBoolean(v))
                            : Optional.empty();
            case NUMBER ->
                    v.matches("\\d{1,3}") && (options.isEmpty() || options.contains(v))
                            ? Optional.of(Integer.parseInt(v))
                            : Optional.empty();
            case OPTION -> options.contains(v) ? Optional.of(v) : Optional.empty();
            case TEXT -> Optional.of(v);
        };
    }
}
