package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.SpecVersion;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;

/**
 * Replaces every local {@code $ref} that points inside a component, such as
 * {@code #/components/schemas/Order/properties/status} or
 * {@code #/components/responses/Conflict/content/application~1json/schema}, with a copy of its
 * target. The generators resolve a reference by the last segment of its pointer, which names a
 * component only when the pointer is {@code #/components/<kind>/<name>}; a deeper one would be
 * read as an untyped value or as an unrelated component.
 *
 * <p>References inside the copy are resolved in turn, and keywords written beside the reference
 * win over the target's. A target that contains a reference to itself cannot be copied, so it
 * becomes a component schema of its own and the references name that. A pointer that names
 * nothing is left as it is.
 */
public class InlineDeepReferencesRule implements CustomNormalizationRule {
    private static final Pattern NON_IDENTIFIER = Pattern.compile("[^A-Za-z0-9]");

    private static final String REF = "$ref";
    private static final String SCHEMAS = "#/components/schemas/";
    private static final Pattern COMPONENT = Pattern.compile("#/components/[^/]+/[^/]+");

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        final ObjectMapper mapper =
                SpecVersion.V31.equals(openAPI.getSpecVersion()) ? Json31.mapper() : Json.mapper();
        final JsonNode document = mapper.valueToTree(openAPI);
        if (document.findValuesAsText(REF).stream().noneMatch(InlineDeepReferencesRule::isDeep)) {
            return;
        }
        final Inliner inliner = new Inliner(document, logger);
        final JsonNode resolved = inliner.resolve(document.deepCopy());
        try {
            if (resolved.has("components") || !inliner.hoisted.isEmpty()) {
                final ObjectNode components = resolved.has("components")
                        ? (ObjectNode) resolved.get("components") : mapper.createObjectNode();
                if (!inliner.hoisted.isEmpty()) {
                    final ObjectNode schemas = components.has("schemas")
                            ? (ObjectNode) components.get("schemas") : components.putObject("schemas");
                    inliner.hoisted.forEach(schemas::set);
                }
                openAPI.setComponents(mapper.treeToValue(components, Components.class));
            }
            if (resolved.has("paths")) {
                openAPI.setPaths(mapper.treeToValue(resolved.get("paths"), Paths.class));
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A reference into a component could not be resolved", e);
        }
    }

    static boolean isDeep(String ref) {
        return ref.startsWith("#/components/") && !COMPONENT.matcher(ref).matches();
    }

    /** One run over one document: the targets are read from the document as it was. */
    private static final class Inliner {
        private final JsonNode document;
        private final Logger logger;
        private final Deque<String> open = new ArrayDeque<>();
        private final Map<String, String> cyclic = new HashMap<>();
        private final Map<String, JsonNode> hoisted = new java.util.LinkedHashMap<>();

        Inliner(JsonNode document, Logger logger) {
            this.document = document;
            this.logger = logger;
        }

        JsonNode resolve(JsonNode node) {
            if (node.isArray()) {
                for (int i = 0; i < node.size(); i++) {
                    ((com.fasterxml.jackson.databind.node.ArrayNode) node).set(i, resolve(node.get(i)));
                }
                return node;
            }
            if (!node.isObject()) {
                return node;
            }
            final ObjectNode object = (ObjectNode) node;
            final JsonNode ref = object.get(REF);
            if (ref != null && ref.isTextual() && isDeep(ref.asText())) {
                return replace(object, ref.asText());
            }
            final List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                object.set(name, resolve(object.get(name)));
            }
            return object;
        }

        private JsonNode replace(ObjectNode reference, String ref) {
            if (open.contains(ref) || cyclic.containsKey(ref)) {
                return reference.objectNode().put(REF, SCHEMAS + cyclic.computeIfAbsent(ref, this::componentName));
            }
            final JsonNode target = document.at(pointerOf(ref));
            if (target.isMissingNode() || !target.isObject()) {
                logger.warn("Spec warning: the reference {} points at nothing in the document.", ref);
                return reference;
            }
            open.push(ref);
            final JsonNode copy = resolve(target.deepCopy());
            open.pop();
            final String name = cyclic.get(ref);
            if (name != null) {
                hoisted.put(name, copy);
                return reference.objectNode().put(REF, SCHEMAS + name);
            }
            final ObjectNode merged = (ObjectNode) copy;
            reference.properties().forEach(sibling -> {
                if (!REF.equals(sibling.getKey())) {
                    merged.set(sibling.getKey(), sibling.getValue());
                }
            });
            return merged;
        }

        /** A free component name made of the pointer's last two names. */
        private String componentName(String ref) {
            final String[] segments = ref.substring("#/components/".length()).split("/", -1);
            final StringBuilder base = new StringBuilder(decode(segments[1]));
            final String last = NON_IDENTIFIER.matcher(decode(segments[segments.length - 1])).replaceAll("");
            if (!last.isEmpty()) {
                base.append(last.substring(0, 1).toUpperCase(Locale.ROOT)).append(last.substring(1));
            }
            String name = base.toString();
            for (int n = 2; document.at("/components/schemas").has(name) || cyclic.containsValue(name); n++) {
                name = base.toString() + n;
            }
            return name;
        }

        private static JsonPointer pointerOf(String ref) {
            return JsonPointer.compile(URLDecoder.decode(
                    ref.substring(1).replace("+", "%2B"), StandardCharsets.UTF_8));
        }

        private static String decode(String segment) {
            return segment.replace("~1", "/").replace("~0", "~");
        }
    }
}
