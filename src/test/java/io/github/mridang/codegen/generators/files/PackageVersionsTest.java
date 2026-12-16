package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PackageVersionsTest {

    @Test
    @DisplayName("each ecosystem's version rule accepts the versions its registry takes")
    void versionRulesMatchTheirEcosystems() {
        assertAll(
                () -> assertTrue(PackageVersions.isSemver("1.0.0-beta.1+build.5")),
                () -> assertFalse(PackageVersions.isSemver("1.0")),
                () -> assertTrue(PackageVersions.isPep440("2.0.0rc1")),
                () -> assertFalse(PackageVersions.isPep440("v2")),
                () -> assertTrue(PackageVersions.isMavenVersion("1.0-SNAPSHOT")),
                () -> assertFalse(PackageVersions.isMavenVersion("1.0 beta")),
                () -> assertTrue(PackageVersions.isGemVersion("1.0.0.pre")),
                () -> assertFalse(PackageVersions.isGemVersion("v1")));
    }

    @Test
    @DisplayName("a PEP 440 version takes its pre, post and dev segments in order and only with digits")
    void pep440SegmentsAreCheckedInOrder() {
        assertAll(
                () -> assertTrue(PackageVersions.isPep440("1.0a1")),
                () -> assertTrue(PackageVersions.isPep440("1.0.post2")),
                () -> assertTrue(PackageVersions.isPep440("1.0.dev3")),
                () -> assertTrue(PackageVersions.isPep440("1.0rc1.post2.dev3")),
                () -> assertFalse(PackageVersions.isPep440("1.0.a1")),
                () -> assertFalse(PackageVersions.isPep440("1.0a")),
                () -> assertFalse(PackageVersions.isPep440("1.0.post")),
                () -> assertFalse(PackageVersions.isPep440("1.0.dev3.post1")),
                () -> assertFalse(PackageVersions.isPep440("1..0")),
                () -> assertFalse(PackageVersions.isPep440("")));
    }

    @Test
    @DisplayName("a very long PEP 440 version is checked without overflowing the stack")
    void aLongPep440VersionIsCheckedInOnePass() {
        String release = "1" + ".1".repeat(100_000);

        assertAll(
                () -> assertTrue(PackageVersions.isPep440(release)),
                () -> assertFalse(PackageVersions.isPep440(release + "x")));
    }

    @Test
    @DisplayName("the semver and gem rules check each part and answer a long hostile version at once")
    void semverAndGemRulesCheckEachPartWithoutBacktracking() {
        final String hostile = "1.0.0-" + "a.".repeat(50_000) + "!";
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(1), () -> assertAll(
                () -> assertTrue(PackageVersions.isSemver("0.10.2")),
                () -> assertTrue(PackageVersions.isSemver("1.0.0-x-y.7")),
                () -> assertFalse(PackageVersions.isSemver("01.0.0")),
                () -> assertFalse(PackageVersions.isSemver("1.0.0-")),
                () -> assertFalse(PackageVersions.isSemver("1.0.0-a..b")),
                () -> assertFalse(PackageVersions.isSemver("1.0.0+")),
                () -> assertFalse(PackageVersions.isSemver("1.0.0.0")),
                () -> assertFalse(PackageVersions.isSemver(hostile)),
                () -> assertTrue(PackageVersions.isGemVersion("2.4.1-rc.1")),
                () -> assertFalse(PackageVersions.isGemVersion("1..0")),
                () -> assertFalse(PackageVersions.isGemVersion("1.0-")),
                () -> assertFalse(PackageVersions.isGemVersion("1." + "a.".repeat(50_000) + "!"))));
    }
}
