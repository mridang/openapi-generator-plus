package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;
import org.openapitools.codegen.model.ModelMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides which operations get a paged method and how that method pages, the same way for every language. The
 * {@code paginationOverrides} option comes first, then a vendor hint, then inference from the names of the query
 * parameters and of the response properties. An operation that cannot be paged gets one log line that names it
 * and says why.
 */
public final class PaginationDetector {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaginationDetector.class);

    /** Request parameter names of a token cursor, compared without case, {@code _} and {@code -}. */
    private static final Set<String> PAGINATION_TOKEN_REQUEST = Set.of(
            "cursor", "after", "pagetoken", "nexttoken", "continuationtoken", "marker");

    /** Response property names of a next-page token, compared without case, {@code _} and {@code -}. */
    private static final Set<String> PAGINATION_TOKEN_RESPONSE = Set.of(
            "nextcursor", "nextpagetoken", "nexttoken", "nextmarker", "nextcontinuationtoken",
            "continuationtoken", "next");

    /** Tier 2: the id-cursor request parameters, compared like the token names. */
    private static final Set<String> PAGINATION_ID_REQUEST = Set.of("startingafter", "afterid", "after");

    /** Tier 2: the response properties that carry the id of the last item, the next cursor. */
    private static final Set<String> PAGINATION_ID_RESPONSE = Set.of("lastid", "nextcursor");

    /** Tier 4: the offset request parameter. */
    private static final Set<String> PAGINATION_OFFSET_REQUEST = Set.of("offset");

    /** Tier 4: the page request parameter of page-number paging. */
    private static final Set<String> PAGINATION_PAGE_REQUEST = Set.of("page");

    /** Tier 4: the limit parameter of offset paging. */
    private static final Set<String> PAGINATION_LIMIT = Set.of("limit");

    /** Tier 4: the page-size parameters of page-number paging. */
    private static final Set<String> PAGINATION_PAGE_SIZE = Set.of("perpage", "pagesize", "size", "limit");

    /** Tiers 2 and 4: the boolean response property that says whether a further page exists. */
    private static final Set<String> PAGINATION_HAS_MORE = Set.of("hasmore");

    /** Tier 5: the next-URL response property names, besides a string with format uri or uri-reference. */
    private static final Set<String> PAGINATION_NEXT_URL = Set.of("nexturl", "nexturi", "nextlink");

    /** The styles an override may name. */
    private static final Set<String> PAGINATION_STYLES = Set.of("token", "link", "offset", "page", "id", "body");

    private final String mode;

    /** Operation id to an explicit model, or {@code none}. */
    private final Map<String, Object> overrides;

    /** The skip reasons already logged, so the two passes over an operation log each one once. */
    private final Set<String> logged = new HashSet<>();

    /** The component models by class name, so a response that is a reference can be read. */
    private final Map<String, CodegenModel> models = new HashMap<>();

    /** The list last captured, with its size and ends, so that the same list is not read again for each tag. */
    @Nullable private List<ModelMap> capturedList;
    private int capturedSize = -1;
    @Nullable private ModelMap capturedFirst;
    @Nullable private ModelMap capturedLast;

    private PaginationDetector(String mode, Map<String, Object> overrides) {
        this.mode = mode;
        this.overrides = overrides;
    }

    /**
     * Creates the detector of one generation from its two options.
     *
     * @param switchValue the {@code pagination} option, {@code auto} or {@code off}, or null for {@code auto}
     * @param raw the {@code paginationOverrides} option, a map or its JSON text, or null
     * @return the detector
     * @throws IllegalArgumentException when either option cannot be read
     */
    @SuppressWarnings("unchecked")
    public static PaginationDetector fromOptions(@Nullable Object switchValue, @Nullable Object raw) {
        String mode = switchValue == null ? "auto" : switchValue.toString().trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("off")) {
            throw new IllegalArgumentException("pagination must be auto or off: " + switchValue);
        }
        if (raw == null || raw.toString().isBlank()) {
            return new PaginationDetector(mode, Map.of());
        }
        try {
            Object parsed = raw instanceof Map ? raw : new ObjectMapper().readValue(raw.toString(), Map.class);
            return new PaginationDetector(mode, new HashMap<>((Map<String, Object>) parsed));
        } catch (IOException | ClassCastException e) {
            throw new IllegalArgumentException(
                    "paginationOverrides must be a JSON object that maps an operation id to none or to"
                            + " {style, requestParam, responseProperty, itemsProperty}: " + raw, e);
        }
    }

    /** The global switch as normalised: {@code auto} or {@code off}. */
    public String mode() {
        return mode;
    }

    /**
     * Remembers the component models, so a response that is a reference can be read. The generator hands
     * over the same list for every tag, so a list that is the one captured last, with the same size and the
     * same first and last entry, is not read again.
     *
     * @param allModels the models of the document, or null
     */
    @SuppressWarnings("ReferenceEquality")
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "only the identity of the list is compared")
    public void capture(@Nullable List<ModelMap> allModels) {
        if (allModels == null) {
            return;
        }
        final ModelMap first = allModels.isEmpty() ? null : allModels.get(0);
        final ModelMap last = allModels.isEmpty() ? null : allModels.get(allModels.size() - 1);
        if (allModels == capturedList && allModels.size() == capturedSize
                && first == capturedFirst && last == capturedLast) {
            return;
        }
        capturedList = allModels;
        capturedSize = allModels.size();
        capturedFirst = first;
        capturedLast = last;
        for (ModelMap m : allModels) {
            CodegenModel model = m == null ? null : m.getModel();
            if (model != null && model.classname != null) {
                models.put(model.classname, model);
            }
        }
    }

    /**
     * Decides how an operation is paged. The answer depends only on the operation as it stands and on the
     * captured models, so it can be asked again after a parameter was retyped.
     *
     * @param op the operation
     * @param body the decided request body of the operation
     * @return the paging, or null when the operation gets no paged method
     */
    @Nullable
    public DecidedPagination decide(CodegenOperation op, DecidedBody body) {
        if (!mode.equals("auto")) {
            return null;
        }
        String id = op.operationId;
        Object override = overrides.containsKey(id)
                ? overrides.get(id)
                : op.operationIdOriginal == null ? null : overrides.get(op.operationIdOriginal);
        if (override instanceof String && ((String) override).equalsIgnoreCase("none")) {
            return null;
        }
        try {
            PaginationPlan plan = planPagination(op, override);
            return plan == null ? null : resolve(op, body, plan);
        } catch (NotPaged skipped) {
            if (logged.add(id + ": " + skipped.getMessage())) {
                LOGGER.info("Operation {} gets no paged method: {}", id, skipped.getMessage());
            }
            return null;
        }
    }

    /** What the detector settled on for one operation: a style and the names it reads. */
    private static final class PaginationPlan {
        private final String style;
        @Nullable private final String requestParam;
        @Nullable private final String responseProperty;
        @Nullable private final String itemsProperty;
        @Nullable private final String hasMoreProperty;
        private final String source;

        PaginationPlan(String style, @Nullable String requestParam, @Nullable String responseProperty,
                @Nullable String itemsProperty, @Nullable String hasMoreProperty, String source) {
            this.style = style;
            this.requestParam = requestParam;
            this.responseProperty = responseProperty;
            this.itemsProperty = itemsProperty;
            this.hasMoreProperty = hasMoreProperty;
            this.source = source;
        }

        String style() { return style; }
        @Nullable String requestParam() { return requestParam; }
        @Nullable String responseProperty() { return responseProperty; }
        @Nullable String itemsProperty() { return itemsProperty; }
        @Nullable String hasMoreProperty() { return hasMoreProperty; }
        String source() { return source; }
    }

    /** Why an operation is not paged, thrown inside the detector and logged once by its caller. */
    private static final class NotPaged extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotPaged(String reason) {
            super(reason, null, false, false);
        }
    }

    /** The plan for an operation: the override, else a vendor hint, else inference; null when no signal. */
    @SuppressWarnings("unchecked")
    @Nullable
    private PaginationPlan planPagination(CodegenOperation op, @Nullable Object override) {
        if (override != null) {
            if (!(override instanceof Map)) {
                throw new NotPaged("its override is neither none nor an object");
            }
            final Map<String, Object> o = (Map<String, Object>) override;
            final String style = String.valueOf(o.get("style")).toLowerCase(Locale.ROOT);
            if (!PAGINATION_STYLES.contains(style)) {
                throw new NotPaged("its override names the style " + o.get("style")
                        + ", and only token, link, offset, page, id and body are supported");
            }
            return new PaginationPlan(style, text(o.get("requestParam")), text(o.get("responseProperty")),
                    text(o.get("itemsProperty")), text(o.get("hasMoreProperty")), "override");
        }
        final PaginationPlan hint = paginationHint(op);
        if (hint != null) {
            return hint;
        }
        return inferPagination(op);
    }

    @Nullable
    private static String text(@Nullable Object value) {
        return value == null ? null : value.toString();
    }

    /** Strips the path prefix a vendor hint puts before a name; a nested path is not supported. */
    @Nullable
    private static String hintName(@Nullable Object value) {
        if (value == null) {
            return null;
        }
        String s = value.toString().trim();
        for (final String prefix : new String[] {"$request.query.", "$request.", "$response.body.", "$response.", "$."}) {
            if (s.startsWith(prefix)) {
                s = s.substring(prefix.length());
                break;
            }
        }
        return s.isEmpty() || s.contains(".") || s.contains("[") ? null : s;
    }

    /**
     * Reads {@code x-fern-pagination} and {@code x-speakeasy-pagination} (the cursor type only) into a
     * plan. A hint of another style is left for the tier that ships it and has no effect now.
     */
    @SuppressWarnings("unchecked")
    @Nullable
    private PaginationPlan paginationHint(CodegenOperation op) {
        if (op.vendorExtensions == null) {
            return null;
        }
        final Object fern = op.vendorExtensions.get("x-fern-pagination");
        if (fern instanceof Map) {
            final Map<String, Object> f = (Map<String, Object>) fern;
            if (f.containsKey("cursor") && f.containsKey("next_cursor")) {
                final String results = hintName(f.get("results"));
                return new PaginationPlan("token", hintName(f.get("cursor")), hintName(f.get("next_cursor")),
                        results, null, "hint");
            }
            LOGGER.info("Operation {} carries an x-fern-pagination hint of a style that is not supported yet;"
                    + " it is ignored", op.operationId);
        }
        final Object speakeasy = op.vendorExtensions.get("x-speakeasy-pagination");
        if (speakeasy instanceof Map) {
            final Map<String, Object> s = (Map<String, Object>) speakeasy;
            if ("cursor".equals(s.get("type")) && s.get("outputs") instanceof Map) {
                final Map<String, Object> outputs = (Map<String, Object>) s.get("outputs");
                String request = null;
                if (s.get("inputs") instanceof List) {
                    for (final Object input : (List<Object>) s.get("inputs")) {
                        if (input instanceof Map && "cursor".equals(((Map<String, Object>) input).get("type"))) {
                            request = text(((Map<String, Object>) input).get("name"));
                        }
                    }
                }
                return new PaginationPlan("token", request, hintName(outputs.get("nextCursor")),
                        hintName(outputs.get("results")), null, "hint");
            }
            LOGGER.info("Operation {} carries an x-speakeasy-pagination hint of a style that is not supported"
                    + " yet; it is ignored", op.operationId);
        }
        return null;
    }

    private static String pagingKey(@Nullable String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }

    /**
     * Infers the style from names alone (design 4.2, D129): tier 1 (a token cursor), tier 2 (an id
     * cursor with a has_more flag), tier 3 (a declared {@code Link} header), tier 4 (offset and limit,
     * or page and a page size) and tier 5 (a next URL in the body). Every style that matches counts;
     * two matches make the operation ambiguous, so it is not paged. Returns null when the operation
     * shows no signal of any style; throws when it shows one that cannot be followed, so the log says why.
     */
    @Nullable
    private PaginationPlan inferPagination(CodegenOperation op) {
        final List<CodegenParameter> tokenRequest = queryNamed(op, PAGINATION_TOKEN_REQUEST);
        final List<CodegenParameter> idRequest = queryNamed(op, PAGINATION_ID_REQUEST);
        final List<CodegenParameter> offsetRequest = queryNamed(op, PAGINATION_OFFSET_REQUEST);
        final List<CodegenParameter> pageRequest = queryNamed(op, PAGINATION_PAGE_REQUEST);
        final boolean limitParam = !queryNamed(op, PAGINATION_LIMIT).isEmpty();
        final boolean pageSizeParam = !queryNamed(op, PAGINATION_PAGE_SIZE).isEmpty();
        final CodegenResponse success = successResponse(op);
        final CodegenProperty schema = jsonSchema(success);
        final List<CodegenProperty> props = schema == null || schema.isArray ? List.of() : propertiesOf(schema);
        final List<CodegenProperty> tokenResponse = namedProperties(props, PAGINATION_TOKEN_RESPONSE);
        final List<CodegenProperty> idResponse = namedProperties(props, PAGINATION_ID_RESPONSE);
        final List<CodegenProperty> hasMore = booleanNamed(props, PAGINATION_HAS_MORE);
        final List<CodegenProperty> nextUrl = nextUrlProperties(props);
        final String hasMoreName = hasMore.isEmpty() ? null : hasMore.get(0).baseName;
        final boolean link = success != null && declaresLink(success);
        final boolean noCursorRequest = tokenRequest.isEmpty() && idRequest.isEmpty()
                && offsetRequest.isEmpty() && pageRequest.isEmpty();
        final List<PaginationPlan> matches = new ArrayList<>();
        if (link) {
            matches.add(new PaginationPlan("link", null, null, null, null, "inference"));
        }
        if (!tokenRequest.isEmpty() && !tokenResponse.isEmpty()) {
            requireOne(tokenRequest, "it has more than one cursor query parameter candidate");
            requireOne(tokenResponse, "its response has more than one next-cursor property candidate");
            matches.add(new PaginationPlan("token", tokenRequest.get(0).baseName,
                    tokenResponse.get(0).baseName, null, null, "inference"));
        }
        if (!idRequest.isEmpty() && !idResponse.isEmpty() && !hasMore.isEmpty()) {
            requireOne(idRequest, "it has more than one id cursor query parameter candidate");
            requireOne(idResponse, "its response has more than one last-id property candidate");
            matches.add(new PaginationPlan("id", idRequest.get(0).baseName, idResponse.get(0).baseName,
                    null, hasMoreName, "inference"));
        }
        if (!offsetRequest.isEmpty() && limitParam) {
            requireOne(offsetRequest, "it has more than one offset query parameter candidate");
            matches.add(new PaginationPlan("offset", offsetRequest.get(0).baseName, null, null, hasMoreName,
                    "inference"));
        }
        if (!pageRequest.isEmpty() && pageSizeParam) {
            requireOne(pageRequest, "it has more than one page query parameter candidate");
            matches.add(new PaginationPlan("page", pageRequest.get(0).baseName, null, null, hasMoreName,
                    "inference"));
        }
        if (noCursorRequest && !nextUrl.isEmpty()) {
            requireOne(nextUrl, "its response has more than one next-URL property candidate");
            matches.add(new PaginationPlan("body", null, nextUrl.get(0).baseName, null, null, "inference"));
        }
        if (matches.isEmpty()) {
            if (!tokenRequest.isEmpty() || !tokenResponse.isEmpty()) {
                throw new NotPaged(tokenRequest.isEmpty()
                        ? "it returns a next-cursor property but takes no cursor query parameter"
                        : "it takes a cursor query parameter but its response has no next-cursor property");
            }
            return null;
        }
        if (matches.size() > 1) {
            final List<String> names = new ArrayList<>();
            for (final PaginationPlan match : matches) {
                names.add(match.style());
            }
            throw new NotPaged("it matches more than one style (" + String.join(", ", names) + ")");
        }
        return matches.get(0);
    }

    /** The query parameters whose names are in the set, compared without case, {@code _} and {@code -}. */
    private static List<CodegenParameter> queryNamed(CodegenOperation op, Set<String> names) {
        final List<CodegenParameter> found = new ArrayList<>();
        if (op.queryParams != null) {
            for (final CodegenParameter p : op.queryParams) {
                if (names.contains(pagingKey(p.baseName))) {
                    found.add(p);
                }
            }
        }
        return found;
    }

    /** The properties whose names are in the set, compared without case, {@code _} and {@code -}. */
    private static List<CodegenProperty> namedProperties(List<CodegenProperty> props, Set<String> names) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : props) {
            if (names.contains(pagingKey(p.baseName))) {
                found.add(p);
            }
        }
        return found;
    }

    /** The boolean properties whose names are in the set. */
    private static List<CodegenProperty> booleanNamed(List<CodegenProperty> props, Set<String> names) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : namedProperties(props, names)) {
            if (p.isBoolean) {
                found.add(p);
            }
        }
        return found;
    }

    /**
     * The next-URL candidates of a body (tier 5): a string named next_url, next_uri, nextlink or next_link,
     * optional or nullable only. A format-only uri property is not enough: many response models carry one
     * (a homepage, for instance), so it would page them by accident.
     */
    private static List<CodegenProperty> nextUrlProperties(List<CodegenProperty> props) {
        final List<CodegenProperty> found = new ArrayList<>();
        for (final CodegenProperty p : props) {
            final boolean named = p.isString && PAGINATION_NEXT_URL.contains(pagingKey(p.baseName));
            if (named && (!p.required || p.isNullable)) {
                found.add(p);
            }
        }
        return found;
    }

    private static void requireOne(List<?> candidates, String reason) {
        if (candidates.size() > 1) {
            throw new NotPaged(reason);
        }
    }

    /** The property of an object schema with the given name, or null. */
    @Nullable
    private CodegenProperty propertyNamed(CodegenProperty schema, @Nullable String name) {
        if (name == null) {
            return null;
        }
        for (final CodegenProperty p : propertiesOf(schema)) {
            if (p.baseName.equals(name)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Checks a plan against the operation (design 4.2 rules 1 to 5) and returns the map the templates
     * read; throws {@link NotPaged} with the reason when the operation cannot be paged.
     */
    private DecidedPagination resolve(CodegenOperation op, DecidedBody requestBody, PaginationPlan plan) {
        if (!"GET".equalsIgnoreCase(op.httpMethod)) {
            throw new NotPaged("it is not a GET operation");
        }
        if (op.servers != null && !op.servers.isEmpty()) {
            throw new NotPaged("it declares servers of its own");
        }
        if (DecidedStream.excludesPagination(op, requestBody)) {
            throw new NotPaged("it is streamed");
        }
        final CodegenResponse success = successResponse(op);
        final CodegenProperty schema = jsonSchema(success);
        if (schema == null) {
            throw new NotPaged("it does not have exactly one 2xx response with a JSON body");
        }
        final String style = plan.style();
        final boolean link = style.equals("link");
        final boolean body = style.equals("body");
        final boolean integerCursor = style.equals("offset") || style.equals("page");
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("style", style);
        m.put("isToken", style.equals("token"));
        m.put("isLink", link);
        m.put("isOffset", style.equals("offset"));
        m.put("isPage", style.equals("page"));
        m.put("isId", style.equals("id"));
        m.put("isBody", body);
        m.put("isUrlPaged", link || body);
        m.put("source", plan.source());
        CodegenProperty items = null;
        if (schema.isArray) {
            if (!link) {
                throw new NotPaged("its response body is an array and a cursor or a next URL needs an object");
            }
            items = schema;
            m.put("itemsFromBody", true);
        } else {
            final List<CodegenProperty> arrays = new ArrayList<>();
            for (final CodegenProperty p : propertiesOf(schema)) {
                if (p.isArray) {
                    arrays.add(p);
                }
            }
            if (plan.itemsProperty() != null) {
                for (final CodegenProperty p : arrays) {
                    if (p.baseName.equals(plan.itemsProperty())) {
                        items = p;
                    }
                }
                if (items == null) {
                    throw new NotPaged("its response has no array property " + plan.itemsProperty());
                }
            } else if (arrays.size() == 1) {
                items = arrays.get(0);
            } else {
                throw new NotPaged(arrays.isEmpty()
                        ? "its response has no array property"
                        : "its response has more than one array property");
            }
            m.put("itemsFromBody", false);
            m.put("itemsProperty", items.baseName);
            m.put("itemsPropertyName", items.name);
            m.put("itemsPropertyGetter", items.getter);
        }
        if (items.items == null) {
            throw new NotPaged("its item list has no item type");
        }
        m.put("itemType", items.items.dataType);
        m.put("itemModel", items.items.isModel || items.items.isEnumRef ? items.items.complexType : null);
        if (link) {
            return new DecidedPagination(m);
        }
        if (body) {
            final CodegenProperty next = propertyNamed(schema, plan.responseProperty());
            if (next == null) {
                throw new NotPaged("its response has no property " + plan.responseProperty());
            }
            m.put("nextUrlProperty", next.baseName);
            m.put("nextUrlPropertyName", next.name);
            m.put("nextUrlPropertyGetter", next.getter);
            m.put("nextUrlIsUri", next.isUri);
            return new DecidedPagination(m);
        }
        CodegenParameter cursor = null;
        if (op.queryParams != null) {
            for (final CodegenParameter p : op.queryParams) {
                if (p.baseName.equals(plan.requestParam())) {
                    cursor = p;
                }
            }
        }
        if (cursor == null) {
            throw new NotPaged("it has no query parameter " + plan.requestParam());
        }
        if (cursor.required) {
            throw new NotPaged("its cursor parameter " + cursor.baseName + " is required");
        }
        m.put("requestParam", cursor.baseName);
        m.put("requestParamName", cursor.paramName);
        m.put("cursorType", cursor.dataType);
        if (integerCursor) {
            if (!cursor.isInteger) {
                throw new NotPaged("its " + style + " parameter " + cursor.baseName + " is not a 32-bit integer");
            }
            m.put("cursorIsString", false);
        } else {
            final CodegenProperty next = propertyNamed(schema, plan.responseProperty());
            if (next == null) {
                throw new NotPaged("its response has no property " + plan.responseProperty());
            }
            final boolean strings = cursor.isString && next.isString;
            final boolean integers = (cursor.isInteger || cursor.isLong) && (next.isInteger || next.isLong);
            if (!strings && !integers) {
                throw new NotPaged("its cursor parameter " + cursor.baseName + " and its response property "
                        + next.baseName + " are not both strings or both integers");
            }
            m.put("cursorIsString", strings);
            m.put("responseProperty", next.baseName);
            m.put("responsePropertyName", next.name);
            m.put("responsePropertyGetter", next.getter);
        }
        final CodegenProperty more = propertyNamed(schema, plan.hasMoreProperty());
        if (plan.hasMoreProperty() != null && (more == null || !more.isBoolean)) {
            throw new NotPaged("its has_more property " + plan.hasMoreProperty() + " is not a boolean");
        }
        if (style.equals("id") && more == null) {
            throw new NotPaged("it has no boolean has_more property, so its end cannot be told");
        }
        m.put("hasHasMore", more != null);
        if (more != null) {
            m.put("hasMoreProperty", more.baseName);
            m.put("hasMorePropertyName", more.name);
            m.put("hasMorePropertyGetter", more.getter);
        }
        return new DecidedPagination(m);
    }

    /** The one 2xx response, or null when the operation has none or several. */
    @Nullable
    private static CodegenResponse successResponse(CodegenOperation op) {
        CodegenResponse found = null;
        if (op.responses != null) {
            for (final CodegenResponse r : op.responses) {
                if (r != null && r.code != null && r.code.startsWith("2")) {
                    if (found != null) {
                        return null;
                    }
                    found = r;
                }
            }
        }
        return found;
    }

    /** The schema of the one JSON body of a response, or null when there is none or several. */
    @Nullable
    private static CodegenProperty jsonSchema(@Nullable CodegenResponse r) {
        if (r == null || r.getContent() == null) {
            return null;
        }
        CodegenProperty found = null;
        for (final Map.Entry<String, CodegenMediaType> e : r.getContent().entrySet()) {
            final String mt = DecidedStream.baseMediaType(e.getKey());
            if (mt.equals("application/json") || mt.endsWith("+json")) {
                if (found != null || e.getValue() == null) {
                    return null;
                }
                found = e.getValue().getSchema();
            }
        }
        return found;
    }

    private static boolean declaresLink(CodegenResponse r) {
        if (r.headers != null) {
            for (final CodegenProperty h : r.headers) {
                if (h != null && "link".equalsIgnoreCase(h.baseName)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The properties of an object schema, read from the schema itself or from its component model. */
    private List<CodegenProperty> propertiesOf(CodegenProperty schema) {
        if (schema.vars != null && !schema.vars.isEmpty()) {
            return schema.vars;
        }
        final CodegenModel model = models.get(schema.complexType != null ? schema.complexType : schema.dataType);
        if (model == null) {
            return List.of();
        }
        return model.allVars != null && !model.allVars.isEmpty()
                ? model.allVars
                : model.vars == null ? List.of() : model.vars;
    }
}
