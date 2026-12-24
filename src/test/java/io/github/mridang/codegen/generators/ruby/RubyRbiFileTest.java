package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Validates the RBI file that is written from an RBS signature file (D480). */
class RubyRbiFileTest {

    private static final Path GOLDEN = Path.of("src/spec/resources/generated/ruby");

    @Test
    void aModelKeepsItsConstantsItsReadersAndItsMethods() {
        assertEquals("""
                # typed: true

                module Sdk::Models
                  class Pet < Dry::Struct
                    ATTRIBUTE_MAP = T.let(T.unsafe(nil), T::Hash[Symbol, String])
                    CLOSED = T.let(T.unsafe(nil), T::Boolean)

                    sig { params(kwargs: T.untyped).returns(Pet) }
                    def with(**kwargs); end

                    sig { returns(T.nilable(::Sdk::SecretString)) }
                    attr_reader :pin
                  end
                end
                """, rbi("Sdk", """
                use Sdk::SecretString

                module Sdk::Models
                  class Pet < Dry::Struct
                    ATTRIBUTE_MAP: Hash[Symbol, String]
                    CLOSED: bool
                    def with: (**untyped) -> Pet
                    attr_reader pin: SecretString?
                  end
                end
                """));
    }

    @Test
    void aWriterTakesItsTypeAndAnAccessorReturnsIt() {
        assertEquals("""
                # typed: true

                module Sdk
                  sig { params(token: String).returns(String) }
                  attr_writer :token

                  sig { returns(String) }
                  attr_accessor :target

                  sig { params(arg0: String).void }
                  def self.access_token=(arg0); end
                end
                """, rbi("Sdk", """
                module Sdk
                  attr_writer token: String
                  attr_accessor target: String
                  def self.access_token=: (String) -> void
                end
                """));
    }

    @Test
    void privateMembersVariablesAndInterfacesAreLeftOutWithTheirComments() {
        assertEquals("""
                # typed: true

                module Sdk
                  # The pool.
                  class Pool
                    LIMIT = T.let(T.unsafe(nil), Integer)

                    sig { void }
                    def close; end

                    PATTERN = T.let(T.unsafe(nil), Regexp)
                  end
                end
                """, rbi("Sdk", """
                module Sdk
                  # A hook.
                  interface _Hook
                    def start: () -> void
                  end
                  # The pool.
                  class Pool
                    @lock: Thread::Mutex
                    LIMIT: Integer
                    def close: () -> void
                    private def grow: () -> void
                    private
                    # Not for callers.
                    def shrink: () -> void
                    attr_reader parts: Array[String]
                    PATTERN: Regexp
                  end
                end
                """));
    }

    @Test
    void aGenericClassDeclaresItsMembersAndNamesNoneOfThemT() {
        assertEquals("""
                # typed: true

                module Sdk
                  class Paginator
                    extend T::Generic
                    Elem = type_member
                    C = type_member
                    include Enumerable

                    sig { params(blk: T.proc.params(arg0: Elem).void).returns(T.self_type) }
                    sig { returns(T::Enumerator[Elem]) }
                    def each(&blk); end
                  end

                  class Events
                    include Enumerable
                    extend T::Generic
                    Elem = type_member { { fixed: String } }
                  end

                  class Link < Struct
                    extend T::Generic
                    Elem = type_member { { fixed: T.untyped } }
                  end
                end
                """, rbi("Sdk", """
                module Sdk
                  class Paginator[T, C]
                    include Enumerable[T]
                    def each: () { (T) -> void } -> self
                            | () -> Enumerator[T, void]
                  end
                  class Events
                    include Enumerable[String]
                  end
                  class Link < Struct[untyped]
                  end
                end
                """));
    }

    @Test
    void ofTwoFormsThatTakeOtherParametersTheFirstIsKept() {
        assertEquals("""
                # typed: true

                module Sdk
                  sig { params(id: String).returns(Event) }
                  def self.new(id:); end
                end
                """, rbi("Sdk", """
                module Sdk
                  def self.new: (id: String) -> Event
                              | (String) -> Event
                end
                """));
    }

    @Test
    void aSignatureLongerThanTheLimitTakesOneLineForEachParameter() {
        final String type = "Configuration::With::A::Name::That::Is::Long";
        assertEquals("""
                # typed: true

                module Sdk
                  sig do
                    type_parameters(:T).params(
                      first: %1$s,
                      second: T.nilable(%1$s),
                      blk: T.proc.returns(T.type_parameter(:T))
                    ).returns(T.type_parameter(:T))
                  end
                  def self.guard(first, second = T.unsafe(nil), &blk); end
                end
                """.formatted(type), rbi("Sdk", """
                module Sdk
                  def self.guard: [T] (%1$s first, ?%1$s? second) { () -> T } -> T
                end
                """.formatted(type)));
    }

    @Test
    void aDeclarationOfAnotherGemIsLeftOutAndAFileOfNothingElseIsEmpty() {
        final String stubs = """
                $ERROR_INFO: Exception?
                module MIME
                  class Types
                    def self.type_for: (String) -> Array[untyped]
                  end
                end
                module SdkExtras
                end
                """;
        assertEquals("", rbi("Sdk::Client", stubs));
        assertEquals("""
                # typed: true

                module Sdk
                end

                module Sdk::Client
                end
                """, rbi("Sdk::Client", "module Sdk\nend\n" + stubs + "module Sdk::Client\nend\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"alias old new", "class Pet : Animal", "attr_reader"})
    void aDeclarationThatCannotBeReadFailsWithItsText(final String declaration) {
        final IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> rbi("Sdk", "module Sdk\n  " + declaration + "\nend\n"));
        final String message = String.valueOf(failure.getMessage());
        assertTrue(message.contains("\"" + declaration + "\""), message);
    }

    /** Every signature file of the golden that declares the gem has an RBI file, and there is no other. */
    @Test
    @ResourceLock(value = "generated-ruby", mode = ResourceAccessMode.READ)
    void everySignatureFileOfTheGoldenHasTheRbiFileThatIsWrittenFromIt() throws IOException {
        final List<String> expected = new ArrayList<>();
        for (final Path signature : files(GOLDEN.resolve("sig"))) {
            final String rbi = rbi("Petstore::Client", Files.readString(signature));
            if (!rbi.isEmpty()) {
                final String name = GOLDEN.resolve("sig").relativize(signature).toString();
                final String path = name.substring(0, name.length() - ".rbs".length()) + ".rbi";
                assertEquals(rbi, Files.readString(GOLDEN.resolve("rbi").resolve(path)), path);
                expected.add(path);
            }
        }
        assertEquals(expected, files(GOLDEN.resolve("rbi")).stream()
                .map(file -> GOLDEN.resolve("rbi").relativize(file).toString())
                .toList());
    }

    /** The text of the RBI file, laid out by the template as the generator does it. */
    private static String rbi(final String moduleName, final String rbs) {
        final BetterRubyCodegen codegen = new BetterRubyCodegen();
        codegen.moduleName = moduleName;
        return codegen.signatureCompanions("file.rbs", rbs).getOrDefault("rbi/file.rbi", "");
    }

    private static List<Path> files(final Path root) throws IOException {
        try (Stream<Path> found = Files.walk(root)) {
            return found.filter(Files::isRegularFile).sorted().toList();
        }
    }
}
