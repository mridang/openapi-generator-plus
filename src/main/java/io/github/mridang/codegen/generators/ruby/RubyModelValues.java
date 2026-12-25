package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.model.ModelProse;
import static io.github.mridang.codegen.generators.ruby.RubyClientValues.list;
import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The values the logicless Ruby model template and its signature file read, for one model. Every
 * decision of those templates is made here: an optional part is a list of no items or one, a choice
 * is several such lists of which one is filled, and a separator sits on its row.
 */
final class RubyModelValues {

    /** A name Ruby reads as one word. */
    private static final Pattern BARE_SYMBOL = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final DocText doc;

    RubyModelValues(final DocText doc) {
        this.doc = doc;
    }

    private static List<Boolean> when(final boolean printed) {
        return OptionalBlock.when(printed);
    }

    private static String text(@Nullable final Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * The type an attribute reader declares: the stored type, with a question mark when the value may be nil
     * or the field may be omitted.
     *
     * @param storedType the stored signature type
     * @param marked whether the reader takes the question mark
     * @return the declared type
     */
    static String readerType(@Nullable final Object storedType, final boolean marked) {
        return text(storedType) + (marked ? "?" : "");
    }

    private List<String> comments(@Nullable final Object value) {
        return OptionalBlock.of(isSet(value) ? doc.comment(text(value)) : null);
    }

    private String line(@Nullable final Object value) {
        return value == null ? "" : doc.line(text(value));
    }

    private static String separator(final int index, final int size, final String between) {
        return index == size - 1 ? "" : between;
    }

    /**
     * Adds the values of one model under {@code rubyM}.
     *
     * @param model the model, with its decided view attached
     */
    void put(final CodegenModel model) {
        final Object attached = model.vendorExtensions.get("decided");
        if (!(attached instanceof DecidedModel decided)) {
            return;
        }
        final Map<String, Object> view = new HashMap<>();
        view.put("defaultedFiles", decided.defaultedFiles());
        final String parentFile = decided.parentFile();
        view.put("parentFiles", OptionalBlock.of(isSet(parentFile) ? parentFile : null));
        putDocs(view, model, decided);
        final String parent = decided.parent();
        view.put("superclass", isSet(parent) ? parent : "Dry::Struct");
        view.put("enumerations", OptionalBlock.of(decided.enumeration() ? enumeration(model, decided) : null));
        view.put("exclusiveUnions", when(decided.exclusiveUnion()));
        view.put("inclusiveUnions", when(decided.inclusiveUnion()));
        if (decided.exclusiveUnion() || decided.inclusiveUnion()) {
            putVariants(view, decided);
        }
        putDiscriminator(view, decided);
        final boolean object = decided.object();
        final boolean fields = object && decided.hasFields();
        view.put("tuples", when(fields && decided.positional()));
        view.put("classes", when(fields && !decided.positional()));
        view.put("emptyClasses", when(object && !decided.hasFields()));
        view.put("signatureTuples", when(object && decided.positional()));
        view.put("signatureClasses", when(object && !decided.positional()));
        if (object) {
            putTuple(view, decided);
            putClass(view, model, decided);
        }
        model.vendorExtensions.put("rubyM", view);
    }

    private void putDocs(final Map<String, Object> view, final CodegenModel model, final DecidedModel decided) {
        view.put("docLine", isSet(model.description) ? comments(model.description).getFirst()
                : ModelSentence.of(decided).about(model.classname));
        view.put("deprecations", when(decided.notedDeprecated()));
        view.put("links", model.externalDocumentation == null ? List.of() : List.of(Map.of(
                "url", text(model.externalDocumentation.getUrl()),
                "explanation", line(model.externalDocumentation.getDescription()))));
    }

    private Map<String, Object> enumeration(final CodegenModel model, final DecidedModel decided) {
        final Map<String, Object> view = new HashMap<>();
        view.put("typeName", decided.typeName());
        view.put("docLine", isSet(model.description)
                ? text(doc.comment(text(model.description))) : ModelSentence.ENUMERATION.about(model.classname));
        view.put("members", members(decided));
        view.put("rawType", text(decided.rawType()));
        return view;
    }

    private List<Map<String, Object>> members(final DecidedModel decided) {
        final List<DecidedModel.Member> members = decided.members();
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            final DecidedModel.Member member = members.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("docs", comments(member.doc()));
            row.put("name", member.name());
            row.put("literal", member.literal());
            row.put("rawType", text(decided.rawType()));
            row.put("separator", separator(i, members.size(), ", "));
            rows.add(row);
        }
        return rows;
    }

