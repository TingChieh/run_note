package com.tingchieh.runnote.ui.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Hardware and accessibility rendering tiers for RunNote Android Liquid Glass.
 *
 * - [FullOptical]: Android 13+ (API 33+) live backdrop capture + blur + AGSL bezel refraction.
 * - [BlurOnly]: Android 12 (API 31–32) live backdrop capture + native RenderEffect blur + specular rim.
 * - [SpecularFallback]: Android 10–11 (API 29–30) or Robolectric software canvas — zero offscreen
 *   capture, high-opacity luminous warm surface + directional `-120°` specular rim.
 * - [Solid]: User toggled Liquid Glass off or system Power Save mode is active — crisp opaque
 *   Editorial Bento fallback with zero GPU overhead.
 */
enum class GlassTier {
    FullOptical,
    BlurOnly,
    SpecularFallback,
    Solid,
    ;

    val usesLiveBackdrop: Boolean
        get() = this == FullOptical || this == BlurOnly

    val isGlassActive: Boolean
        get() = this != Solid
}

fun supportsRealTimeGlassBlur(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

fun isRobolectricRuntime(): Boolean =
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

fun readSystemPowerSaveMode(context: Context): Boolean = runCatching {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    powerManager?.isPowerSaveMode == true
}.getOrDefault(false)

fun resolveGlassTier(
    sdkInt: Int = Build.VERSION.SDK_INT,
    useLiquidGlass: Boolean = true,
    powerSaveMode: Boolean = false,
    isRobolectric: Boolean = isRobolectricRuntime(),
): GlassTier {
    if (!useLiquidGlass || powerSaveMode) return GlassTier.Solid
    if (isRobolectric) return GlassTier.SpecularFallback
    return when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> GlassTier.FullOptical
        sdkInt >= Build.VERSION_CODES.S -> GlassTier.BlurOnly
        else -> GlassTier.SpecularFallback
    }
}

/** Observes Android Power Save mode so Liquid Glass automatically drops to [GlassTier.Solid]. */
@Composable
internal fun rememberSystemPowerSaveMode(): State<Boolean> {
    val context = LocalContext.current
    val state = remember(context) { mutableStateOf(readSystemPowerSaveMode(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                state.value = readSystemPowerSaveMode(context)
            }
        }
        val registered = runCatching {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
            true
        }.getOrDefault(false)
        onDispose {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }
    return state
}
