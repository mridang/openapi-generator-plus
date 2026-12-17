package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.samskivert.mustache.Mustache;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecidedClientTest {

  private final Map<String, Object> data = new HashMap<>();
  private final DecidedClient client = DecidedClient.of(data);

  @Test
  void eachMemberReadsTheDecisionItIsNamedFor() throws ReflectiveOperationException {
    int members = 0;
    for (final java.lang.reflect.Method method : DecidedClient.class.getDeclaredMethods()) {
      final String name = method.getName();
      if (!name.startsWith("client")) {
        continue;
      }
      final String key = Character.toLowerCase(name.charAt(6)) + name.substring(7);
      assertNull(method.invoke(client), name);
      data.put(key, name);
      assertEquals(name, method.invoke(client), name);
      members++;
    }
    assertEquals(43, members);
  }

  @Test
  void aTemplateSeesWhatIsDecidedAfterTheViewWasBuilt() {
    data.put("decided", client);
    data.put("hasDigestAuth", true);
    assertEquals(
        "digest",
        Mustache.compiler()
            .compile("{{#decided.clientHasDigestAuth}}digest{{/decided.clientHasDigestAuth}}")
            .execute(data));
  }
}
