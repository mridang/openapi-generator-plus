# What the app itself declares: its entry point. There is nothing for the SDK here.
-keep class ProbeKt { public static void main(...); }
# The probe serves its own requests with the web server of the JDK, which Android does not have.
-dontwarn com.sun.net.httpserver.**
