package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;

/**
 * The lists the logicless templates of the Java supporting files loop over, read as {@code
 * javaFiles}. Every answer is read from the template data when it is asked for.
 */
public final class JavaFilesView {

    private final Map<String, Object> data;
    private final Map<String, Object> properties;
    private final DocText docText;

    JavaFilesView(Map<String, Object> data, Map<String, Object> properties, DocText docText) {
        this.data = data;
        this.properties = properties;
        this.docText = docText;
    }

    private @Nullable Object value(String key) {
        final Object own = data.get(key);
        return own != null ? own : properties.get(key);
    }




    private List<Object> present(String key) {
        final Object found = value(key);
        return OptionalBlock.isSet(found) ? List.of(found) : List.of();
    }

    private List<?> rows(String key) {
        final Object found = value(key);
        return found instanceof List ? (List<?>) found : List.of();
    }

    private static String literal(@Nullable Object text) {
        return JavaModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(text));
    }

    private static String unescaped(@Nullable Object text) {
        return DocText.Unescape.DOUBLE_QUOTED.apply(String.valueOf(text));
    }

    /** A set text as a quoted Java literal, or {@code null} when it is not set. */
    private static String quoted(@Nullable Object text) {
        return OptionalBlock.isSet(text) ? "\"" + literal(unescaped(text)) + "\"" : "null";
    }

    /** A set name as a quoted Java literal, or {@code null} when it is not set. */
    private static String quotedName(@Nullable Object name) {
        return OptionalBlock.isSet(name) ? "\"" + literal(name) + "\"" : "null";
    }






    /** The headers that carry an API key. */
    public List<?> apiKeyHeaders() {
        return rows("apiKeyHeaderNames");
    }

    /** One item when a header carries an API key, holding all of them. */
    public List<Map<String, Object>> apiKeyHeaderSets() {
        if (!OptionalBlock.isSet(value("hasApiKeyHeaderNames"))) {
            return List.of();
        }
        final List<Map<String, Object>> names = new ArrayList<>();
        for (final Object header : apiKeyHeaders()) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) header).forEach((key, item) -> row.put(String.valueOf(key), item));
            row.put("end", names.size() == apiKeyHeaders().size() - 1 ? "" : ",");
            names.add(row);
        }
        return List.of(Map.of("names", names));
    }




    /** The description of the package, when the document has one. */
    public List<String> descriptions() {
        final Object description = value("appDescription");
        return OptionalBlock.isSet(description) ? List.of(unescaped(description)) : List.of();
    }


    /** The homepage, when one is configured. */
    public List<Object> homepages() {
        return xml("homepageUrl");
    }

    /** The repository, when one is configured. */
    public List<Object> repositories() {
        return xml("repositoryUrl");
    }

    /** The issue tracker, when one is configured. */
    public List<Object> issueTrackers() {
        return xml("issueTrackerUrl");
    }

    /** The organization of the document's contact, when it names one. */
    public List<Map<String, Object>> organizations() {
        final Object name = value("infoContactName");
        if (!OptionalBlock.isSet(name)) {
            return List.of();
        }
        return List.of(Map.of("name", DocText.Escape.XML.apply(String.valueOf(name)), "urls", xml("infoContactUrl")));
    }

    /** One item when authors are configured, holding all of them. */
    public List<Map<String, Object>> developerBlocks() {
        final List<Map<String, Object>> authors = new ArrayList<>();
        for (final Object author : rows("authorList")) {
            final Object name = author instanceof Map ? ((Map<?, ?>) author).get("name") : author;
            authors.add(Map.of("name", DocText.Escape.XML.apply(String.valueOf(name))));
        }
        return authors.isEmpty() ? List.of() : List.of(Map.of("developers", authors));
    }

    /** A configured text as the content of an XML element, or no item when it is not configured. */
    private List<Object> xml(String key) {
        final List<Object> texts = new ArrayList<>();
        present(key).forEach(text -> texts.add(DocText.Escape.XML.apply(String.valueOf(text))));
        return texts;
    }

    private List<Map<?, ?>> groupRows() {
        final List<Map<?, ?>> out = new ArrayList<>();
        final Object info = value("apiInfo");
        if (info instanceof Map) {
            final Object apis = ((Map<?, ?>) info).get("apis");
            if (apis instanceof List) {
                for (final Object api : (List<?>) apis) {
                    final Object operations = ((Map<?, ?>) api).get("operations");
                    if (operations instanceof Map) {
                        out.add((Map<?, ?>) operations);
                    }
                }
            }
        }
        return out;
    }

    /** The API groups of the client, in order. */
    public List<Map<?, ?>> groups() {
        return groupRows();
    }

    /** The API groups of the client, each with how its interface lists every operation. */
    public List<Map<String, Object>> groupListings() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<?, ?> group : groupRows()) {
            final Map<String, Object> row = new HashMap<>();
            group.forEach((key, item) -> row.put(String.valueOf(key), item));
            final List<Map<String, Object>> listed = new ArrayList<>();
            final Object operations = group.get("operation");
            for (final Object operation : operations instanceof List ? (List<?>) operations : List.of()) {
                listed.add(listing((CodegenOperation) operation));
            }
            row.put("listings", listed);
            out.add(row);
        }
        return out;
    }

    static Map<String, Object> listing(CodegenOperation operation) {
        final Object decorators = operation.vendorExtensions.get("op");
        final Map<?, ?> op = decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
        final boolean streamOnly = OptionalBlock.isSet(op.get("streamOnly"));
        final Map<String, Object> row = new HashMap<>();
        row.put("streamed", streamOnly ? List.of(String.valueOf(op.get("streamMethodName"))) : List.of());
        row.put("called", streamOnly ? List.of() : List.of(operation.operationId));
        row.put("httpInfoCalled", streamOnly ? List.of() : List.of(String.valueOf(op.get("httpInfoName"))));
        return row;
    }

    /** The first API group, when there is one. */
    public List<Map<?, ?>> firstGroups() {
        final List<Map<?, ?>> groups = groupRows();
        return groups.isEmpty() ? List.of() : List.of(groups.getFirst());
    }

    /** The first schema error type, when the document declares one. */
    public List<?> firstErrorSchemas() {
        final List<?> schemas = rows("errorSchemas");
        return schemas.isEmpty() ? List.of() : List.of(schemas.getFirst());
    }

    /** One item when a security scheme reads a credential from the environment, holding the rows. */
    public List<Map<String, Object>> environmentTables() {
        if (!OptionalBlock.isSet(value("hasSecuritySchemeEnvVars"))) {
            return List.of();
        }
        return List.of(Map.of("credentialRows", rows("securitySchemeEnvVars")));
    }

    private List<Map<String, Object>> ended(String key) {
        final List<?> found = rows(key);
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : found) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((name, cell) -> row.put(String.valueOf(name), cell));
            row.put("end", out.size() == found.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    /** The pieces of the document the round-trip test decodes. */
    public List<Map<String, Object>> roundTripChunks() {
        return ended("roundTripSchemaChunks");
    }

    /** The models the round-trip test covers. */
    public List<Map<String, Object>> roundTrips() {
        return ended("roundTripModels");
    }

    /** The security schemes a client holds one credential for. */
    public List<Map<String, Object>> schemes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object scheme : rows("clientSchemes")) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) scheme).forEach((key, item) -> row.put(String.valueOf(key), item));
            final String id = String.valueOf(row.get("schemeId"));
            row.put("schemeDoc", docText.comment(id));
            row.put("schemeLiteral", literal(id));
            out.add(row);
        }
        return out;
    }


    /** The configured servers, in declaration order. */
    public List<Map<String, Object>> servers() {
        final List<?> configs = rows("serverConfigs");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < configs.size(); i++) {
            final Map<?, ?> server = (Map<?, ?>) configs.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("serverIndex", server.get("serverIndex"));
            row.put("serverUrl", server.get("serverUrl"));
            row.put("urlLiteral", literal(server.get("serverUrl")));
            final Object description = server.get("serverDescription");
            row.put("docs", OptionalBlock.isSet(description) ? List.of(String.valueOf(server.get("serverDescriptionDoc"))) : List.of());
            row.put("descriptionLiteral", quoted(description));
            final Object name = server.get("serverName");
            row.put("nameLiteral", quotedName(name));
            final boolean variable = OptionalBlock.isSet(server.get("hasVariables"));
            row.put("withVariables", variable ? List.of(Map.of("variables", variables(server))) : List.of());
            row.put("emptyVariablesMap", variable ? "" : "Map.of()");
            row.put("end", i == configs.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> variables(Map<?, ?> server) {
        final Object found = server.get("serverVariables");
        final List<?> variables = found instanceof List ? (List<?>) found : List.of();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < variables.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) variables.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("varNameLiteral", variable.get("varNameLiteral"));
            row.put("defaultLiteral", literal(variable.get("varDefault")));
            final Object description = variable.get("varDescription");
            row.put("descriptionLiteral", quoted(description));
            row.put("varEnumValuesLiteral", variable.get("varEnumValuesLiteral"));
            row.put("end", i == variables.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    /** The operation the quickstart calls, when the document has one it can call. */
    public List<Map<String, Object>> exampleCalls() {
        final Object found = value("exampleOperation");
        if (!OptionalBlock.isSet(value("hasExampleOperation")) || found == null) {
            return List.of();
        }
        final Object group = value("exampleOperationGroup");
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        final CodegenOperation operation = (CodegenOperation) found;
        final Map<String, Object> call = new HashMap<>();
        call.put("group", property);
        call.put("operationId", operation.operationId);
        call.put("returning", OptionalBlock.when(operation.returnType != null));
        call.put("voiding", OptionalBlock.when(operation.returnType == null));
        return List.of(call);
    }


    /**
     * The models registered for reflection, each with the classes nested in it: the builder Jackson
     * deserializes through, the codecs of a tuple or a union, and the enums declared inside it. Each
     * nested class carries the suffix it is named by and the member flags it is registered with.
     */
    public List<Map<String, Object>> reflected() {
        final List<?> models = rows("models");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : models) {
            final CodegenModel model = ((ModelMap) item).getModel();
            final Object decided = model.vendorExtensions.get("decided");
            final Object shape = model.vendorExtensions.get("javaModel");
            final boolean base = decided instanceof DecidedModel decidedModel && decidedModel.discriminatedBase();
            final boolean tuple = shape instanceof JavaModelView javaModelView && javaModelView.tupleFlag();
            /* A oneOf that extends its variants declares no deserializer, as model.mustache does. */
            final boolean union = shape instanceof JavaModelView javaModelView && decided instanceof DecidedModel decidedModel
                    && ((javaModelView.exclusiveUnionFlag()
                                    && !decidedModel.variantsExtendIt())
                            || javaModelView.inclusiveUnionFlag());
            final boolean builder = shape instanceof JavaModelView javaModelView
                    && javaModelView.objectFlag() && !base;
            final List<Map<String, Object>> nested = new ArrayList<>();
            if (builder) {
                nested.add(nestedClass("$Builder", REFLECTED_MEMBERS));
            }
            if (tuple) {
                nested.add(nestedClass("$" + model.vendorExtensions.get("serializerName"), REFLECTED_MEMBERS));
            }
            if (tuple || union) {
                nested.add(nestedClass("$" + model.vendorExtensions.get("deserializerName"), REFLECTED_MEMBERS));
            }
            for (final String name : decided instanceof DecidedModel decidedModel
                    ? decidedModel.declaredEnumNames() : List.<String>of()) {
                nested.add(nestedClass("$" + name, REFLECTED_ENUM_MEMBERS));
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("classname", model.classname);
            row.put("nestedClasses", nested);
            /* Every row is followed by a comma: the optional codec entries come last in the template. */
            row.put("end", ",\n");
            out.add(row);
        }
        return out;
    }

    /** The member flags of a class registered with its constructors and methods. */
    private static final String REFLECTED_MEMBERS =
            """
                "allDeclaredConstructors": true,
                "allDeclaredMethods": true,
                "allPublicConstructors": true,
                "allPublicMethods": true
            """;

    /** The member flags of an enum: its fields and methods. */
    private static final String REFLECTED_ENUM_MEMBERS =
            """
                "allDeclaredFields": true,
                "allDeclaredMethods": true,
                "allPublicFields": true,
                "allPublicMethods": true
            """;

    private static Map<String, Object> nestedClass(String suffix, String members) {
        return Map.of("suffix", suffix, "members", members);
    }

    /** The models whose request bodies are checked, with the checks of each property. */
    public List<Map<String, Object>> constrained() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : rows("constraintModels")) {
            final CodegenModel model = (CodegenModel) item;
            final List<Map<String, Object>> props = new ArrayList<>();
            final Object found = model.vendorExtensions.get("constraintProps");
            for (final Object entry : found instanceof List ? (List<?>) found : List.of()) {
                props.add(constrainedProperty((Map<?, ?>) entry));
            }
            out.add(Map.of("classname", model.classname, "properties", props));
        }
        return out;
    }

    /** The constrained models in parts, each small enough for one class and one method of the JVM. */
    public List<Map<String, Object>> constrainedParts() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final List<Map<String, Object>> part : io.github.mridang.codegen.generators.ConstraintChecks.parts(constrained())) {
            out.add(Map.of("part", out.size(), "partModels", part));
        }
        return out;
    }

    private static Map<String, Object> constrainedProperty(Map<?, ?> entry) {
        final CodegenProperty property = (CodegenProperty) java.util.Objects.requireNonNull(entry.get("prop"));
        final Map<String, Object> row = new HashMap<>();
        row.put("name", entry.get("name"));
        row.put("wireLiteral", property.vendorExtensions.get("wireLiteral"));
        final List<Map<String, Object>> checks = new ArrayList<>();
        for (final Object item : (List<?>) java.util.Objects.requireNonNull(entry.get("checks"))) {
            final Map<?, ?> check = (Map<?, ?>) item;
            final Map<String, Object> call = new HashMap<>();
            call.put("checkOpen", check.get("checkOpen"));
            call.put("checkOperand", check.get("checkOperand"));
            call.put("messageLiteral", literal(check.get("message")));
            checks.add(call);
        }
        row.put("checks", checks);
        row.put("nested", OptionalBlock.when(OptionalBlock.isSet(entry.get("hasNestedModel"))));
        row.put("nestedItems", OptionalBlock.when(OptionalBlock.isSet(entry.get("hasNestedItemsModel"))));
        return row;
    }
}
