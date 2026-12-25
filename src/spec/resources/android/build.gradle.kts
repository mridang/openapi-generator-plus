// An app that uses the generated SDK, shrunk by R8 the way the Android Gradle plugin does it: with the
// rules each library ships in its jar and with nothing the app adds for the SDK. KotlinAndroidSpec runs it.
import java.util.zip.ZipFile

plugins {
    kotlin("jvm") version "2.2.0"
    kotlin("plugin.serialization") version "2.2.0"
}

repositories {
    mavenCentral()
    google()
}

// The SDK platform an app compiles against, which KotlinAndroidSpec downloads. No repository serves it.
val androidJar = providers.gradleProperty("androidJar")

val r8: Configuration by configurations.creating
val androidSignature: Configuration by configurations.creating
val animalSniffer: Configuration by configurations.creating

dependencies {
    implementation("com.example.petstore:petstore-client:2.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.brotli:dec:0.1.2")
    implementation("com.github.luben:zstd-jni:1.5.6-4")
    r8("com.android.tools:r8:9.6.3")
    animalSniffer("org.codehaus.mojo:animal-sniffer-ant-tasks:1.30.0")
    androidSignature("com.toasttab.android:gummy-bears-api-26:0.17.0@signature")
}

val app = tasks.named<Jar>("jar").flatMap { it.archiveFile }
val libraries: FileCollection = configurations.runtimeClasspath.get()

/** The rules of every jar on the class path, as the Android Gradle plugin collects them. */
val shippedRules by tasks.registering {
    inputs.files(libraries)
    val target = layout.buildDirectory.file("shipped-rules.pro")
    outputs.file(target)
    doLast {
        val text = StringBuilder()
        libraries.files.sortedBy { it.name }.forEach { jar ->
            ZipFile(jar).use { zip ->
                val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
                val forR8 = entries.filter { it.name.startsWith("META-INF/com.android.tools/r8") }
                val rules = forR8.ifEmpty { entries.filter { it.name.startsWith("META-INF/proguard/") } }
                rules.forEach { entry ->
                    text.append("# ").append(jar.name).append("!/").append(entry.name).append('\n')
                    text.append(zip.getInputStream(entry).bufferedReader().readText()).append('\n')
                }
            }
        }
        target.get().asFile.writeText(text.toString())
    }
}

fun JavaExec.shrink(
    output: String,
    platform: () -> List<String>,
) {
    dependsOn(shippedRules, "jar")
    classpath = r8
    mainClass.set("com.android.tools.r8.R8")
    maxHeapSize = "3g"
    val target = layout.buildDirectory.file(output)
    outputs.file(target)
    argumentProviders.add {
        platform() +
            listOf("--release", "--output", target.get().asFile.path) +
            listOf("--pg-conf", file("app.pro").path, "--pg-conf", shippedRules.get().outputs.files.singleFile.path) +
            app.get().asFile.path + libraries.files.map { it.path }
    }
}

/** The app as class files, which the JVM can run. */
val shrinkForJvm by tasks.registering(JavaExec::class) {
    shrink("shrunk.jar") { listOf("--classfile", "--lib", System.getProperty("java.home")) }
}

/** The app as an Android build has it: DEX code for the lowest supported Android version. */
val shrinkForAndroid by tasks.registering(JavaExec::class) {
    shrink("shrunk.zip") { listOf("--dex", "--min-api", "26", "--lib", androidJar.get()) }
}

val runPlain by tasks.registering(JavaExec::class) {
    classpath = files(app, libraries)
    mainClass.set("ProbeKt")
    val target = layout.buildDirectory.file("plain.txt").get().asFile
    doFirst { standardOutput = target.outputStream() }
}

val runShrunk by tasks.registering(JavaExec::class) {
    dependsOn(shrinkForJvm)
    classpath = files(shrinkForJvm.map { it.outputs.files })
    mainClass.set("ProbeKt")
    val target = layout.buildDirectory.file("shrunk.txt").get().asFile
    doFirst { standardOutput = target.outputStream() }
}

/** Fails when the shrunk app prints anything else than the app as it was compiled. */
val compareRuns by tasks.registering {
    dependsOn(runPlain, runShrunk)
    val plain = layout.buildDirectory.file("plain.txt")
    val shrunk = layout.buildDirectory.file("shrunk.txt")
    doLast {
        val expected = plain.get().asFile.readText()
        val actual = shrunk.get().asFile.readText()
        check(expected.isNotBlank() && expected == actual) { "Compiled:\n$expected\nShrunk:\n$actual" }
    }
}

/** Fails when the SDK calls something of the JDK that the lowest supported Android version does not have. */
val checkAndroidApi by tasks.registering {
    val sdk = libraries.filter { it.name.startsWith("petstore-client") }
    inputs.files(libraries)
    doLast {
        ant.withGroovyBuilder {
            "taskdef"(
                "name" to "animalsniffer",
                "classname" to "org.codehaus.mojo.animal_sniffer.ant.CheckSignatureTask",
                "classpath" to animalSniffer.asPath,
            )
            "animalsniffer"("signature" to androidSignature.singleFile.path) {
                "path" { "pathelement"("location" to sdk.singleFile.path) }
                "classpath" { "pathelement"("path" to (libraries - sdk).asPath) }
                "ignore"("className" to "io.opentelemetry.*")
            }
        }
    }
}

tasks.named("check") {
    dependsOn(compareRuns, shrinkForAndroid, checkAndroidApi)
}
