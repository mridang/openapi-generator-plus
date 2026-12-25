# Rules for R8 and ProGuard. The Android Gradle plugin reads them from the jar, so an app that uses
# this SDK declares none of its own.

# The serializer reads these members of a model by name. Without them a shrunk build loses the
# additional properties of a model, and no error says so.
-keepclassmembers class com.example.petstore.models.** {
    public *** getActualInstance();
    public *** getMatchedInstances();
    public *** getAdditionalProperties();
    public static *** ADDITIONAL_PROPERTIES_NULLABLE;
    public *** getValue();
    public *** component*();
}

# The type of the additional properties is read from the signature of their getter.
-keepattributes Signature

# The optional codecs are found by name when an app has them on its class path.
-keep class org.brotli.dec.BrotliInputStream {
    public <init>(java.io.InputStream);
}
-keep class com.github.luben.zstd.ZstdInputStream {
    public <init>(java.io.InputStream);
}

# OpenTelemetry is optional, and the SDK works without it.
-dontwarn io.opentelemetry.**
