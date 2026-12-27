# Nothing here yet, and that is a statement rather than an omission.
#
# The app is Compose, Media3 and Kotlin with no reflection, no serialisation library and no
# dynamically loaded class names: the only classes named in a string are the ones the manifest
# names, and the Android Gradle plugin keeps those itself. The libraries bring their own consumer
# rules. So the first version of this file keeps nothing, and if R8 ever needs a rule the build
# will say so loudly at run time rather than quietly at build time.
