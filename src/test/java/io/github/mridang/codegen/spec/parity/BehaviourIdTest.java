package io.github.mridang.codegen.spec.parity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BehaviourIdTest {

  @Test
  void shouldSquashEveryNamingStyleToTheSameKey() {
    assertThat(BehaviourId.squash("retriesOn503")).isEqualTo("retrieson503");
    assertThat(BehaviourId.squash("test_retries_on_503")).isEqualTo("testretrieson503");
    assertThat(BehaviourId.squash("TestTransport_RetriesOn503")).isEqualTo("testtransportretrieson503");
    assertThat(BehaviourId.squash("retries on 503")).isEqualTo("retrieson503");
  }

  @Test
  void shouldAcceptOnlyLettersThenExactlyThreeDigitsAsACatalogueId() {
    assertThat(BehaviourId.CATALOGUE_ID.matcher("transport014").matches()).isTrue();
    assertThat(BehaviourId.CATALOGUE_ID.matcher("authoauthtwo031").matches()).isTrue();
    assertThat(BehaviourId.CATALOGUE_ID.matcher("transport14").matches()).isFalse();
    assertThat(BehaviourId.CATALOGUE_ID.matcher("transport0145").matches()).isFalse();
    assertThat(BehaviourId.CATALOGUE_ID.matcher("oauth2014").matches()).isFalse();
  }
}