    private static void putVariants(final Map<String, Object> view, final DecidedModel decided) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Map<String, Object>> classes = new ArrayList<>();
        for (final DecidedModel.Variant variant : decided.variants()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("typeText", variant.freeForm() ? "Object"
                    : variant.anyType() ? "AnyType" : text(variant.compactTypeText()));
            row.put("byteScalars", when(variant.bytesScalar()));
            row.put("byteLists", when(variant.bytesList()));
            row.put("named", when(!isSet(variant.bytesKind())));
            rows.add(row);
            if (variant.hasClass()) {
                classes.add(Map.of("typeText", text(variant.typeText()), "snakeName", text(variant.snakeName())));
            }
        }
        view.put("variants", rows);
        view.put("classVariants", classes);
    }

    private static void putDiscriminator(final Map<String, Object> view, final DecidedModel decided) {
        final String discriminator = decided.discriminator();
        view.put("discriminators", OptionalBlock.of(discriminator != null && isSet(discriminator) ? Map.of(
                "symbol", symbol(discriminator), "literal", decided.discriminatorLiteral()) : null));
        final List<DecidedModel.Mapping> mapping = decided.allMapping();
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < mapping.size(); i++) {
            rows.add(Map.of("valueLiteral", mapping.get(i).valueLiteral(), "typeName", text(mapping.get(i).typeName()),
                    "separator", separator(i, mapping.size(), ",")));
        }
        view.put("mappingRows", rows);
        view.put("mappingBlocks", when(!rows.isEmpty()));
        view.put("mappedBlocks", when(decided.mapped()));
        final String fallback = decided.discriminatorDefault();
        final boolean defaulted = isSet(fallback);
        final boolean byMapping = decided.discriminatedByMapping();
        view.put("defaultedBuilds", OptionalBlock.of(byMapping && defaulted ? fallback : null));
        view.put("strictBuilds", when(byMapping && !defaulted));
        view.put("trialBuilds", when(!byMapping));
        view.put("baseBlocks", when(decided.discriminatedBase()));
        view.put("baseDefaults", OptionalBlock.of(defaulted ? fallback : null));
        view.put("baseStrict", when(!defaulted));
    }

    /** The symbol that spells {@code name}: bare when Ruby reads the name as one word, quoted otherwise. */
    static String symbol(final String name) {
        return BARE_SYMBOL.matcher(name).matches() ? ":" + name
                : ":" + RubyModelDescriptor.DESCRIPTOR.stringLiteral(name);
    }

    private static void putTuple(final Map<String, Object> view, final DecidedModel decided) {
        view.put("arity", decided.arity());
        final List<DecidedModel.Field> fields = decided.fields();
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Map<String, Object>> formats = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            final DecidedModel.Field field = fields.get(i);
            rows.add(Map.of("name", text(field.name()), "typeText", text(field.typeText()),
                    "separator", separator(i, fields.size(), ", "),
                    "readerType", readerType(field.storedSignatureType(), field.nullable())));
            final Shape shape = field.shape();
            if (shape != null && shape.bytes()) {
                formats.add(format(field, Format.BYTE));
            }
            if (shape != null && shape.uuid()) {
                formats.add(format(field, Format.UUID));
            }
        }
        view.put("tupleFields", rows);
        view.put("tupleFormats", formats);
    }

    /** The wire formats a formats hash can name; the template holds how each is written. */
    enum Format {
        BYTE("byte"),
        UUID("uuid"),
        URI("uri"),
        IPV4("ipv4"),
        IPV6("ipv6"),
        DECIMAL("decimal"),
        INT32("int32"),
        LIST_BYTE("byte[]"),
        LIST_UUID("uuid[]"),
        MAP_BYTE("byte{}"),
        MAP_UUID("uuid{}"),
        LIST_INT32("int32[]"),
        MAP_INT32("int32{}");

        /** The spelling of the format in the formats hash of a model class. */
        private final String spelling;

        Format(final String spelling) {
            this.spelling = spelling;
        }
    }

    private static Map<String, Object> format(final DecidedModel.Field field, final Format format) {
        final Map<String, Object> row = new HashMap<>();
        row.put("name", text(field.name()));
        row.put("spelling", format.spelling);
        return row;
    }

    /**
     * The entries of the formats hash of a model class for one field, in the order they are
     * written.
     *
     * @param field the field
     * @param shape the shape of the field
     * @return the format names
     */
    static List<Format> formats(final DecidedModel.Field field, final Shape shape) {
        final List<Format> formats = new ArrayList<>();
        if (shape.bytes()) {
            formats.add(Format.BYTE);
        }
        if (shape.uuid()) {
            formats.add(Format.UUID);
        }
        if (shape.uri()) {
            formats.add(Format.URI);
        }
        if (shape.ipv4()) {
            formats.add(Format.IPV4);
        }
        if (shape.ipv6()) {
            formats.add(Format.IPV6);
        }
        if (shape.decimalString()) {
            formats.add(Format.DECIMAL);
        }
        if (shape.int32() && field.enumModel() == null) {
            formats.add(Format.INT32);
        }
        if (shape.list()) {
            addItemFormats(formats, shape.item(), Format.LIST_BYTE, Format.LIST_UUID, Format.LIST_INT32);
        }
        if (shape.map()) {
            addItemFormats(formats, shape.item(), Format.MAP_BYTE, Format.MAP_UUID, Format.MAP_INT32);
        }
        return formats;
    }

    private static void addItemFormats(final List<Format> formats, @Nullable final Shape item, final Format bytes,
            final Format uuid, final Format int32) {
        if (item == null) {
            return;
        }
        if (item.bytes()) {
            formats.add(bytes);
        }
        if (item.uuid()) {
            formats.add(uuid);
        }
        if (item.int32()) {
            formats.add(int32);
        }
    }

    private void putClass(final Map<String, Object> view, final CodegenModel model, final DecidedModel decided) {
        final List<Map<String, Object>> nested = new ArrayList<>();
        for (final DecidedModel enumeration : decided.nestedEnums()) {
            nested.add(Map.of("typeName", text(enumeration.typeName()),
                    "declaringField", text(enumeration.declaringField()),
                    "members", members(enumeration), "rawType", text(enumeration.rawType())));
        }
        view.put("nestedEnums", nested);
        final List<Map<String, Object>> attributes = new ArrayList<>();
        final List<Map<String, Object>> formats = new ArrayList<>();
        final List<String> nullables = new ArrayList<>();
        final List<String> passwords = new ArrayList<>();
        for (int i = 0; i < model.vars.size(); i++) {
            final CodegenProperty property = model.vars.get(i);
            final Object attachedField = property.vendorExtensions.get("decided");
            final Map<String, Object> row = property(property);
            if (attachedField instanceof DecidedModel.Field field) {
                row.put("decidedFields", List.of(field(field)));
                row.put("separator", separator(i, model.vars.size(), ","));
                final Shape shape = field.shape();
                if (shape != null) {
                    for (final Format format : formats(field, shape)) {
                        formats.add(format(field, format));
                    }
                    if (shape.password()) {
                        passwords.add(text(field.name()));
                    }
                }
                if (field.writesNull()) {
                    nullables.add(text(field.name()));
                }
            } else {
                row.put("decidedFields", List.of());
            }
            attributes.add(row);
        }
        view.put("attributes", attributes);
        view.put("formats", formats);
        view.put("nullables", nullables);
        final List<String> threeStates = decided.fields().stream().filter(DecidedModel.Field::threeState)
                .map(field -> text(field.name())).toList();
        view.put("threeStateBlocks", threeStates.isEmpty() ? List.of() : List.of(Map.of("threeStateNames", threeStates)));
        view.put("passwords", passwords);
        view.put("closedBlocks", when(decided.closed()));
        final String additional = decided.additionalPropertiesType();
        List<Map<String, Object>> open = List.of();
        if (isSet(additional)) {
            open = List.of(additional(decided));
        }
        view.put("additionals", open);
        view.put("knownSuffix", isSet(additional) ? " + [:additional_properties]" : "");
    }

    private static Map<String, Object> additional(final DecidedModel decided) {
        final Shape shape = decided.additionalShape();
        final Map<String, Object> view = new HashMap<>();
        final boolean typed = shape != null && !shape.any();
        List<Map<String, Object>> types = List.of();
        if (shape != null && typed) {
            types = List.of(Map.of(
                    "type", text(decided.additionalPropertiesType()),
                    "byteBlocks", when(shape.bytes()),
                    "uuidBlocks", when(shape.uuid()),
                    "int32Blocks", when(shape.int32()),
                    "nullableBlocks", when(shape.nullable())));
        }
        view.put("types", types);
        final boolean any = shape != null && shape.any();
        final boolean valueMark = shape != null && !any && shape.nullable();
        view.put("valueType", (any ? "untyped" : text(decided.additionalSignatureType())) + (valueMark ? "?" : ""));
        return view;
    }

    private Map<String, Object> property(final CodegenProperty property) {
        final Map<String, Object> row = new HashMap<>();
        row.put("descriptions", comments(property.description));
        row.put("samples", comments(property.example));
        final List<Map<String, Object>> examples = new ArrayList<>();
        for (final Object entry : list(property.vendorExtensions.get("pluralExamples"))) {
            final Map<?, ?> example = (Map<?, ?>) entry;
            examples.add(Map.of("summary", line(example.get("summary")),
                    "explanation", line(example.get("description")), "value", line(example.get("value"))));
        }
        row.put("examples", examples);
        return row;
    }

    static Map<String, Object> field(final DecidedModel.Field field) {
        final Map<String, Object> row = new HashMap<>();
        row.put("name", text(field.name()));
        row.put("wireLiteral", text(field.wireLiteral()));
        row.put("typeText", text(field.typeText()));
        row.put("storedSignatureType", text(field.storedSignatureType()));
        row.put("readerType", readerType(field.storedSignatureType(), !field.required()));
        row.put("deprecations", when(field.deprecated()));
        row.put("readOnlyBlocks", ModelProse.readOnly(field.notedReadOnly()));
        row.put("writeOnlyBlocks", ModelProse.writeOnly(field.notedWriteOnly()));
        row.put("emptyDefaults", OptionalBlock.of(field.emptyDefault() ? text(field.unfrozenDefaultText()) : null));
        final boolean tuple = field.shape() != null && field.shape().tuple();
        row.put("instanceTypes", when(tuple));
        final boolean any = !tuple && (!field.required() || field.nullable());
        final boolean required = !tuple && field.required() && !field.nullable();
        final boolean optional = !field.required() || (tuple && field.nullable());
        final boolean omittable = !field.required();
        final String declared = field.defaultText();
        final boolean defaulted = isSet(declared);
        row.put("attributeTail", (any ? "Types::Any" : "") + (required ? "Types::Required" : "")
                + (optional ? ".optional" : "") + (omittable ? ".meta(omittable: true)" : "")
                + (defaulted && field.emptyDefault() ? ".default(" + text(field.name()) + "_default.freeze)" : "")
                + (defaulted && !field.emptyDefault() ? ".default(" + declared + ")" : ""));
        return row;
    }
}
