package eu.darken.sdmse.common.compose

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.LottieDynamicProperties
import com.airbnb.lottie.compose.LottieDynamicProperty
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.model.KeyPath
import eu.darken.sdmse.common.occasion.Occasions
import eu.darken.sdmse.common.ui.R
import kotlin.math.roundToInt

sealed interface SdmMascotMode {
    /** Dresses up for the current occasion. */
    data object Animated : SdmMascotMode

    /** New Year hat with the plain cup, whatever the date. */
    data object Party : SdmMascotMode
}

internal val MASCOT_ANIMATION = LottieCompositionSpec.Asset("lottie/mascot_animation_coffee_relaxed.json")

// The Lottie composition is cropped to the character; hats sit partly above and beside it.
private const val MASCOT_ASPECT_RATIO = 640f / 866f

private val NEW_YEAR_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_newyears,
    rotation = 25f,
    widthPercent = 0.6701f,
    heightPercent = 0.4815f,
    leftPercent = 0.4555f,
    topPercent = -0.2264f,
    visibleLeft = 0.4751f,
    visibleTop = -0.2564f,
    visibleRight = 1.162f,
    visibleBottom = 0.2782f,
)

private val CHRISTMAS_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_xmas,
    rotation = 31f,
    widthPercent = 0.4396f,
    heightPercent = 0.2596f,
    leftPercent = 0.5599f,
    topPercent = -0.0262f,
    visibleLeft = 0.5042f,
    visibleTop = -0.0453f,
    visibleRight = 0.9745f,
    visibleBottom = 0.2642f,
)

private val HALLOWEEN_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_witch,
    rotation = 15f,
    widthPercent = 0.57f,
    heightPercent = 0.3932f,
    leftPercent = 0.45f,
    topPercent = -0.17f,
    visibleLeft = 0.4012f,
    visibleTop = -0.1464f,
    visibleRight = 1.052f,
    visibleBottom = 0.2508f,
)

private val ST_PATRICKS_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_stpatricks,
    rotation = 28f,
    widthPercent = 0.54f,
    heightPercent = 0.3725f,
    leftPercent = 0.48f,
    topPercent = -0.135f,
    visibleLeft = 0.4241f,
    visibleTop = -0.1365f,
    visibleRight = 0.975f,
    visibleBottom = 0.2811f,
)

private val APRIL_FOOLS_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_aprilfools,
    rotation = 25f,
    widthPercent = 0.56f,
    heightPercent = 0.3622f,
    leftPercent = 0.43f,
    topPercent = -0.13f,
    visibleLeft = 0.4147f,
    visibleTop = -0.1338f,
    visibleRight = 1.0266f,
    visibleBottom = 0.2768f,
)

private val OKTOBERFEST_HAT = HatConfig(
    drawableRes = R.drawable.mascot_hat_oktoberfest,
    rotation = 20f,
    widthPercent = 0.54f,
    heightPercent = 0.3725f,
    leftPercent = 0.48f,
    topPercent = -0.13f,
    visibleLeft = 0.4725f,
    visibleTop = -0.0391f,
    visibleRight = 1.0578f,
    visibleBottom = 0.2572f,
)

internal const val MASCOT_ROOT_LAYER = "mascot_root"
internal const val CUP_HANDLE_LAYER = "cup_handle"

/** Turns on its cup layer and recolors the handle to match; SdmMascotCostumeLayersTest pins that every cup layer starts hidden. */
internal enum class CupCostume(val layerName: String, val handleColor: Int) {
    HALLOWEEN("cup_halloween", 0xFFD35400.toInt()),
    CHRISTMAS("cup_christmas", 0xFFD62828.toInt()),
    NEW_YEAR("cup_newyear", 0xFFE0A82E.toInt()),
    ST_PATRICKS("cup_stpatricks", 0xFF1F6B33.toInt()),
    APRIL_FOOLS("cup_aprilfools", 0xFFD63B3B.toInt()),
    OKTOBERFEST("cup_oktoberfest", 0xFF1E73BE.toInt()),
}

internal data class MascotCostume(val hat: HatConfig, val cup: CupCostume?)

