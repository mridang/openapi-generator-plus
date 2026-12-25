package org.openapitools.codegen;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;

/** A generator as an upstream stage sees it: one of its methods hands over results that were made before. */
final class ConfigView {

    private static final Object[] NO_ARGUMENTS = {};

    private ConfigView() {}

    /**
     * A view of a generator.
     *
     * @param config the generator, which every call goes to that is not answered
     * @param method the name of the method that hands over results
     * @param answer the result for the arguments of a call, or null to let the generator make it
     * @return the view
     */
    static CodegenConfig answering(CodegenConfig config, String method, Function<Object[], Object> answer) {
        return answering(config, Map.of(method, answer));
    }

    /**
     * A view of a generator that answers several methods.
     *
     * @param config the generator, which every call goes to that is not answered
     * @param answers by the name of a method, the result for the arguments of a call (an empty array for a method
     *     that has none), or null to let the generator make it
     * @return the view
     */
    static CodegenConfig answering(CodegenConfig config, Map<String, Function<Object[], Object>> answers) {
        return (CodegenConfig) Proxy.newProxyInstance(CodegenConfig.class.getClassLoader(),
                new Class<?>[] {CodegenConfig.class}, (proxy, called, arguments) -> {
                    final Function<Object[], Object> answer = answers.get(called.getName());
                    if (answer != null) {
                        final Object made = answer.apply(arguments == null ? NO_ARGUMENTS : arguments);
                        if (made != null) {
                            return made;
                        }
                    }
                    try {
                        return called.invoke(config, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause() == null ? e : e.getCause();
                    }
                });
    }
}
