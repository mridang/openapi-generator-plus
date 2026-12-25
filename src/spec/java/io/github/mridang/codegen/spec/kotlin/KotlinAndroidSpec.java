package io.github.mridang.codegen.spec.kotlin;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractIntegrationSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Builds an app that uses the generated SDK the way an Android release build does (D981). The app is the Gradle
 * project in {@code src/spec/resources/android}, and it holds no rule for the SDK, so the rules in the SDK's jar have
 * to be enough. R8 shrinks it twice: to class files, which run on the JVM and must print what the app prints before
 * it is shrunk, and to DEX code for API level 26, which must build against the platform an app compiles with. The jar
 * of the SDK is also checked for calls that Android 8.0 does not have.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-kotlin")
public class KotlinAndroidSpec extends AbstractIntegrationSpec implements KotlinSpec {

    private static final String PROBE = "/android-probe";

    private static final String PLATFORM = "platform-35_r02.zip";

    private static final String PLATFORM_SHA256 = "0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0";

    @Override
    protected String[] getBuildCommands() {
        return new String[] {
            "cd /tmp && curl -fsS --retry 5 --retry-all-errors -O https://dl.google.com/android/repository/" + PLATFORM
                    + " && echo '" + PLATFORM_SHA256 + "  " + PLATFORM + "' | sha256sum --check"
                    + " && unzip -qoj " + PLATFORM + " '*/android.jar' -d /tmp",
            "cp -r " + PROBE + " /work/android-probe && cd /work/android-probe"
                    + " && gradle check --console=plain -PandroidJar=/tmp/android.jar"
        };
    }

    @Test
    void aShrunkAppBehavesAsItDidBeforeAndUsesOnlyWhatAndroidHas() {
        copyToRuntimeContainer("android", PROBE);

        ExecResult result = executeInRuntimeContainer(getBuildCommands());

        assertThat(result.isSuccess())
                .withFailMessage("The shrunk app does not work:\n%s", result.output())
                .isTrue();
    }
}
