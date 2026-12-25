package io.github.mridang.codegen.generators.operation;

import java.util.Map;
import javax.annotation.Nullable;

/**
 * Reads the switch that turns retries off for one operation (D1102). The document writes it as Fern
 * does, {@code x-fern-retries: {disabled: true}} on the operation, so a document that already carries
 * the hint needs no change. Any other content of the extension has no effect.
 */
public final class RetrySwitch {

    /** The operation extension that is read. */
    static final String EXTENSION = "x-fern-retries";

    private RetrySwitch() {}

    /**
     * Whether the extensions of an operation turn its retries off.
     *
     * @param extensions the extensions of the operation, or null when it has none
     * @return true only when the switch is present and set
     */
    public static boolean isOff(@Nullable Map<String, Object> extensions) {
        return extensions != null
                && extensions.get(EXTENSION) instanceof Map<?, ?> retries
                && retries.get("disabled") instanceof Boolean disabled
                && disabled;
    }
}
