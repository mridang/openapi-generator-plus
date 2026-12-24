package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ruby.RubyRbiTypes.Form;
import io.github.mridang.codegen.generators.ruby.RubyRbiTypes.Parameter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Validates how a type and a method form of an RBS signature are spelled for Sorbet. */
class RubyRbiTypesTest {

    @Test
    void aTypeTakesItsSorbetSpelling() {
        assertSpelled("String", "String");
        assertSpelled("bool", "T::Boolean");
        assertSpelled("untyped", "T.untyped");
        assertSpelled("top", "T.untyped");
        assertSpelled("bot", "T.noreturn");
        assertSpelled("nil", "NilClass");
        assertSpelled("void", "T.untyped");
        assertSpelled("self", "T.self_type");
        assertSpelled("instance", "T.attached_class");
        assertSpelled("Models::Pet", "Models::Pet");
        assertSpelled("::Petstore::Client::BodySource", "::Petstore::Client::BodySource");
        assertSpelled("Array[String]", "T::Array[String]");
        assertSpelled("Array", "T::Array[T.untyped]");
        assertSpelled("Hash", "T::Hash[T.untyped, T.untyped]");
        assertSpelled("Hash[String, Array[Models::Pet]]", "T::Hash[String, T::Array[Models::Pet]]");
        assertSpelled("Set[Integer]", "T::Set[Integer]");
        assertSpelled("Range[Integer]", "T::Range[Integer]");
        assertSpelled("Enumerator[String, void]", "T::Enumerator[String]");
        assertSpelled("ApiResult[nil]", "ApiResult[NilClass]");
        assertSpelled("ObjectSpace::WeakMap[BigDecimal, Integer]", "ObjectSpace::WeakMap");
        assertSpelled("[Integer, Array[String]]", "[Integer, T::Array[String]]");
        assertSpelled("singleton(Errors::NetworkException)", "T.class_of(Errors::NetworkException)");
        assertSpelled(":body", "Symbol");
        assertSpelled("\"text\"", "String");
        assertSpelled("'text'", "String");
        assertSpelled("-3", "Integer");
        assertSpelled("A & B", "T.all(A, B)");
    }

    @Test
    void aUnionWithNilIsOneNilableType() {
        assertSpelled("String?", "T.nilable(String)");
        assertSpelled("untyped?", "T.untyped");
        assertSpelled("nil?", "NilClass");
        assertSpelled("String??", "T.nilable(String)");
        assertSpelled("String | nil", "T.nilable(String)");
        assertSpelled("String | Integer", "T.any(String, Integer)");
        assertSpelled("(String | Integer)?", "T.nilable(T.any(String, Integer))");
        assertSpelled("String? | Integer", "T.nilable(T.any(String, Integer))");
        assertSpelled("String | untyped", "T.untyped");
        assertSpelled("(Numeric | false)?", "T.nilable(T.any(Numeric, FalseClass))");
        assertSpelled("String | :body | \"x\"", "T.any(String, Symbol)");
        assertSpelled("Array[String?]?", "T.nilable(T::Array[T.nilable(String)])");
    }

    @Test
    void aProcTakesTheProcSpellingAndOneSorbetCannotStateIsUntyped() {
        assertSpelled("^() -> void", "T.proc.void");
        assertSpelled("^(String) -> untyped", "T.proc.params(arg0: String).returns(T.untyped)");
        assertSpelled("(^() -> String)?", "T.nilable(T.proc.returns(String))");
        assertSpelled("^(?bool) -> Integer", "T.proc.params(arg0: T::Boolean).returns(Integer)");
        assertSpelled("^(*untyped) -> String", "T.untyped");
        assertSpelled("^(name: String) -> String", "T.untyped");
    }

    @Test
    void anInterfaceIsUntypedAtAnyDepth() {
        assertEquals("T.untyped", RubyRbiTypes.of("_CallHook", Map.of()));
        assertEquals("T.untyped", RubyRbiTypes.of("Api::_PetApiInterface?", Map.of()));
        assertEquals("T::Hash[String, T.untyped]", RubyRbiTypes.of("Hash[String, _ContentDecoder]", Map.of()));
        assertEquals("T.proc.returns(T.untyped)", RubyRbiTypes.of("^() -> _PageWalker[T, C]", Map.of()));
    }

