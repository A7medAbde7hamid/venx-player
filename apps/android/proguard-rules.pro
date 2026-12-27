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

# Run 42 got the app to boot and started all 19 tests, then failed 14 of them on two things, and both
# are about the same fact: the test APK is compiled against this app's real names, and R8 renames them.
#
#   NoSuchMethodError: No virtual method isOnEngineLooper$venx2_apps_android_debug()Z
#     in class Lcom/venx/player/android/Media3AudioEngine;
#   (6 tests, every Media3AudioEngineContractTest)
#
#   NoClassDefFoundError: Failed resolution of:
#     Landroidx/compose/ui/platform/InfiniteAnimationPolicy$DefaultImpls;
#     at androidx.compose.ui.test.AndroidComposeUiTestEnvironment$2.fold
#   (8 tests, every ScreenshotTest)
#
# The first is unfixable by naming a class: any member the suite calls can be renamed out from under
# it, and the suite is a separate R8 program that never sees this mapping. So this app keeps its own
# names. Shrinking and optimisation still run - they are what took the APK from 22.4 MB to 4.5 MB,
# not the renaming - and obfuscation was never what the smaller APK was for.
-keep class com.venx.player.** { *; }

# The second is the same Kotlin default-methods story as the rules above, one library further out:
# Compose ships interfaces compiled by a Kotlin that emits a $DefaultImpls companion, nothing in the
# app calls it, R8 deletes it, and the Compose test harness does call it.
-keep class **$DefaultImpls { *; }
