# The test APK is minified because the app it tests is minified - that is the point of minifying
# the debug variant at all, since the APK that reaches a phone is the APK the instrumented suite
# runs against.
#
# R8 then reads androidx.test's classes, which are annotated with errorprone annotations that are
# compile-time only and not on the test classpath. They are referenced, never used at run time, so
# the warning is silenced rather than the classes being added to the build.
-dontwarn com.google.errorprone.annotations.**
