package io.github.mridang.codegen.generators.ruby;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UppercaseNames;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.HashSet;
import java.util.Set;

/**
 * How Ruby models look, as data: the casing of each identifier kind, the reserved words and their
 * escapes, the scalar and container type text, the literals, the file layout and the library types
 * a model file requires. The shared generator reads it; {@link BetterRubyCodegen} holds no model
 * naming rule of its own.
 */
public final class RubyModelDescriptor {

    /** The Ruby keywords, the list {@code RubyReservedWordsSpec} checks against Ripper. */
    static final Set<String> KEYWORDS =
            AbstractBetterCodegen.loadReservedWords("/reserved-words/ruby.txt");

    /**
     * Keywords that stay plain as a field name: {@code obj.and}, {@code obj.return} and an
     * {@code attribute :and} reader are legal Ruby and RBS, so only names that clash ({@code class}
     * is Object#class) or are literals keep the underscore prefix. Parameters still escape every
     * keyword (see {@link BetterRubyCodegen#toParamName}).
     */
    static final Set<String> PLAIN_FIELD_KEYWORDS = Set.of("and", "or", "not", "return");

    /**
     * The methods a generated model inherits from Dry::Struct and Object that the model code calls
     * or that callers rely on. {@code attributes} is Dry::Struct's hash of values, which {@code
     * with} splats, and {@code send} is the call {@code inspect} makes to read each field: an
     * attribute reader of either name replaces the method, so the field is escaped and the wire key
     * in {@code JSON_KEY_MAP} is unchanged.
     */
    static final Set<String> INHERITED_MEMBERS = Set.of(
            "attributes", "clone", "dup", "freeze", "hash", "inspect", "method", "public_send",
            "send", "to_h", "to_hash", "to_s", "with");

    /**
     * Enum constants that are not keywords but are still refused: RuboCop's
     * Lint/DeprecatedConstants rejects {@code TRUE} and {@code FALSE}, so they take a trailing
     * underscore. A keyword written upper case ({@code CLASS}) is a legal constant and stays plain;
     * a constant cannot start with an underscore, so the prefix escape never applies to members.
     */
    static final Set<String> REFUSED_ENUM_MEMBERS = Set.of("TRUE", "FALSE");

    /** The constant every enum class declares itself; a member named so takes the next number. */
    static final Set<String> ENUM_OWN_CONSTANTS = Set.of("VALUES");

    /**
     * The Ruby type names a schema maps to without a model of its own: the scalars, the library
     * types ({@code IPAddr}, the {@code tod} and {@code iso8601} gems) and the containers.
     */
    static final Set<String> PRIMITIVES = Set.of(
            "String", "Boolean", "Integer", "Float", "BigDecimal", "IPAddr", "Date", "Time",
            "Tod::TimeOfDay", "ISO8601::Duration", SensitiveValues.TYPE_NAME, "Array", "Set", "Hash", "File", "Object");

