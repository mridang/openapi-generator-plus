package io.github.mridang.codegen.generators.auth;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.SpecProse;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Decides what the security of a document means to a client: which schemes it holds a credential for, and which of
 * them each operation accepts, in which order and groups, with which scopes.
 */
public final class SecurityRequirements {

    private final SecuritySchemeSpecs securitySchemeSpecs;
    private final Object heldLock = new Object();
    private Map<String, SecurityScheme> heldSource = Map.of();
    private Map<String, SecurityScheme> heldSnapshot = Map.of();
    private Set<String> heldIds = Set.of();

    /**
     * Creates the decisions for one generator.
     *
     * @param securitySchemeSpecs how the schemes of the document map to authenticators
     */
    public SecurityRequirements(SecuritySchemeSpecs securitySchemeSpecs) {
        this.securitySchemeSpecs = securitySchemeSpecs;
    }

    /**
     * Whether an operation takes no credential at all: its security, or the document's when it
     * declares none of its own, is an empty list or lists only empty requirements. An empty
     * requirement makes security optional, so a list whose only alternative is {@code {}} asks for
     * nothing, exactly like {@code security: []}. A list that also names a scheme is not anonymous.
     *
     * @param operation the operation being converted, or null
     * @param spec the parsed document, or null
     * @return whether no credential may be sent with the operation
     */
    public static boolean isAnonymous(final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        if (requirements == null) {
            return false;
        }
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement : requirements) {
            if (requirement != null && !requirement.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * The security alternatives an operation accepts: one entry per requirement object, in
     * order, each listing {@code schemes} (the {@code schemeId}s the requirement names that the
     * client holds a credential for, in the order it names them). A requirement that names two
     * schemes is one alternative that needs both credentials at once. Requirements that name no
     * scheme the client holds are left out.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return the alternatives, each as a map with a {@code schemes} list of {@code schemeId}
     *     entries
     */
    public List<Map<String, Object>> securityAlternatives(
            final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        if (requirements == null) {
            return alternatives;
        }
        final Set<String> held = heldSchemes(spec);
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null) {
                continue;
            }
            final List<Map<String, Object>> schemes = new ArrayList<>();
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("schemeId", schemeId);
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    schemes.add(entry);
                }
            }
            if (!schemes.isEmpty()) {
                final Map<String, Object> alternative = new LinkedHashMap<>();
                alternative.put("schemes", schemes);
                alternative.put("schemeIds", schemes);
                alternative.put("isAnd", schemes.size() > 1);
                alternatives.add(alternative);
            }
        }
        return alternatives;
    }

    /**
     * The ids of the schemes the client holds a credential for. Every operation of a document asks
     * for the same set, so it is decided once and reused for as long as the document's security
     * schemes are the same objects in the same order.
     */
    private Set<String> heldSchemes(final OpenAPI spec) {
        final Map<String, SecurityScheme> schemes =
                spec == null || spec.getComponents() == null ? null : spec.getComponents().getSecuritySchemes();
        if (schemes == null) {
            return Set.of();
        }
        synchronized (heldLock) {
            if (heldSource != schemes || !sameEntries(heldSnapshot, schemes)) {
                final Set<String> held = new HashSet<>();
                for (final Map<String, Object> scheme : schemeCredentials(spec)) {
                    held.add((String) scheme.get("schemeId"));
                }
                heldSource = schemes;
                heldSnapshot = new LinkedHashMap<>(schemes);
                heldIds = held;
            }
            return heldIds;
        }
    }

    @SuppressWarnings("ReferenceEquality")
    private static boolean sameEntries(final Map<String, SecurityScheme> a, final Map<String, SecurityScheme> b) {
        if (a.size() != b.size()) {
            return false;
        }
        final java.util.Iterator<Map.Entry<String, SecurityScheme>> left = a.entrySet().iterator();
        for (final Map.Entry<String, SecurityScheme> right : b.entrySet()) {
            final Map.Entry<String, SecurityScheme> entry = left.next();
            if (!entry.getKey().equals(right.getKey()) || entry.getValue() != right.getValue()) {
                return false;
            }
        }
        return true;
    }

    /**
     * The OAuth scopes of the accepted schemes as text, each scheme's scopes in declaration order
     * ({@code `pets:read`, `pets:write` of `machineAuth`}), schemes joined by a semicolon. Empty
     * when no accepted scheme names a scope (#271).
     *
     * @param alternatives the security alternatives of one operation
     * @return the scopes as text, or an empty string
     */
    public static String scopeSummary(List<Map<String, Object>> alternatives) {
        final Map<String, List<String>> byScheme = new LinkedHashMap<>();
        for (final Map<String, Object> alternative : alternatives) {
            final Object schemes = alternative.get("schemes");
            for (final Object item : schemes instanceof List ? (List<?>) schemes : List.of()) {
                final Map<?, ?> scheme = (Map<?, ?>) item;
                final List<String> scopes =
                        byScheme.computeIfAbsent((String) scheme.get("schemeId"), k -> new ArrayList<>());
                final Object declared = scheme.get("scopes");
                for (final Object scope : declared instanceof List ? (List<?>) declared : List.of()) {
                    if (!scopes.contains((String) scope)) {
                        scopes.add((String) scope);
                    }
                }
            }
        }
        final List<String> parts = new ArrayList<>();
        for (final Map.Entry<String, List<String>> entry : byScheme.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                parts.add(String.join(", ", entry.getValue().stream().map(v -> "`" + v + "`").collect(java.util.stream.Collectors.toList()))
                        + " of `" + entry.getKey() + "`");
            }
        }
        return String.join("; ", parts);
    }

    /**
     * What a generated operation passes on so that its token is requested with its own scopes
     * (#271): no entry when no accepted scheme names a scope, otherwise one entry whose
     * {@code schemes} list holds each scheme that does, once, with the scopes of the first
     * alternative that names it, in declared order. Every name is escaped for a string literal
     * of the language and every item carries the {@code separator} that follows it.
     *
     * @param alternatives the security alternatives of one operation
     * @param literal escapes a name for the inside of a string literal of the language
     * @return an empty list, or one entry with the {@code schemes}
     */
    public static List<Map<String, Object>> scopedCalls(
            List<Map<String, Object>> alternatives, UnaryOperator<String> literal) {
        final Map<String, Map<String, Object>> byScheme = new LinkedHashMap<>();
        for (final Map<String, Object> alternative : alternatives) {
            final Object named = alternative.get("schemes");
            for (final Object item : named instanceof List ? (List<?>) named : List.of()) {
                final Map<?, ?> scheme = (Map<?, ?>) item;
                final String schemeId = (String) scheme.get("schemeId");
                final Object value = scheme.get("scopes");
                final List<?> declared = value instanceof List ? (List<?>) value : List.of();
                if (declared.isEmpty() || byScheme.containsKey(schemeId)) {
                    continue;
                }
                final List<Map<String, Object>> scopes = new ArrayList<>();
                for (final Object scope : declared) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("literal", literal.apply((String) scope));
                    entry.put("separator", scopes.size() + 1 < declared.size() ? ", " : "");
                    scopes.add(entry);
                }
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("schemeLiteral", literal.apply(schemeId));
                entry.put("scopes", scopes);
                entry.put("separator", ", ");
                byScheme.put(schemeId, entry);
            }
        }
        if (byScheme.isEmpty()) {
            return List.of();
        }
        final List<Map<String, Object>> schemes = new ArrayList<>(byScheme.values());
        schemes.getLast().put("separator", "");
        return List.of(Map.of("schemes", schemes));
    }

    /**
     * The counterpart of {@link #scopedCalls}: one empty entry when no accepted scheme names a
     * scope, for a template whose plain call is a line of its own.
     *
     * @param alternatives the security alternatives of one operation
     * @return one entry when no scheme names a scope, otherwise an empty list
     */
    public static List<Map<String, Object>> unscopedCalls(List<Map<String, Object>> alternatives) {
        return scopedCalls(alternatives, name -> name).isEmpty() ? List.of(Map.of()) : List.of();
    }

    /**
     * The OAuth scopes a Security Requirement Object declares for one of its schemes, in the
     * order the document lists them (#271). A scheme that declares none (an API key, an
     * HTTP scheme, or an OAuth scheme named with an empty list) yields an empty list, which the
     * authenticator answers with its configured scopes.
     *
     * @param requirement the requirement object that names the scheme
     * @param schemeId the scheme the requirement names
     * @return a new list of scope names; empty when the requirement declares none
     */
    public static List<String> requirementScopes(
            final io.swagger.v3.oas.models.security.SecurityRequirement requirement,
            final String schemeId) {
        final List<String> scopes = new ArrayList<>();
        final List<String> declared = requirement.get(schemeId);
        if (declared != null) {
            scopes.addAll(declared);
        }
        return scopes;
    }

    /**
     * The security schemes an operation accepts, in the order its own security block lists
     * them (F857). Core reassigns {@code authMethods} after {@code fromOperation} and lists them
     * in the order the components declare them, so the order the spec asks for is lost there; a
     * client that holds a credential per scheme needs it to pick the first accepted scheme it
     * holds a credential for.
     *
     * <p>The operation's own {@code security} wins; an operation that declares none inherits the
     * global one; {@code security: []} (on the operation, or inherited as an empty global
     * requirement) yields an empty list, meaning no credential is sent. Each requirement object
     * contributes its schemes in the order it names them, requirements are read in order, and a
     * scheme named twice (across alternatives, or in an AND group) is listed once, at its first
     * position. A scheme the client holds no credential for (not in the components, or of a type
     * the generator builds no authenticator for) is left out.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return one {@code schemeId} and {@code paramName} entry per accepted scheme, in order
     */
    public List<Map<String, Object>> securitySchemeOrder(
            final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> order = new ArrayList<>();
        if (requirements == null) {
            return order;
        }
        final Set<String> held = heldSchemes(spec);
        final Set<String> seen = new HashSet<>();
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null) {
                continue;
            }
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId) && seen.add(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("schemeId", schemeId);
                    entry.put("paramName", NamingConvention.CAMEL_CASE.apply(schemeId));
                    entry.put("snakeName", snakeName(schemeId));
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    order.add(entry);
                }
            }
        }
        return order;
    }

    /**
     * Puts the auth methods of an operation in the order its own security block names the schemes (F857). Core
     * lists them in the order the components declare them, but the first scheme an operation names that the client
     * holds supplies its credential. A method whose scheme is not in the order keeps its place after the others.
     *
     * @param methods the methods as core listed them, or null
     * @param order the {@link #securitySchemeOrder} entries of the operation
     * @return the methods in the operation's order, or the argument when there is nothing to order
     */
    @javax.annotation.Nullable
    public static List<org.openapitools.codegen.CodegenSecurity> inSchemeOrder(
            @javax.annotation.Nullable final List<org.openapitools.codegen.CodegenSecurity> methods,
            @javax.annotation.Nullable final List<Map<String, Object>> order) {
        if (methods == null || order == null) {
            return methods;
        }
        final List<String> names = new ArrayList<>();
        for (final Map<String, Object> entry : order) {
            names.add(String.valueOf(entry.get("schemeId")));
        }
        final int unlisted = names.size();
        final List<org.openapitools.codegen.CodegenSecurity> sorted = new ArrayList<>(methods);
        sorted.sort(java.util.Comparator.comparingInt(
                method -> names.contains(method.name) ? names.indexOf(method.name) : unlisted));
        return sorted;
    }

    /**
     * The alternatives of an operation's security block, each as the schemes it names together
     * (an AND group): every entry of the list is one requirement object, in order, holding
     * {@code schemes}, a list of {@code name} entries for the schemes the client holds a
     * credential for. A requirement that names two schemes yields one group of two, so a client
     * sends the credentials of both; a scheme the client holds no credential for is left out of its
     * group, and a group left empty is dropped. The same inheritance rules as {@link #securitySchemeOrder} apply.
     *
     * @param operation the operation being converted
     * @param spec the parsed document
     * @return the groups in the order the spec lists them; empty when there is none
     */
    public List<Map<String, Object>> securityGroups(final Operation operation, final OpenAPI spec) {
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation != null && operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (spec != null ? spec.getSecurity() : null);
        final List<Map<String, Object>> groups = new ArrayList<>();
        if (requirements == null) {
            return groups;
        }
        final Set<String> held = heldSchemes(spec);
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement :
                requirements) {
            if (requirement == null || requirement.isEmpty()) {
                continue;
            }
            final List<Map<String, Object>> names = new ArrayList<>();
            for (final String schemeId : requirement.keySet()) {
                if (held.contains(schemeId)) {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("name", schemeId);
                    entry.put("scopes", requirementScopes(requirement, schemeId));
                    names.add(entry);
                }
            }
            if (!names.isEmpty()) {
                final Map<String, Object> group = new LinkedHashMap<>();
                group.put("schemes", names);
                groups.add(group);
            }
        }
        return groups;
    }

    /**
     * One entry per distinct security scheme the client takes a credential for (F857), in the
     * order the components declare them: {@code schemeId}, the camel-case {@code paramName} the
     * client names the credential by, and the {@code className} of the authenticator that
     * serves it. Schemes the generator builds no authenticator for are left out.
     *
     * @param spec the parsed document
     * @return the client-level schemes; empty when the document declares none
     */
    public List<Map<String, Object>> schemeCredentials(final OpenAPI spec) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (spec == null
                || spec.getComponents() == null
                || spec.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final Map.Entry<String, SecurityScheme> entry :
                spec.getComponents().getSecuritySchemes().entrySet()) {
            final SchemeAuthSpec authSpec =
                    securitySchemeSpecs.primary(entry.getKey(), entry.getValue(), false);
            if (authSpec == null) {
                continue;
            }
            final Map<String, Object> scheme = new LinkedHashMap<>();
            scheme.put("schemeId", entry.getKey());
            scheme.put("paramName", NamingConvention.CAMEL_CASE.apply(entry.getKey()));
            scheme.put("snakeName", snakeName(entry.getKey()));
            scheme.put(
                    "className",
                    authSpec.schemeClass() + authSpec.oauthSuffix() + "Authenticator");
            out.add(scheme);
        }
        return out;
    }

    /**
     * Lists every security scheme that declares a {@code description}, in component order, for the
     * README and SKILLS sections that describe the credentials. The text is plain: HTML entities
     * are decoded, as for the other documentation text of the document.
     *
     * @param spec the parsed document
     * @return one {@code schemeId} and {@code description} entry per described scheme; empty when
     *     no scheme declares a description
     */
    public List<Map<String, Object>> schemeDescriptions(final OpenAPI spec) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (spec == null
                || spec.getComponents() == null
                || spec.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final Map.Entry<String, SecurityScheme> entry :
                spec.getComponents().getSecuritySchemes().entrySet()) {
            final SecurityScheme scheme = entry.getValue();
            if (scheme == null || scheme.getDescription() == null) {
                continue;
            }
            final String text = SpecProse.unescape(scheme.getDescription()).strip();
            if (text.isEmpty()) {
                continue;
            }
            final Map<String, Object> described = new LinkedHashMap<>();
            described.put("schemeId", entry.getKey());
            described.put("description", text);
            out.add(described);
        }
        return out;
    }

    /** The snake-case spelling of the argument that takes the credential of a scheme. */
    private static String snakeName(String schemeId) {
        return NamingConvention.SNAKE_CASE.apply(NamingConvention.CAMEL_CASE.apply(schemeId));
    }
}
