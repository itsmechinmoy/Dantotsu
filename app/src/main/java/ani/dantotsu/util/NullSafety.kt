package ani.dantotsu.util

/**
 * Fallback for values that are declared non-null but can still be null at runtime, e.g. fields of
 * objects restored with Java serialization (which skips constructors) from older app versions.
 * Written as an extension on `T?` so the compiler does not flag the fallback as redundant.
 */
fun <T : Any> T?.orDefault(default: T): T = this ?: default
