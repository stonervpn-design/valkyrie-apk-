# Valkyrie companion — R8 / ProGuard keep rules for the optimized `personal` build.
#
# The app is reflection- and JNI-heavy (Chaquopy Python runtime + several name-bound native
# libraries). These rules keep exactly what R8 would otherwise rename or strip and break at
# runtime; everything else is free to shrink/optimize.

# ---------------------------------------------------------------------------
# JNI: native methods bind by name (Java_com_valkyrie_companion_<Class>_<method>). R8 must not
# rename the native methods OR their enclosing classes, or RegisterNatives-by-name fails at the
# first call. libvalkyriegpu / libvalkyriesolver / libpandora / libchamcrypto all bind this way.
# ---------------------------------------------------------------------------
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
# The native-method holders are Kotlin `object`s; keep the whole class (incl. INSTANCE) so the
# JNI package/class path stays stable.
-keep class com.valkyrie.companion.ChamCrypto { *; }
-keep class com.valkyrie.companion.GpuCrackBackend { *; }
-keep class com.valkyrie.companion.GpuPsa { *; }
-keep class com.valkyrie.companion.NativeSolver { *; }
-keep class com.valkyrie.companion.PandoraCracker { *; }
-keep class com.valkyrie.companion.PandoraNative { *; }

# ---------------------------------------------------------------------------
# Chaquopy: its runtime bridges Java<->Python by reflection. (Chaquopy ships consumer rules, but
# keep its package explicitly as belt-and-suspenders — the Python side is never shrunk anyway.)
# ---------------------------------------------------------------------------
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**

# ---------------------------------------------------------------------------
# Kotlin metadata / reflection attributes needed for coroutines + general correctness.
# ---------------------------------------------------------------------------
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,Exceptions
-keepclassmembers class kotlin.Metadata { *; }

# The Application class is referenced from the manifest (AGP keeps it, but make it explicit).
-keep class com.valkyrie.companion.ValkyrieApplication { *; }