    @Test
    void aNameInScopeTakesWhatItStandsForAndAPathDoesNot() {
        final Map<String, String> names = Map.of("T", "Elem", "SecretString", "::Sdk::SecretString");
        assertEquals("T::Array[Elem]", RubyRbiTypes.of("Array[T]", names));
        assertEquals("T.nilable(::Sdk::SecretString)", RubyRbiTypes.of("SecretString?", names));
        assertEquals("Models::T", RubyRbiTypes.of("Models::T", names));
    }

    @Test
    void everyWayToPassAParameterKeepsItsNameOrTakesOne() {
        final Form form = form("(String id, ?Integer?, *String, name: bool, ?size: Integer, **untyped) -> void");
        assertEquals(
                List.of(
                        "id",
                        "arg1 = T.unsafe(nil)",
                        "*args",
                        "name:",
                        "size: T.unsafe(nil)",
                        "**kwargs"),
                form.parameters().stream().map(Parameter::declaration).toList());
        assertEquals(
                List.of("String", "T.nilable(Integer)", "String", "T::Boolean", "Integer", "T.untyped"),
                form.parameters().stream().map(Parameter::type).toList());
        assertEquals(RubyRbiTypes.VOID, form.returns());
        assertNull(form.block());
    }

    @Test
    void anOptionalParameterOfAnAbsoluteTypeIsNotReadAsAKeyword() {
        final Form form = form("(?::Sdk::ApiClient? api_client) -> void");
        assertEquals("api_client = T.unsafe(nil)", form.parameters().getFirst().declaration());
        assertEquals("T.nilable(::Sdk::ApiClient)", form.parameters().getFirst().type());
    }

    @Test
    void aBlockIsAProcAndAnOptionalOneIsNilable() {
        assertEquals("T.proc.params(arg0: String).void", form("() { (String) -> void } -> self").block());
        assertEquals("T.nilable(T.proc.void)", form("() ?{ () -> void } -> self").block());
    }

    @Test
    void aTypeParameterOfTheMethodHidesTheOneOfTheClass() {
        final Form form = new RubyRbiTypes("[T] (T?) { () -> T } -> Array[T]", Map.of("T", "Elem")).forms().getFirst();
        assertEquals(List.of("T"), form.typeParameters());
        assertEquals("T.nilable(T.type_parameter(:T))", form.parameters().getFirst().type());
        assertEquals("T.proc.returns(T.type_parameter(:T))", form.block());
        assertEquals("T::Array[T.type_parameter(:T)]", form.returns());
    }

    @Test
    void theFormsOfAnOverloadedMethodKeepTheirOrder() {
        final List<Form> forms =
                new RubyRbiTypes("() { (String) -> void } -> self | () -> Enumerator[String, self]", Map.of()).forms();
        assertEquals(
                List.of("T.self_type", "T::Enumerator[String]"), forms.stream().map(Form::returns).toList());
    }

    @Test
    void aTypeThatCannotBeReadFailsWithItsText() {
        assertUnreadable("Array[String", "']' expected");
        assertUnreadable("String)", "the end");
        assertUnreadable("{a: String}", "a name");
        assertUnreadable("String % Integer", "an unknown character");
    }

    private static void assertSpelled(final String rbs, final String rbi) {
        assertEquals(rbi, RubyRbiTypes.of(rbs, Map.of()), rbs);
    }

    private static void assertUnreadable(final String rbs, final String reason) {
        final IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> RubyRbiTypes.of(rbs, Map.of()));
        final String message = String.valueOf(failure.getMessage());
        assertTrue(message.contains("\"" + rbs + "\""), message);
        assertTrue(message.contains(reason), message);
    }

    private static Form form(final String rbs) {
        return new RubyRbiTypes(rbs, Map.of()).forms().getFirst();
    }
}
