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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Validates how a type and a method form of an RBS signature are spelled for Sorbet. */
class RubyRbiTypesTest {

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', textBlock = """
            String; String
            bool; T::Boolean
            untyped; T.untyped
            top; T.untyped
            bot; T.noreturn
            nil; NilClass
            void; T.untyped
            self; T.self_type
            instance; T.attached_class
            Models::Pet; Models::Pet
            ::Petstore::Client::BodySource; ::Petstore::Client::BodySource
            Array[String]; T::Array[String]
            Array; T::Array[T.untyped]
            Hash; T::Hash[T.untyped, T.untyped]
            Hash[String, Array[Models::Pet]]; T::Hash[String, T::Array[Models::Pet]]
            Set[Integer]; T::Set[Integer]
            Range[Integer]; T::Range[Integer]
            Enumerator[String, void]; T::Enumerator[String]
            ApiResult[nil]; ApiResult[NilClass]
            ObjectSpace::WeakMap[BigDecimal, Integer]; ObjectSpace::WeakMap
            [Integer, Array[String]]; [Integer, T::Array[String]]
            singleton(Errors::NetworkException); T.class_of(Errors::NetworkException)
            :body; Symbol
            "text"; String
            'text'; String
            -3; Integer
            A & B; T.all(A, B)
            """)
    void aTypeTakesItsSorbetSpelling(final String rbs, final String rbi) {
        assertEquals(rbi, RubyRbiTypes.of(rbs, Map.of()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            String?; T.nilable(String)
            untyped?; T.untyped
            nil?; NilClass
            String??; T.nilable(String)
            String | nil; T.nilable(String)
            String | Integer; T.any(String, Integer)
            (String | Integer)?; T.nilable(T.any(String, Integer))
            String? | Integer; T.nilable(T.any(String, Integer))
            String | untyped; T.untyped
            (Numeric | false)?; T.nilable(T.any(Numeric, FalseClass))
            String | :body | "x"; T.any(String, Symbol)
            Array[String?]?; T.nilable(T::Array[T.nilable(String)])
            """)
    void aUnionWithNilIsOneNilableType(final String rbs, final String rbi) {
        assertEquals(rbi, RubyRbiTypes.of(rbs, Map.of()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            ^() -> void; T.proc.void
            ^(String) -> untyped; T.proc.params(arg0: String).returns(T.untyped)
            (^() -> String)?; T.nilable(T.proc.returns(String))
            ^(?bool) -> Integer; T.proc.params(arg0: T::Boolean).returns(Integer)
            ^(*untyped) -> String; T.untyped
            ^(name: String) -> String; T.untyped
            """)
    void aProcTakesTheProcSpellingAndOneSorbetCannotStateIsUntyped(final String rbs, final String rbi) {
        assertEquals(rbi, RubyRbiTypes.of(rbs, Map.of()));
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

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            Array[String; ']' expected
            String); the end
            {a: String}; a name
            String % Integer; an unknown character
            """)
    void aTypeThatCannotBeReadFailsWithItsText(final String rbs, final String reason) {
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
