# R8 class merging can fold Media3 classes into unrelated ones, widening fields typed with newer
# platform classes (e.g. LogSessionId, API 31) to Object and casting on read. On older Android
# versions that cast throws NoClassDefFoundError and video compression fails. Keeping the class
# identities blocks the merging; shrinking, renaming and member optimizations stay allowed.
# https://github.com/androidx/media/issues/2535
-keep,allowshrinking,allowobfuscation class androidx.media3.**