    /** The descriptor of the Ruby SDK. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private RubyModelDescriptor() {
    }

    private static ModelDescriptor build() {
        final Set<String> fieldReserved = new HashSet<>(KEYWORDS);
        fieldReserved.removeAll(PLAIN_FIELD_KEYWORDS);
        fieldReserved.addAll(INHERITED_MEMBERS);
        final FieldCell plain = new FieldCell("{0}", "", IfIndirect.SKIP);
        return ModelDescriptor.builder("ruby")
                .docComment("# ", io.github.mridang.codegen.generators.model.DocText.Escape.YARD)
                .docProseUnescape(io.github.mridang.codegen.generators.model.DocText.Unescape.SINGLE_QUOTED)
                .operationCasing(NamingConvention.SNAKE_CASE)
                .operationPrefix("call_")
                .escapesReservedParameters()
                .injectedArguments("_param", "options", "server", "request_content_type", "path",
                        "server_url", "query_params", "header_params", "cookie_parts", "cookie_value",
                        "request_body", "declared_consumes", "resolved_content_type", "result", "timeout",
                        "headers", "max_retries", "raw_query", "raw_body", "omit_headers", "request_url",
                        "should_retry")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                .reserved(KEYWORDS)
                .escape(EscapeRule.PREFIX, "_")
                .reservedFor(CasingKind.FIELD, fieldReserved, EscapeRule.PREFIX, "_")
                .reservedFor(CasingKind.ENUM_MEMBER, REFUSED_ENUM_MEMBERS, EscapeRule.SUFFIX, "_")
                .taken(CasingKind.ENUM_MEMBER, ENUM_OWN_CONSTANTS)
                // A field written in capitals only (MAX_RETRIES) is lowercased before snake casing.
                .uppercaseNames(UppercaseNames.LOWERCASE_FIRST)
                .digitPrefix("n")
                // A constant starts with an upper-case letter, so an enum class is never named
                // from a field that starts with an underscore (_method, __refvalue) as it is.
                .invalidTypeStart("_")
                .caseSensitiveFiles(true)
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
                .scalar(ScalarKind.BOOL, "Boolean")
                .scalar(ScalarKind.INT32, "Integer")
                .scalar(ScalarKind.INT64, "Integer")
                .scalar(ScalarKind.FLOAT32, "Float")
                .scalar(ScalarKind.FLOAT64, "Float")
                .scalar(ScalarKind.DECIMAL, "BigDecimal")
                .scalar(ScalarKind.DATE, "Date")
                .scalar(ScalarKind.DATE_TIME, "Time")
                .scalar(ScalarKind.UUID, "String")
                .scalar(ScalarKind.URI, "String")
                .scalar(ScalarKind.BYTES, "String")
                .scalar(ScalarKind.ANY, "Object")
                .scalar(ScalarKind.NULL, "NilClass")
                .scalar(ScalarKind.INT16, "Integer")
                // An enum's raw type is its RBS signature type, and RBS spells a boolean bool.
                .enumRawType(Literal.Kind.BOOL, "bool")
                // Only a double or a float is a Float: a number with no format keeps its precision.
                .scalar(ScalarKind.NUMBER, "BigDecimal")
                // format: time is the tod gem's Tod::TimeOfDay; Ruby's stdlib has no time of day.
                .scalar(ScalarKind.TIME, "Tod::TimeOfDay")
                // format: duration is the iso8601 gem's ISO8601::Duration; the stdlib has no parser.
                .scalar(ScalarKind.DURATION, "ISO8601::Duration")
                // A file part is an IO-like File, not the base64 String of a byte payload.
                .scalar(ScalarKind.BINARY, "File")
                .list("Array<{0}>")
                .map("Hash<String, {0}>")
                .set("Set<{0}>")
                .extraType("ipv4", "IPAddr")
                .extraType("ipv6", "IPAddr")
                .scalar(ScalarKind.IPV4, "IPAddr")
                .scalar(ScalarKind.IPV6, "IPAddr")
                .modelFormatScalar("string", "ipv4", ScalarKind.IPV4)
                .modelFormatScalar("string", "ipv6", ScalarKind.IPV6)
                // A variant accessor is named from its type, so a numbered class keeps its number.
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "Of", false)
                .extraType("array", "Array")
                .extraType("set", "Set")
                .extraType("List", "Array")
                .extraType("map", "Hash")
                .container(Container.LIST, "Array", "Array")
                .container(Container.SET, "Set", "Set")
                .container(Container.MAP, "Hash", "Hash")
                .primitives(PRIMITIVES)
                .fieldCell(Presence.REQUIRED, plain)
                .fieldCell(Presence.REQUIRED_NULLABLE, plain)
                .fieldCell(Presence.OPTIONAL, plain)
                .fieldCell(Presence.OPTIONAL_NULLABLE, plain)
                .literal(Literal.Kind.STRING, "'{0}'")
                // A single-quoted string has no escape for a control character, so a value that
                // holds one is written double-quoted.
                .controlStringPattern("\"{0}\"")
                // RuboCop Style/NumericLiterals: five or more digits are grouped (9_000_000_000).
                .digitGrouping(5, "_")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "{0}")
                // A stream or file object is no value a JSON payload can carry, so it takes no default.
                .defaultlessKinds(ScalarKind.BINARY)
                .defaultForm(DefaultForm.TIME, "Tod::TimeOfDay.parse('{0}').freeze")
                .defaultForm(DefaultForm.DURATION, "ISO8601::Duration.new('{0}').freeze")
                .defaultForm(DefaultForm.BYTES, "\"{2}\".b.freeze")
                .defaultForm(DefaultForm.IPV4, "IPAddr.new('{0}').freeze")
                .defaultForm(DefaultForm.IPV6, "IPAddr.new('{0}').freeze")
                .defaultForm(DefaultForm.DECIMAL, "BigDecimal('{0}').freeze")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}::{1}")
                // A date and a date-time are the values ObjectSerializer decodes, frozen.
                .defaultForm(DefaultForm.DATE, "Date.iso8601('{0}').freeze")
                .defaultForm(DefaultForm.DATE_TIME, "Time.iso8601('{0}').freeze")
                .defaultForm(DefaultForm.MODEL, "{0}.new({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
                .modelFieldSeparator(", ")
                // dry-types shares a default value between instances, so a container default is
                // frozen (D225), and a map's keys are strings, as a decoded map has.
                .defaultForm(DefaultForm.LIST, "[{0}].freeze")
                .defaultForm(DefaultForm.SET, "Set[{0}].freeze")
                .defaultForm(DefaultForm.EMPTY_SET, "Set[].freeze")
                .defaultForm(DefaultForm.MAP, "{ {0} }.freeze")
                .defaultForm(DefaultForm.EMPTY_MAP, "{}.freeze")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0} => {1}")
                // A single matched branch is the bare variant, with no wrapper.
                .defaultForm(DefaultForm.UNION, "{1}")
                .defaultForm(DefaultForm.NULL, "nil")
                // Inline enum elements are written as members, each child of a discriminated parent
                // defaults its discriminator, and an enum-typed discriminator keeps the string.
                // An inline enum is a class nested in its model, reached with ::.
                .nestsInlineEnums(true)
                // A field's default is the decided one; a $ref enum with a sibling default takes the member.
                .decidedDefaults(true)
                .refSiblingEnumDefaultIsMember(true)
                // An inline enum is named from its field: StatusEnum.
                .inlineEnumName("{0}Enum")
                .qualifiesOwnNestedTypes(true)
                .nestingSeparator("::")
                .defaultRules(true, true)
                .importLine("require '{0}'")
                .builtinTypes(java.util.List.of("String", "Boolean", "Integer", "Float", "Date", "Time", "Object", "NilClass", "File", "Array", "Hash", "Set", "Tod", "ISO8601", "SecretString"))
                .layout("lib/{modulePath}/models", "{Name}.rb")
                .apiLayout("lib/{modulePath}/api")
                .importFor("BigDecimal", "bigdecimal")
                .importFor("IPAddr", "ipaddr")
                // A free-form object property is the any type, as in the other SDKs.
                .freeFormObject("Object")
                .forms(ObjectForm.CLASS, EnumForm.CLASS_CONSTANTS, UnionForm.TAGGED_DISPATCH)
                .build();
    }
}
