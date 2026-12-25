package io.github.mridang.codegen.spec.ruby;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractIntegrationSpec;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies the RBI definitions the gem ships (D480) with Sorbet itself: they pass on their own, the
 * shipped example passes against them, and a caller's mistake is reported. Sorbet is a glibc binary, so
 * this spec runs in the Debian image and not in the Alpine one of the other Ruby specs.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-ruby")
public class RubySorbetSpec extends AbstractIntegrationSpec implements RubySpec {

  private static final String SORBET =
      "\"$(gem env gemdir)\"/gems/sorbet-static-*/libexec/sorbet --color=never rbi /tmp/gems.rbi ";

  /* The part of the gems the SDK depends on that its definitions name. A caller has it from Tapioca. */
  private static final String GEMS =
      """
      cat > /tmp/gems.rbi <<'RUBY'
      # typed: true
      module Dry; end
      class Dry::Struct
        def initialize(attributes = T.unsafe(nil), safe = T.unsafe(nil), &block); end
      end
      module ISO8601; class Duration; end; end
      module Tod; class TimeOfDay; end; end
      RUBY
      """;

  private static final String CALLER =
      """
      cat > /tmp/caller.rb <<'RUBY'
      # typed: true
      client = Petstore::Client::Petstore.with_token('https://example.com', 'token')
      T.assert_type!(client.pet, Petstore::Client::Api::PetApi)
      pets = client.pet.find_pets_by_status
      T.assert_type!(pets, T::Array[Petstore::Client::Models::Pet])
      T.assert_type!(pets.fetch(0).name, String)
      T.assert_type!(client.pet.find_pets_by_status_with_http_info.data, T::Array[Petstore::Client::Models::Pet])
      RUBY
      """;

  private static final String MISTAKES =
      """
      cat > /tmp/mistakes.rb <<'RUBY'
      # typed: true
      client = Petstore::Client::Petstore.with_token('https://example.com', 'token')
      client.pet.find_pets_by_status(3)
      Petstore::Client::Api::Options::FindPetsByStatusOptions.new(timeout: 'soon')
      client.pet.no_such_operation
      RUBY
      """;

  @Override
  public DockerImageName getRuntimeImage() {
    return DockerImageName.parse("ruby:4.0-slim");
  }

  @Override
  public String getImageVariant() {
    return "-sorbet";
  }

  @Override
  public List<String> getSetupCommands() {
    return List.of("gem install --no-document sorbet-static -v 0.6.13812");
  }

  @Override
  protected String[] getBuildCommands() {
    return new String[] {GEMS, CALLER};
  }

  private ExecResult check(String... commands) {
    return executeInRuntimeContainer(
        Stream.concat(Stream.of(getBuildCommands()), Stream.of(commands)).toArray(String[]::new));
  }

  @Test
  void theDefinitionsPassOnTheirOwn() {
    ExecResult result = check(SORBET);

    assertThat(result.isSuccess())
        .withFailMessage("Sorbet refuses the generated RBI files:\n%s", result.output())
        .isTrue();
  }

  @Test
  void aCallerAndTheShippedExamplePass() {
    ExecResult result = check(SORBET + "--typed=true /tmp/caller.rb examples");

    assertThat(result.isSuccess())
        .withFailMessage("Sorbet refuses a correct use of the SDK:\n%s", result.output())
        .isTrue();
  }

  @Test
  void theMistakesOfACallerAreReported() {
    ExecResult result = check(MISTAKES, SORBET + "/tmp/mistakes.rb");

    assertThat(result.isSuccess()).isFalse();
    assertThat(result.output())
        .contains("but found `Integer(3)` for argument `options`")
        .contains("but found `String(\"soon\")` for argument `timeout`")
        .contains("Method `no_such_operation` does not exist")
        .contains("Errors: 3");
  }
}
