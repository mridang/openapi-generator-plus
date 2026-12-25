package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The lists the logicless Java model template loops over, read as {@code
 * vendorExtensions.javaModel}. Every answer is worked out when it is asked for, after the model
 * has been decided.
 */
public final class JavaModelView {

    private final CodegenModel model;
    private final DocText docText;

    JavaModelView(CodegenModel model, DocText docText) {
        this.model = model;
        this.docText = docText;
    }

    private DecidedModel decided() {
        return (DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"));
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private static List<String> text(@Nullable String value) {
        return value == null || value.isEmpty() ? List.of() : List.of(value);
    }

    private String prose(String value) {
        return docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(value));
    }

    private List<String> descriptions() {
        final String description = model.description;
        return description == null || description.isEmpty() ? List.of() : List.of(prose(description));
    }

    private boolean isEnumeration() {
        return decided().enumeration();
    }

    private boolean isPositional() {
        return !isEnumeration() && decided().positional();
    }

    private boolean plain() {
        return !isEnumeration() && !isPositional();
    }

    /** One item when the file declares imports. */
    public boolean importBlocks() {
        return Boolean.TRUE.equals(model.vendorExtensions.get("hasImportLines"));
    }

    /** One item when the model is an enum. */
    public boolean enumerationFlag() {
        return isEnumeration();
    }

    /** One item when the model is a tuple written as a record. */
    public boolean tupleFlag() {
        return isPositional();
    }

    /** One item when the model is a oneOf union. */
    public boolean exclusiveUnionFlag() {
        return plain() && decided().exclusiveUnion();
    }

    /** One item when the model is an anyOf union. */
    public boolean inclusiveUnionFlag() {
        return plain() && decided().inclusiveUnion();
    }

    /** One item when the model is an object. */
    public boolean objectFlag() {
        return plain() && decided().object();
    }

    /** The description of an enum that has one. */
    public List<String> description() {
        return descriptions();
    }

    /** What the comment of an enum says: its description, or the sentence of its kind. */
    public String enumDoc() {
        return descriptions().isEmpty() ? ModelSentence.ENUMERATION.about(model.classname) : descriptions().getFirst();
    }

    /** The members of a top-level enum. */
    public List<Map<String, Object>> members() {
        return memberRows(decided().members(), docText);
    }

    static List<Map<String, Object>> memberRows(List<DecidedModel.Member> members, DocText docText) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            final DecidedModel.Member member = members.get(i);
            final Map<String, Object> row = new HashMap<>();
            final String doc = member.doc();
            row.put("doc", docText.comment(doc == null || doc.isEmpty()
                    ? ModelSentence.aboutValue(member.literal())
                    : docText.singleLine(DocText.Unescape.DOUBLE_QUOTED.apply(doc))));
            row.put("literal", member.literal());
            row.put("name", member.name());
            row.put("end", i == members.size() - 1 ? ";" : ",");
            out.add(row);
        }
        return out;
    }

    /**
     * The test that compares the raw value of an enum with the wire value: {@code ==} for a primitive,
     * {@code equals} for an object.
     */
    public String valueMatchTest() {
        return matchTestOf(decided().rawPrimitive());
    }

    static String matchTestOf(boolean primitive) {
        return primitive ? "b.value == value" : "java.util.Objects.equals(b.value, value)";
    }

    /** The enums declared inside the class. */
    public List<Map<String, Object>> nestedEnums() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel nested : decided().nestedEnums()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("declaringField", nested.declaringField());
            row.put("typeName", nested.typeName());
            row.put("rawType", nested.rawType());
            row.put("members", memberRows(nested.members(), docText));
            row.put("matchCheck", "if (" + matchTestOf(nested.rawPrimitive()) + ") ");
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> links() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        final Map<String, Object> link = new HashMap<>();
        link.put("url", model.externalDocumentation.getUrl());
        link.put("text", model.vendorExtensions.get("externalDocText"));
        return List.of(link);
    }

    private boolean deprecated() {
        return decided().notedDeprecated();
    }

    /** The doc comment of a deprecated class: its description and its links. */
    public List<Map<String, Object>> deprecatedDoc() {
        if (!deprecated()) {
            return List.of();
        }
        return List.of(Map.of("descriptions", descriptions(), "links", links()));
    }

    /** The doc comment of a described class with a link to more documentation. */
    public List<Map<String, Object>> describedLinkedDoc() {
        if (deprecated() || descriptions().isEmpty() || links().isEmpty()) {
            return List.of();
        }
        final Map<String, Object> doc = new HashMap<>(links().getFirst());
        doc.put("commentText", descriptions().getFirst());
        return List.of(doc);
    }

    /** The one-line doc comment of a described class. */
    public List<String> describedDoc() {
        return deprecated() || !links().isEmpty() ? List.of() : descriptions();
    }

    /** The doc comment of a class that has a link and no description. */
    public List<Map<String, Object>> linkedDoc() {
        return deprecated() || !descriptions().isEmpty() ? List.of() : links();
    }

    /** One item when the doc comment is only the name of the class. */
    private boolean nameDoc() {
        return !deprecated() && descriptions().isEmpty() && links().isEmpty();
    }

    /** The name of the class, as the one-line doc comment that stands for it, when the doc comment is only the name. */
    public List<String> nameDocLines() {
        return OptionalBlock.of(nameDoc() ? Objects.toString(model.classname, "") : null);
    }

    /** One item when the class is a plain class, not the base of a discriminator, and holds its own deserializer. */
    public boolean plainClassBody() {
        return !decided().discriminatedBase();
    }

    /** One item when the class deserializes through its own deserializer, not through the union it belongs to. */
    public boolean customDeserializer() {
        return !decided().variantsExtendIt();
    }

    private List<CodegenProperty> vars() {
        return model.vars;
    }

    /** One item per element of a tuple. */
    public List<Map<String, Object>> elements() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < vars().size(); i++) {
            final CodegenProperty property = vars().get(i);
            final DecidedModel.Field field = field(property);
            final Map<String, Object> row = new HashMap<>();
            row.put("name", property.name);
            row.put("index", field.index());
            row.put("bareType", field.bareType());
            row.put("end", i == vars().size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    private static DecidedModel.Field field(CodegenProperty property) {
        return (DecidedModel.Field) Objects.requireNonNull(property.vendorExtensions.get("decided"));
    }

    /** The number of elements of a tuple. */
    public String arity() {
        return String.valueOf(decided().arity());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(model.vendorExtensions.get("decided"), this);
    }



    /** The type read when the discriminator is unknown, when there is one. */
    public List<String> discriminatorDefaults() {
        return text(decided().discriminatorDefault());
    }

    /** The discriminator values and the type each one selects. */
    public List<Map<String, Object>> mappings() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Mapping mapping : decided().discriminatorMapping()) {
            out.add(Map.of("typeName", mapping.typeName(), "valueLiteral", mapping.valueLiteral(),
                    "end", mapping.last() ? "" : ","));
        }
        return out;
    }

    /** How a wrapping union reads its discriminator, when it declares one. */
    public List<Map<String, Object>> dispatches() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Dispatch dispatch : decided().dispatches()) {
            final List<Map<String, Object>> entries = new ArrayList<>();
            for (final DecidedModel.Mapping mapping : dispatch.mapping()) {
                entries.add(Map.of("value", mapping.value(), "typeText", mapping.variantType(),
                        "end", mapping.last() ? "" : ","));
            }
            out.add(Map.of("property", dispatch.property(), "entries", entries,
                    "fallback", dispatch.defaultType() == null ? "null"
                            : "new com.fasterxml.jackson.core.type.TypeReference<" + dispatch.defaultType() + ">() {}"));
        }
        return out;
    }

    /** One item when a wrapping union has no discriminator, so its variants are tried in order. */
    public List<Boolean> trials() {
        return when(decided().dispatches().isEmpty());
    }

    /** The variants of a union. */
    public List<Map<String, Object>> variants() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Variant variant : decided().variants()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("lead", out.isEmpty() ? "" : ", ");
            row.put("typeText", variant.typeText());
            row.put("name", variant.name());
            row.put("tests", when(variant.testable()));
            row.put("untypedVariantBlocks", when(variant.anyType()));
            row.put("typedVariantBlocks", when(!variant.anyType()));
            row.put("heldTest", holdsTest(variant.anyType(), variant.typeText(), "actualInstance"));
            row.put("retainedTest", holdsTest(variant.anyType(), variant.typeText(), "instance"));
            out.add(row);
        }
        return out;
    }

    /**
     * One case per variant of a union that has a {@code match} method, empty for any other model. A
     * variant that extends the union is tested on the union itself, a wrapped one with its accessors.
     */
    public List<Map<String, Object>> matchCases() {
        if (!decided().matchable()) {
            return List.of();
        }
        final boolean derived = decided().variantsExtendIt();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Variant variant : decided().variants()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", variant.name());
            row.put("typeText", variant.typeText());
            row.put("test", derived
                    ? "this instanceof " + variant.typeText() + " variant"
                    : "is" + variant.name() + "()");
            row.put("held", derived ? "variant" : "as" + variant.name() + "().orElseThrow()");
            row.put("end", out.size() == decided().variants().size() - 1 ? ") {" : ",");
            out.add(row);
        }
        return out;
    }

    /** The {@code match} method of a union, as a list that is empty for a model that has none. */
    public List<Map<String, Object>> matches() {
        final List<Map<String, Object>> cases = matchCases();
        return cases.isEmpty() ? List.of() : List.of(Map.of("matchCases", cases));
    }

    /** The test that a value is the variant: not null when any value, else an instance of its type. */
    static String holdsTest(boolean anyType, @Nullable String typeText, String subject) {
        return anyType ? subject + " != null" : subject + " instanceof " + Objects.toString(typeText, "");
    }



    /** The class this one extends, when there is one. */
    public List<String> parents() {
        return text(decided().parent());
    }

    /** One item when the parent has no discriminator of its own to declare here. */
    public boolean plainSubtype() {
        return !parents().isEmpty() && parentDiscriminators().isEmpty();
    }

    /** The annotation that turns off type information for a plain subtype, when it is one. */
    public List<String> plainSubtypeLines() {
        return OptionalBlock.of(plainSubtype()
                ? "@com.fasterxml.jackson.annotation.JsonTypeInfo(use = com.fasterxml.jackson.annotation.JsonTypeInfo.Id.NONE)"
                : null);
    }

    /** The discriminator of the parent, when it has one. */
    public List<String> parentDiscriminators() {
        return text(decided().parentDiscriminatorLiteral());
    }

    /** Every property of the class, with the lists that choose how it is written. */
    public List<Map<String, Object>> properties() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < vars().size(); i++) {
            out.add(propertyRow(vars().get(i), i == 0));
        }
        return out;
    }

    Map<String, Object> propertyRow(CodegenProperty property, boolean first) {
        final DecidedModel.Field field = field(property);
        final Map<String, Object> row = new HashMap<>();
        row.put("name", property.name);
        row.put("lead", first ? "" : ", ");
        row.put("andLead", first ? "" : " && ");
        row.put("wireLiteral", field.wireLiteral());
        final boolean threeState = field.threeState();
        row.put("bareType", field.bareType());
        row.put("fieldType", threeState ? field.typeText() : field.bareType());
        row.put("plains", when(!threeState));
        row.put("fieldText", field.fieldText());
        row.put("fieldLines", field.fieldLines());
        // The builder holds the bare value of a three-state property, so its codecs read the name itself (D460).
        row.put("coded", field.codedByName());
        row.put("threeStates", when(threeState));
        row.put("heldValue", threeState ? ".value()" : "");
        row.put("equality", field.equality());
        row.put("annotationLines", threeState
                ? field.annotationLines().stream().map(line -> line.replace("using = ", "contentUsing = ")).toList()
                : field.annotationLines());
        row.put("fieldNullables", threeState ? List.of() : text(field.annotations().get("nullable")));
        final Map<String, String> annotations = field.annotations();
        row.put("wireNameAnnotation", annotations.get("wireName"));
        row.put("nullables", text(annotations.get("nullable")));
        row.put("nullWriters", text(annotations.get("writesNull")));
        row.put("deserializers", text(annotations.get("deserializer")));
        row.put("itemDeserializers", text(annotations.get("itemDeserializer")));
        row.put("defaults", text(field.defaultText()));
        row.put("own", when(!field.inherited()));
        final String description = property.description;
        final boolean described = description != null && !description.isEmpty();
        row.put("descriptions", described ? List.of(prose(description)) : List.of());
        row.put("undescribed", when(!described));
        final String example = property.example;
        row.put("examples", example == null || example.isEmpty() ? List.of() : List.of(docText.comment(example)));
        final Object plural = property.vendorExtensions.get("pluralExamples");
        row.put("namedExamples", plural instanceof Collection ? plural : List.of());
        row.put("readOnlyNotes", ModelProse.readOnly(field.notedReadOnly()));
        row.put("writeOnlyNotes", ModelProse.writeOnly(field.notedWriteOnly()));
        row.put("deprecations", when(field.notedDeprecated()));
        final boolean present = field.required() && !field.nullable();
        row.put("requiredValues", when(present));
        row.put("nullableValues", when(!present && !threeState));
        final boolean bytes = field.equality().content();
        row.put("arrayText", when(bytes));
        row.put("structuralText", when(!bytes && field.container() && !threeState));
        // A null must name one setter, and clearing a property of a PATCH body is a null (D460).
        row.put("secretOverloads", when(field.shape() != null && field.shape().secret() && !threeState));
        row.put("redactedText", when(!bytes && !field.container() && field.redacted() && !threeState));
        row.put("directText", when(threeState || (!bytes && !field.container() && !field.redacted())));
        row.put("textLead", first ? "" : ", ");
        return row;
    }

    /** The value type of the undeclared properties, when the class keeps them. */
    public List<String> extras() {
        return text(decided().additionalValueType());
    }

    /** The wire names of the declared properties, inherited ones included. */
    public List<Map<String, Object>> declaredNames() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : decided().fields()) {
            out.add(Map.of("wireLiteral", field.wireLiteral(), "lead", out.isEmpty() ? "" : ", "));
        }
        return out;
    }

    /** One item when a property has to be given to construct the class. */
    public boolean requiredConstructor() {
        return !decided().notedRequired().isEmpty();
    }

    /** One item when the class is constructed with no arguments. */
    public boolean emptyConstructor() {
        return decided().notedRequired().isEmpty();
    }

    /** The properties the constructor takes, in order. */
    public List<Map<String, Object>> constructorArguments() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : decided().notedRequired()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", field.name());
            row.put("bareType", field.bareType());
            row.put("lead", out.isEmpty() ? "" : ", ");
            row.put("nullables", text(field.annotations().get("nullable")));
            final boolean secret = field.shape() != null && field.shape().secret();
            row.put("plainType", secret ? "String" : field.bareType());
            out.add(row);
        }
        return out;
    }

    /** One item when a required property holds a secret, so the constructor also takes its plain text. */
    public boolean plainSecretConstructor() {
        for (final DecidedModel.Field field : decided().notedRequired()) {
            if (field.shape() != null && field.shape().secret()) {
                return true;
            }
        }
        return false;
    }

    /** What the class passes to the constructor of its base. */
    public List<Map<String, Object>> superArguments() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : decided().inheritedFields()) {
            final Object bare = field.threeState()
                    ? field.codedByName().get("copyNullableProperty") : field.fieldText().get("superArgument");
            out.add(Map.of("value", String.valueOf(bare),
                    "name", field.name(),
                    "plains", when(!field.threeState()),
                    "threeStates", when(field.threeState()),
                    "lead", out.isEmpty() ? "" : ", "));
        }
        return out;
    }

    private @Nullable Shape extraShape() {
        return decided().additionalShape();
    }

    /** What the return of equals starts with: {@code true} when there is no property to compare. */
    public String equalityStart() {
        return propertyless() ? "true" : "";
    }

    /** The line that rejects a null extra, when an undeclared property may not be null and is not nullable. */
    public List<String> nullRejectionLines() {
        return OptionalBlock.of(strictExtras()
                ? "throw new IllegalArgumentException(\"additional property value must not be null\");"
                : null);
    }

    /** The annotation that reads the undeclared properties by their declared type, when they are typed. */
    public List<String> typedAnySetterLines() {
        return OptionalBlock.of(typedExtras() ? "@com.fasterxml.jackson.annotation.JsonAnySetter" : null);
    }

    /** One item when an undeclared property may not be null. */
    public boolean strictExtras() {
        final Shape shape = extraShape();
        return shape != null && !shape.nullable();
    }

    /** One item when an undeclared property may be null. */
    public boolean nullableExtras() {
        final Shape shape = extraShape();
        return shape != null && shape.nullable();
    }

    /** One item when the undeclared properties are read as strings. */
    public boolean textExtras() {
        final Shape shape = extraShape();
        return shape != null && shape.plainText();
    }

    /** One item when the undeclared properties are read by their declared type. */
    private boolean typedExtras() {
        return !textExtras();
    }


    /** What names the other object in equals, when anything of it is compared. */
    public String otherBinding() {
        return vars().isEmpty() && extras().isEmpty() ? "" : " other";
    }

    /** One item when the class has no properties to compare. */
    public boolean propertyless() {
        return vars().isEmpty();
    }

    /** What separates the undeclared properties from the properties before them. */
    public String extrasLead() {
        return vars().isEmpty() ? "" : ", ";
    }
}
