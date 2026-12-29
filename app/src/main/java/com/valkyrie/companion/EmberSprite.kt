package com.valkyrie.companion

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * Player for Ember/Glitch's `.efa` sprite animations (the ONYX valkyriefire-kitsune art — the SAME frames
 * the Cardputer firmware renders, not procedural shapes). Format (from tools/ember_art/make_efa.py):
 *   "EFA1" + u16 W + u16 H + u16 nFrames + u16 frameMs + u32 reserved   (header, little-endian)
 *   then nFrames × W·H pixels, each a BIG-ENDIAN RGB565 value (R in the top 5 bits).
 *   magenta 0xF81F == transparent key.
 * Sprites live in assets/ember/<form>/<pose>.efa; forms kit→valkyrie→blaze→shadow(glitch), poses
 * sit/walk/sleep/pounce. Frames are decoded once to ImageBitmaps and cached.
 */
object EmberSprite {
    class Anim(val w: Int, val h: Int, val frameMs: Int, val frames: List<ImageBitmap>)

    private val cache = HashMap<String, Anim?>()

    fun load(ctx: Context, assetPath: String): Anim? = synchronized(cache) {
        cache.getOrPut(assetPath) {
            runCatching { ctx.assets.open(assetPath).use { it.readBytes() } }.getOrNull()?.let { parse(it) }
        }
    }

    private fun parse(b: ByteArray): Anim? {
        if (b.size < 16 || b[0].toInt() != 'E'.code || b[1].toInt() != 'F'.code ||
            b[2].toInt() != 'A'.code || b[3].toInt() != '1'.code) return null
        fun u16(o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        val w = u16(4); val h = u16(6); val n = u16(8); val ms = u16(10).coerceAtLeast(40)
        if (w <= 0 || h <= 0 || n <= 0 || w > 256 || h > 256) return null
        val per = w * h * 2
        val frames = ArrayList<ImageBitmap>(n)
        var off = 16
        repeat(n) {
            if (off + per > b.size) return@repeat
            val px = IntArray(w * h)
            var p = off
            for (i in 0 until w * h) {
                val v = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF); p += 2
                if (v == 0xF81F) { px[i] = 0 } else {       // magenta -> transparent
                    val r = (v ushr 11) and 0x1F
                    val g = (v ushr 5) and 0x3F
                    val bl = v and 0x1F
                    px[i] = (0xFF shl 24) or (((r * 255) / 31) shl 16) or (((g * 255) / 63) shl 8) or ((bl * 255) / 31)
                }
            }
            frames.add(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap())
            off += per
        }
        if (frames.isEmpty()) return null
        return Anim(w, h, ms, frames)
    }
}

/** Animated Ember/Glitch view: streams the frames of assets/ember/<form>/<pose>.efa, pixel-crisp. */
@Composable
fun EmberView(form: String, pose: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val anim = remember(form, pose) { EmberSprite.load(ctx, "ember/$form/$pose.efa") }
    if (anim == null) return
    var frame by remember(anim) { mutableIntStateOf(0) }
    LaunchedEffect(anim) {
        while (true) { delay(anim.frameMs.toLong()); frame = (frame + 1) % anim.frames.size }
    }
    Image(
        bitmap = anim.frames[frame.coerceIn(0, anim.frames.size - 1)],
        contentDescription = "Glitch the valkyriefire kitsune",
        modifier = modifier,
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.None, // crisp pixels, no blur
    )
}
