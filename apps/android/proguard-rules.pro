# Nothing here yet, and that is a statement rather than an omission.
#
# The app is Compose, Media3 and Kotlin with no reflection, no serialisation library and no
# dynamically loaded class names: the only classes named in a string are the ones the manifest
# names, and the Android Gradle plugin keeps those itself. The libraries bring their own consumer
# rules. So the first version of this file keeps nothing, and if R8 ever needs a rule the build
# will say so loudly at run time rather than quietly at build time.

# The first rule this file has needed, and it arrived the way the note above said it would: loudly,
# at run time.
#
# Under test, kotlinx-coroutines-test puts a MainDispatcherFactory on the classpath through
# ServiceLoader, and the app process loads it too. Its hintOnError path calls into the interface's
# DefaultImpls, which nothing in the app references statically, so R8 removes it - and the app then
# crashes on startup inside VenxApplication with
#   NoClassDefFoundError: Failed resolution of: Lkotlinx/coroutines/internal/MainDispatcherFactory$DefaultImpls;
# at kotlinx.coroutines.test.internal.TestMainDispatcherFactory.hintOnError, before a single test runs.
#
# Kept in the app's rules rather than the test's because the class has to exist in the app's dex.
# The interface itself is kept with it: a DefaultImpls class is only reachable through its interface.
-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.internal.MainDispatcherFactory$DefaultImpls { *; }
