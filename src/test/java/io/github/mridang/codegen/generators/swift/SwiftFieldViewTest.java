package io.github.mridang.codegen.generators.swift;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.plainString;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;

/** The choices of a field view are exercised end to end by the goldens; this pins their contract. */
class SwiftFieldViewTest {

    @Test
    void aRedactedPropertyMirrorsItsMask() {
        assertEquals("\"***\" as Any", SwiftFieldView.mirroredValue(true, "password", false));
        assertEquals("name as Any", SwiftFieldView.mirroredValue(false, "name", false));
    }

    @Test
    void anOptionalRedactedPropertyMirrorsItsMaskWhenSetAndNilWhenNot() {
        assertEquals("password.map { _ in \"***\" } as Any", SwiftFieldView.mirroredValue(true, "password", true));
    }

    @Test
    void anInitialiserParameterDefaultsToItsSchemaDefaultThenToNilWhenOptional() {
        assertEquals(" = 3", SwiftFieldView.initDefault("3", true));
        assertEquals(" = 3", SwiftFieldView.initDefault("3", false));
        assertEquals(" = nil", SwiftFieldView.initDefault(null, false));
        assertEquals("", SwiftFieldView.initDefault(null, true));
    }

    @Test
    void aTupleElementIsReachedByItsIndex() {
        assertEquals(List.of(".0", ".1"), SwiftFieldView.memberAccess(List.of("0", "1")));
    }

    @Test
    void aTupleIsComparedByItsArityAndAnyOtherPropertyByEquality() {
        assertEquals("ObjectSerializer.sameTuple3(lhs.pair, rhs.pair)", SwiftFieldView.equality("pair", 3));
        assertEquals("lhs.name == rhs.name", SwiftFieldView.equality("name", null));
        assertEquals("lhs.`default` == rhs.`default`", SwiftFieldView.equality("`default`", null));
    }

    @Test
    void aFormattedTextIsCheckedByItsFormat() {
        assertEquals(
                List.of("try container.requireAbsoluteUri(self.link, forKey: .link)"),
                fieldOf(string("uri")).formatCheckLines());
        assertEquals(
                List.of("try container.requireIpAddress(self.link, format: \"ipv4\", forKey: .link)"),
                fieldOf(string("ipv4")).formatCheckLines());
        assertEquals(
                List.of("try container.requireIpAddress(self.link, format: \"ipv6\", forKey: .link)"),
                fieldOf(string("ipv6")).formatCheckLines());
        assertEquals(List.of(), fieldOf(string("password")).formatCheckLines());
    }

    @Test
    void aListOfDatesIsReadThroughAHelperThatNamesTheFailingItem() {
        assertEquals(
                List.of("self.link = try container.decode([String].self, forKey: .link, through: {"
                        + " try ObjectSerializer.each($0) { try ObjectSerializer.decodeDate($0) } })"),
                fieldOf(new ArraySchema().items(string("date"))).requiredContainerReadLines());
    }