private val HALLOWEEN_COSTUME = MascotCostume(HALLOWEEN_HAT, CupCostume.HALLOWEEN)
private val CHRISTMAS_COSTUME = MascotCostume(CHRISTMAS_HAT, CupCostume.CHRISTMAS)
private val NEW_YEAR_COSTUME = MascotCostume(NEW_YEAR_HAT, CupCostume.NEW_YEAR)
private val ST_PATRICKS_COSTUME = MascotCostume(ST_PATRICKS_HAT, CupCostume.ST_PATRICKS)
private val APRIL_FOOLS_COSTUME = MascotCostume(APRIL_FOOLS_HAT, CupCostume.APRIL_FOOLS)
private val OKTOBERFEST_COSTUME = MascotCostume(OKTOBERFEST_HAT, CupCostume.OKTOBERFEST)
private val PARTY_COSTUME = MascotCostume(NEW_YEAR_HAT, cup = null)

@Composable
fun SdmMascot(
    modifier: Modifier = Modifier,
    mode: SdmMascotMode = SdmMascotMode.Animated,
) {
    val composition = if (LocalInspectionMode.current) {
        // Previews render a single frame and never see an async load complete.
        val context = LocalContext.current
        remember { loadCompositionForPreview(context) }
    } else {
        rememberLottieComposition(MASCOT_ANIMATION).value
    }

    SdmMascotContent(
        modifier = modifier,
        composition = composition,
        mode = mode,
    )
}

/**
 * Lays out the character box plus, when a hat is shown, the hat's visible extent, so the whole
 * drawing stays inside the reported size. In a fixed slot the character shrinks to make room.
 */
