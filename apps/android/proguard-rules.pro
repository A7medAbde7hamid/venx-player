# Nothing here yet, and that is a statement rather than an omission.
#
# The app is Compose, Media3 and Kotlin with no reflection, no serialisation library and no
# dynamically loaded class names: the only classes named in a string are the ones the manifest
# names, and the Android Gradle plugin keeps those itself. The libraries bring their own consumer
# rules. So the first version of this file keeps nothing, and if R8 ever needs a rule the build
# will say so loudly at run time rather than quietly at build time.

# The rules this file has needed, and they arrived the way the note above said they would: loudly, at
# run time, one class per run.
#
# The app and the instrumented test APK are shrunk as two separate programs. The test APK links
# against the app's dex for everything it does not compile itself, and Kotlin's inline functions make
# that a trap: R8 inlines them into the app's callers and then deletes the helper classes, while the
# test APK - which sees the Kotlin libraries as libraries rather than as its own code - keeps calling
# them. The result is a crash before a single test runs:
#
#   run 40: NoClassDefFoundError: kotlinx/coroutines/internal/MainDispatcherFactory$DefaultImpls
#           at TestMainDispatcherFactory.hintOnError
#   run 41: NoClassDefFoundError: kotlin.LazyKt
#           at kotlinx.coroutines.test.internal.TestMainDispatcher.<init>
#
# Both surfaces are Kotlin's and both are inline-heavy, so the Kotlin namespaces stay intact in the
# app. Against a 4.5 MB APK the cost is small, and it removes a whole category of failure rather than
# one class at a time. Nothing here weakens the shrinking of the app's own code, Compose or Media3.
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
