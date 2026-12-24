package io.github.mridang.codegen.wasm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mridang.codegen.InMemoryGenerator;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.Consumer;
import org.graalvm.webimage.api.JS;
import org.graalvm.webimage.api.JSObject;
import org.graalvm.webimage.api.JSString;

/**
 * Offers {@link InMemoryGenerator} to JavaScript. The main method puts one function on the global object, and the
 * script that loads the bundle calls it; every value that passes between the two is a string of JSON, because a
 * string is the one type that both sides copy in one step.
 */
public final class BrowserGenerator {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A function JavaScript can call. */
    @FunctionalInterface
    interface Call {

        /**
         * Generates one SDK.
         *
         * @param document the OpenAPI document
         * @param language the language
         * @param options the options as a JSON object of strings
         * @param written a function that is called with the path of each file
         * @return the answer, see {@link #answer}
         */
        JSString generate(JSString document, JSString language, JSString options, JSObject written);
    }

    private BrowserGenerator() {
    }

    /**
     * Publishes the function and the languages.
     *
     * @param args not used
     * @throws JsonProcessingException never, the names of the languages are plain strings
     */
    public static void main(String[] args) throws JsonProcessingException {
        // A date in a document is printed in the time zone of the generator, which is UTC in its Docker image.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        publish((document, language, options, written) ->
                JSString.of(answer(document.asString(), language.asString(), options.asString(),
                        file -> report(written, JSString.of(file)))),
                JSString.of(JSON.writeValueAsString(InMemoryGenerator.languages())));
    }

    @JS(args = {"generate", "languages"}, value = """
            globalThis.openapiGeneratorPlus = {
                generate: (document, language, options, written) => generate(document, language, options, written),
                languages: JSON.parse(languages),
            };
            """)
    private static native void publish(Call generate, JSString languages);

    @JS(args = {"written", "file"}, value = "written(file);")
    private static native void report(JSObject written, JSString file);

    /**
     * Generates and answers with {@code {"files": {path: text}}}, or with {@code {"error": message}} that names
     * every cause.
     *
     * @param document the OpenAPI document
     * @param language the language
     * @param options the options as a JSON object of strings
     * @param written told the path of each file
     * @return the answer as JSON
     */
    static String answer(String document, String language, String options, Consumer<String> written) {
        try {
            final Map<String, String> files = new LinkedHashMap<>();
            InMemoryGenerator.generate(document, language, JSON.readValue(options, new TypeReference<>() { }),
                            written)
                    .forEach((name, content) -> files.put(name, new String(content, StandardCharsets.UTF_8)));
            return JSON.writeValueAsString(Map.of("files", files));
        } catch (JsonProcessingException | RuntimeException | Error e) {
            return "{\"error\":" + quoted(message(e)) + "}";
        }
    }

    private static String quoted(String text) {
        try {
            return JSON.writeValueAsString(text);
        } catch (JsonProcessingException e) {
            return "\"The generator failed.\"";
        }
    }

    private static String message(Throwable failure) {
        final StringBuilder text = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            final String line = cause.getMessage() == null ? cause.getClass().getName() : cause.getMessage();
            if (text.indexOf(line) < 0) {
                text.append(text.length() == 0 ? "" : "\n").append(line);
            }
        }
        return text.toString();
    }
}