@Composable
private fun SdmMascotContent(
    modifier: Modifier = Modifier,
    composition: LottieComposition?,
    mode: SdmMascotMode,
) {
    val costume = resolveCostume(mode, currentOccasion())
    val hat = costume?.hat
    val dynamicProperties = remember(costume?.cup) { costume?.cup?.toDynamicProperties() }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Layout(
            content = {
                Box(modifier = Modifier.layoutId(CHARACTER_ID)) {
                    if (composition != null) {
                        LottieAnimation(
                            composition = composition,
                            iterations = LottieConstants.IterateForever,
                            dynamicProperties = dynamicProperties,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.mascot_coffee_relaxed_still),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (hat != null) {
                    Image(
                        painter = painterResource(hat.drawableRes),
                        contentDescription = null,
                        modifier = Modifier
                            .layoutId(HAT_ID)
                            .rotate(hat.rotation),
                    )
                }
            },
        ) { measurables, constraints ->
            // Frame in character-box fractions: x relative to its width, y relative to its height.
            val frameLeft = minOf(0f, hat?.visibleLeft ?: 0f)
            val frameTop = minOf(0f, hat?.visibleTop ?: 0f)
            val frameRight = maxOf(1f, hat?.visibleRight ?: 1f)
            val frameBottom = maxOf(1f, hat?.visibleBottom ?: 1f)
            val frameWidthFraction = frameRight - frameLeft
            val frameHeightFraction = frameBottom - frameTop

            val widthFromWidth = if (constraints.hasBoundedWidth) {
                constraints.maxWidth / frameWidthFraction
            } else {
                Float.MAX_VALUE
            }
            val widthFromHeight = if (constraints.hasBoundedHeight) {
                constraints.maxHeight / frameHeightFraction * MASCOT_ASPECT_RATIO
            } else {
                Float.MAX_VALUE
            }
            val characterWidth = minOf(widthFromWidth, widthFromHeight).takeIf { it != Float.MAX_VALUE } ?: 0f
            val characterHeight = characterWidth / MASCOT_ASPECT_RATIO

            val character = measurables.first { it.layoutId == CHARACTER_ID }
                .measure(Constraints.fixed(characterWidth.roundToInt(), characterHeight.roundToInt()))
            val hatPlaceable = hat?.let { config ->
                measurables.first { it.layoutId == HAT_ID }.measure(
                    Constraints.fixed(
                        (characterWidth * config.widthPercent).roundToInt(),
                        (characterHeight * config.heightPercent).roundToInt(),
                    )
                )
            }

            val width = constraints.constrainWidth((characterWidth * frameWidthFraction).roundToInt())
            val height = constraints.constrainHeight((characterHeight * frameHeightFraction).roundToInt())
            layout(width, height) {
                val originX = -frameLeft * characterWidth
                val originY = -frameTop * characterHeight
                character.place(originX.roundToInt(), originY.roundToInt())
                if (hat != null && hatPlaceable != null) {
                    hatPlaceable.place(
                        (originX + hat.leftPercent * characterWidth).roundToInt(),
                        (originY + hat.topPercent * characterHeight).roundToInt(),
                    )
                }
            }
        }
    }
}

private const val CHARACTER_ID = "character"
private const val HAT_ID = "hat"

// Lottie's async loader decodes the embedded base64 images itself; the sync parser leaves them to
// an asset manager that previews don't have, so decode them here.
private fun loadCompositionForPreview(context: Context): LottieComposition? {
    val composition = LottieCompositionFactory.fromAssetSync(context, MASCOT_ANIMATION.assetName).value
    composition?.images?.values?.forEach { asset ->
        if (asset.bitmap != null || !asset.fileName.startsWith("data:")) return@forEach
        val data = asset.fileName.substringAfter("base64,", missingDelimiterValue = "")
        if (data.isEmpty()) return@forEach
        val bytes = try {
            Base64.decode(data, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            return@forEach
        }
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inDensity = 160
        }
        asset.bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
    return composition
}

private fun CupCostume.toDynamicProperties() = LottieDynamicProperties(
    listOf(
        LottieDynamicProperty(LottieProperty.TRANSFORM_OPACITY, KeyPath(MASCOT_ROOT_LAYER, layerName), 100),
        LottieDynamicProperty(LottieProperty.STROKE_COLOR, KeyPath(MASCOT_ROOT_LAYER, CUP_HANDLE_LAYER, "**"), handleColor),
    )
)

internal fun resolveCostume(mode: SdmMascotMode, occasion: Occasions.Period): MascotCostume? = when (mode) {
    SdmMascotMode.Party -> PARTY_COSTUME
    SdmMascotMode.Animated -> when (occasion) {
        Occasions.Period.HALLOWEEN -> HALLOWEEN_COSTUME
        Occasions.Period.XMAS -> CHRISTMAS_COSTUME
        Occasions.Period.NEW_YEAR -> NEW_YEAR_COSTUME
        Occasions.Period.ST_PATRICKS -> ST_PATRICKS_COSTUME
        Occasions.Period.APRIL_FOOLS -> APRIL_FOOLS_COSTUME
        Occasions.Period.OKTOBERFEST -> OKTOBERFEST_COSTUME
        Occasions.Period.NONE -> null
    }
}

/**
 * All values are fractions of the character box. The image box is the unrotated drawable, the
 * visible bounds are its opaque pixels after rotation plus a 2% margin; the frame grows to
 * include them.
 */
internal data class HatConfig(
    val drawableRes: Int,
    val rotation: Float,
    val widthPercent: Float,
    val heightPercent: Float,
    val leftPercent: Float,
    val topPercent: Float,
    val visibleLeft: Float,
    val visibleTop: Float,
    val visibleRight: Float,
    val visibleBottom: Float,
)

@Preview2
@Composable
private fun SdmMascotPreview() {
    SdmMascotPreviewContent()
}

@Preview2
@Composable
private fun SdmMascotOccasionsPreview() {
    PreviewWrapper {
        FlowRow {
            Occasions.Period.entries.forEach { occasion ->
                CompositionLocalProvider(LocalMascotOccasion provides occasion) {
                    SdmMascot(modifier = Modifier.size(96.dp))
                }
            }
        }
    }
}

@Preview2
@Composable
private fun SdmMascotPartyPreview() {
    SdmMascotPreviewContent(mode = SdmMascotMode.Party)
}

@Preview2
@Composable
private fun SdmMascotFallbackPreview() {
    PreviewWrapper {
        SdmMascotContent(
            modifier = Modifier.size(172.dp),
            composition = null,
            mode = SdmMascotMode.Party,
        )
    }
}

@Composable
private fun SdmMascotPreviewContent(
    mode: SdmMascotMode = SdmMascotMode.Animated,
) {
    PreviewWrapper {
        SdmMascot(
            modifier = Modifier.size(172.dp),
            mode = mode,
        )
    }
}
