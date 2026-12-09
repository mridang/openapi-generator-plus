package io.github.mridang.codegen.generators.csharp;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class CSharpModelDescriptorTest {

    private static final ModelDescriptor CSHARP = CSharpModelDescriptor.DESCRIPTOR;

    private static Map<String, DecidedModel> render(Map<String, Schema<?>> components) {
        Map<String, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, DecidedModel> e : SharedModelGenerator.generate(components, CSHARP)
                .models().entrySet()) {
            out.put(e.getKey().key(), e.getValue());
        }
        return out;
    }

    private static Map<String, Schema<?>> petComponents() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("id", primitive("integer", "int64"));
        props.put("name", string(null));
        props.put("nickname", nullable(string(null)));
        props.put("photoUrls", array(string(null)));
        props.put("scores", map(primitive("integer", "int32")));
        props.put("status", ref("Status"));
        props.put("price", withDefault(primitive("number", "decimal"), 1.5));
        props.put("born", primitive("string", "date"));
        props.put("token", primitive("string", "uuid"));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props, "id", "name", "nickname"));
        c.put("Status", enumOf("available", "sold"));
        return c;
    }

    private static List<String> fields(DecidedModel model) {
        List<String> out = new ArrayList<>();
        for (DecidedModel.Field f : model.fields()) {
            out.add(f.typeText() + " " + f.name() + (f.defaultText() == null ? "" : " = " + f.defaultText()));
        }
        return out;
    }

    @Test
    void spellsEveryFieldOfAnObjectWithItsPresence() {
        assertEquals(List.of(
                "long Id",
                "string Name",
                "string? Nickname",
                "List<string>? PhotoUrls",
                "Dictionary<string, int>? Scores",
                "Status? Status",
                "decimal? Price = 1.5m",
                "DateOnly? Born",
                "Guid? Token"), fields(render(petComponents()).get("Pet")));
    }

    @Test
    void namesAndQuotesEveryEnumMember() {
        DecidedModel status = render(petComponents()).get("Status");
        List<String> members = new ArrayList<>();
        for (DecidedModel.Member m : status.members()) {
            members.add(m.name() + "=" + m.literal());
        }
        assertEquals(List.of("Available=\"available\"", "Sold=\"sold\""), members);
    }

    @Test
    void writesEachModelToItsOwnFileUnderThePackage() {
        assertEquals("{sourceFolder}/{packagePath}/{modelPackage}/Pet.cs",
                render(petComponents()).get("Pet").path());
    }

    @Test
    void theScalarTextsAreTheCSharpKeywordsAndValueTypes() {
        assertEquals(List.of("int", "long", "double", "bool", "string", "Guid", "DateTimeOffset"),
                List.of(CSHARP.scalarText(ScalarKind.INT32), CSHARP.scalarText(ScalarKind.INT64),
                        CSHARP.scalarText(ScalarKind.FLOAT64), CSHARP.scalarText(ScalarKind.BOOL),
                        CSHARP.scalarText(ScalarKind.STRING), CSHARP.scalarText(ScalarKind.UUID),
                        CSHARP.scalarText(ScalarKind.DATE_TIME)));
    }

    @Test
    void aPropertyMayNotShareTheNameOfItsModel() {
        assertFalse(CSHARP.memberMayShareTypeName());
    }

    @Test
    void aPascalCaseFieldNamedLikeAKeywordKeepsItsName() {
        assertFalse(CSHARP.escapes(CasingKind.FIELD));
    }

    @Test
    void theShadowableBuiltinsAreQualifiedGlobally() {
        assertEquals(Map.of(
                "Task", "global::System.Threading.Tasks.Task",
                "Stream", "global::System.IO.Stream",
                "Uri", "global::System.Uri",
                "File", "global::System.IO.File",
                "Type", "global::System.Type"), CSHARP.qualifiedBuiltins());
    }

    @Test
    void theObjectMembersCloneAndHashCodeAreReservedMemberNames() {
        assertEquals(Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone", "Finalize",
                "Clone", "HashCode"), CSHARP.reservedMembers());
    }

    @Test
    void aDateDefaultParsesTheIsoTextInvariantly() {
        assertEquals("global::System.DateOnly.Parse(\"2024-01-02\","
                + " global::System.Globalization.CultureInfo.InvariantCulture)",
                CSHARP.defaultLiteral(DefaultForm.DATE, "2024-01-02"));
    }

    @Test
    void aMapDefaultIsATargetTypedNewWithIndexedEntries() {
        String entry = CSHARP.defaultLiteral(DefaultForm.MAP_ENTRY, "\"a\"", "1");
        assertEquals("new() { [\"a\"] = 1 }", CSHARP.defaultLiteral(DefaultForm.MAP, entry));
    }

    @Test
    void aUriDefaultIsASystemUriAndAFloatDefaultTakesTheFloatSuffix() {
        assertEquals(List.of("new global::System.Uri(\"https://x\")", "1.5f", "TypeEnum.Sqs"),
                List.of(CSHARP.defaultLiteral(DefaultForm.URI, "https://x"),
                        ModelDescriptor.fill(CSHARP.literal(Literal.Kind.FLOAT32), "1.5"),
                        CSHARP.defaultLiteral(DefaultForm.DISCRIMINATOR_MEMBER, "TypeEnum", "Sqs")));
    }

    @Test
    void aUnionDefaultBoxesTheBranchAsAnObjectAndAnIntegerLongTakesItsSuffix() {
        assertEquals(List.of("new Measure((object)7L)", "new Measure((object)\"a\")", "null"),
                java.util.Arrays.asList(CSHARP.unionDefault("Measure", "long", "7"),
                        CSHARP.unionDefault("Measure", "string", "\"a\""),
                        String.valueOf(CSHARP.unionDefault("Measure", "Pet", "x"))));
    }

    @Test
    void stringDefaultsEscapeControlCharactersAndUriReferencesStayStrings() {
        assertEquals("a\\tb\\u0001", CSHARP.escapeString("a\tb\u0001"));
        org.junit.jupiter.api.Assertions.assertTrue(CSHARP.uriReferenceIsString());
    }
}