    private static SwiftFieldView fieldOf(final Schema<?> schema) {
        final @Nullable DecidedModel model = SharedModelGenerator
                .generate(Map.<String, Schema<?>>of("Page", object(Map.<String, Schema<?>>of("link", schema), "link")), SwiftModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Page"));
        return new SwiftFieldView(Objects.requireNonNull(model).fields().get(0), 0, true);
    }

    private static SwiftFieldView view(final Schema<?> schema, final boolean required) {
        final Map<String, Schema<?>> properties = Map.of("link", schema);
        final DecidedModel model = Objects.requireNonNull(SharedModelGenerator
                .generate(Map.<String, Schema<?>>of(
                        "Page", required ? object(properties, "link") : object(properties)), SwiftModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Page")));
        model.spellPresence(new BetterSwiftCodegen().fieldSyntax());
        return new SwiftFieldView(model.fields().get(0), 0, true);
    }

    @Test
    void aPlainPropertyIsReadAndWrittenByItsPresence() {
        assertEquals(List.of("self.link = try container.decode(String.self, forKey: .link)"),
                view(plainString(), true).readLines());
        assertEquals(List.of("self.link = try container.decodeIfPresent(String.self, forKey: .link)"),
                view(plainString(), false).readLines());
        assertEquals(List.of("try container.encode(ObjectSerializer.ordered(self.link), forKey: .link)"),
                view(plainString(), true).writeLines());
        assertEquals(List.of("try container.encodeIfPresent(ObjectSerializer.ordered(self.link), forKey: .link)"),
                view(plainString(), false).writeLines());
    }

    @Test
    void aPropertyWithADefaultIsReadByAFormOfItsOwn() {
        assertEquals(List.of(), view(withDefault(plainString(), "x"), false).readLines());
    }

    @Test
    void aTemporalPropertyIsReadAndWrittenThroughItsCodec() {
        assertEquals(
                List.of("self.link = try container.decode(String.self, forKey: .link, through: ObjectSerializer.decodeDate)"),
                view(string("date"), true).readLines());
        assertEquals(
                List.of("self.link = try container.decodeIfPresent("
                        + "String.self, forKey: .link, through: ObjectSerializer.decodeDate)"),
                view(string("date"), false).readLines());
        assertEquals(List.of("try container.encode(try ObjectSerializer.encodeDate(self.link), forKey: .link)"),
                view(string("date"), true).writeLines());
        assertEquals(
                List.of("try container.encodeIfPresent(try self.link.map { try ObjectSerializer.encodeDate($0) },"
                        + " forKey: .link)"),
                view(string("date"), false).writeLines());
        assertEquals(List.of(), view(array(string("date")), true).readLines());
        assertEquals(List.of(), view(array(string("date")), true).writeLines());
    }

    @Test
    void aDecimalPropertyIsReadAndWrittenAsText() {
        assertEquals(
                List.of("self.link = try container.decode("
                        + "String.self, forKey: .link, through: ObjectSerializer.decodeDecimalString)"),
                view(string("decimal"), true).readLines());
        assertEquals(
                List.of("self.link = try container.decode(String?.self, forKey: .link,"
                        + " through: { try $0.map(ObjectSerializer.decodeDecimalString) })"),
                view(nullable(string("decimal")), true).readLines());
        assertEquals(
                List.of("self.link = try container.decodeIfPresent("
                        + "String.self, forKey: .link, through: ObjectSerializer.decodeDecimalString)"),
                view(string("decimal"), false).readLines());
        assertEquals(List.of("try container.encode(self.link.description, forKey: .link)"),
                view(string("decimal"), true).writeLines());
        assertEquals(List.of("try container.encodeIfPresent(self.link.map { $0.description }, forKey: .link)"),
                view(string("decimal"), false).writeLines());
    }

    @Test
    void aUuidIsWrittenInLowerCase() {
        assertEquals(List.of("try container.encode(self.link.uuidString.lowercased(), forKey: .link)"),
                view(string("uuid"), true).writeLines());
        assertEquals(List.of("try container.encodeIfPresent(self.link?.uuidString.lowercased(), forKey: .link)"),
                view(string("uuid"), false).writeLines());
        assertEquals(List.of("try container.encode(ObjectSerializer.lowercaseUuids(self.link), forKey: .link)"),
                view(array(string("uuid")), true).writeLines());
        assertEquals(
                List.of("try container.encodeIfPresent(self.link.map { ObjectSerializer.lowercaseUuids($0) },"
                        + " forKey: .link)"),
                view(array(string("uuid")), false).writeLines());
    }

    @Test
    void aPropertyIsAddedToTheHasherWhole() {
        assertEquals(List.of("hasher.combine(link)"), view(plainString(), true).hashLines());
    }

    @Test
    void everyChoiceIsReadByATemplateTheWayItsTypeSays() throws IOException {
        final String templates = templates();
        int choices = 0;
        for (Method method : SwiftFieldView.class.getDeclaredMethods()) {
            final String name = method.getName();
            if (!(name.endsWith("Reads") || name.endsWith("Writes") || name.endsWith("Checks")
                    || name.endsWith("Containers") || name.endsWith("Lines"))) {
                continue;
            }
            final Class<?> type = method.getReturnType();
            if (List.class.isAssignableFrom(type)) {
                assertTrue(templates.contains("{{#" + name + "}}"), name + " is a list a template loops over");
            } else if (type == boolean.class) {
                assertTrue(templates.contains("{{#when." + name + "}}") || templates.contains("{{^when." + name + "}}"),
                        name + " is a flag a template reads through when");
            } else if (type == String.class) {
                assertTrue(templates.contains("{{#opt." + name + "}}") || templates.contains("{{{opt." + name + "}}}"),
                        name + " is a text a template reads through opt");
            } else {
                fail(name + " returns " + type + ", which no template reads");
            }
            choices++;
        }
        assertTrue(choices >= 20);
    }

    private static String templates() throws IOException {
        try (Stream<Path> files = Files.walk(Paths.get("src/main/resources/templates/swift"))) {
            final StringBuilder all = new StringBuilder();
            for (final Path file : files.filter(f -> f.toString().endsWith(".mustache")).collect(java.util.stream.Collectors.toList())) {
                all.append(Files.readString(file));
            }
            return all.toString();
        }
    }
}
