package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustFileViewTest {

    private final Map<String, Object> data = new HashMap<>();
    private final RustFileView view =
            new RustFileView(data, new DocText(RustModelDescriptor.DESCRIPTOR), text -> "<" + text + ">");

    @Test
    void theApplicationNameIsAbsentWithoutOne() {
        assertEquals(List.of(), view.appNameComments());
        data.put("appName", "");
        assertEquals(List.of(), view.appNameComments());
    }

    @Test
    void theApplicationNameIsWrittenAsAHeaderComment() {
        data.put("appName", "Shop");
        assertEquals(List.of("<Shop>"), view.appNameComments());
    }

    @Test
    void theDescriptionIsAbsentWithoutOne() {
        assertEquals(List.of(), view.descriptionComments());
    }

    @Test
    void theDescriptionIsWrittenAsAHeaderComment() {
        data.put("appDescriptionProse", "Sells things");
        assertEquals(List.of("<Sells things>"), view.descriptionComments());
    }

    @Test
    void theVersionIsEmptyWithoutOne() {
        assertEquals("", view.versionComment());
    }

    @Test
    void theVersionIsWrittenAsADocComment() {
        data.put("version", "1.2.3");
        assertEquals("1.2.3", view.versionComment());
    }
}
