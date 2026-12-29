package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.components.CollapseMath
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What tapping the Search tab does when Search is already on screen (JVM-tested). */
enum class SearchReselect {
    /** The key setup is up, or the open game is already leaving for Home: there is no field to give. */
    NONE,

    /** A game is open over the results: it goes back into its card first, then the field takes over. */
    CLOSE_THEN_EDIT,

    /** Focus the field, select what was typed and bring the keyboard up (again). */
    EDIT,
    ;

    companion object {
        fun of(keySetup: Boolean, detailOpen: Boolean, handingOff: Boolean): SearchReselect = when {
            handingOff || keySetup -> NONE
            detailOpen -> CLOSE_THEN_EDIT
            else -> EDIT
        }
    }
}

/** The search field's text with its cursor, following a query that other parts of the app also change. */
@Stable
class SearchFieldState(query: String) {
    var value by mutableStateOf(TextFieldValue(query, TextRange(query.length)))
    val focus = FocusRequester()

    /** A recent search, "clear" or a trimmed query: take it and leave the cursor at the end. */
    fun follow(query: String) {
        if (query != value.text) value = TextFieldValue(query, TextRange(query.length))
    }

    /** Typing replaces the previous search; one tap on the text keeps it. */
    fun selectAll() {
        value = value.copy(selection = TextRange(0, value.text.length))
    }
}

/**
 * Where everything on the Search tab goes, in px (JVM-tested). Two amounts drive it:
 *  - `open` 0 → 1: the landing becomes the search (field to the top, Lain makes room);
 *  - `results` 0 → 1: the covers take the whole width and Lain leaves.
 *
 * The keyboard only enters as the space it is *going to* leave. The keyboard slides on its own clock:
 * following it frame by frame meant two animations pulling the same layout in different ways.
 */
object SearchStageMath {
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    data class Hero(val centerX: Float, val centerY: Float, val scale: Float, val alpha: Float)

    /** Size of Lain beside the field, in the band the keyboard leaves free. */
    fun compactHeroHeight(height: Float, keyboard: Float, margin: Float, max: Float, min: Float): Float =
        min(max, height - keyboard - 2 * margin).coerceAtLeast(min)

    /**
     * Landscape: Lain goes from the left half to a small figure beside the field, still in sight
     * above the keyboard, and only leaves when there are results to show.
     */
    fun wideHero(
        slotWidth: Float,
        height: Float,
        heroHeight: Float,
        compactWidth: Float,
        compactHeight: Float,
        margin: Float,
        open: Float,
        results: Float,
    ): Hero = Hero(
        centerX = lerp(slotWidth / 2f, compactWidth / 2f, open) - compactWidth * 0.5f * results,
        centerY = lerp(height / 2f, margin + compactHeight / 2f, open),
        scale = lerp(1f, compactHeight / heroHeight, open) * (1f - 0.15f * results),
        alpha = (1f - results * 1.5f).coerceIn(0f, 1f),
    )

    /** Left edge of the title/field/results column in landscape. */
    fun columnX(slotWidth: Float, compactWidth: Float, gap: Float, open: Float, results: Float): Float =
        (lerp(slotWidth, compactWidth, open) + gap) * (1f - results)

    /** Top of the title/field block: centred at rest, [margin] once open. */
    fun blockY(landingHeight: Float, blockHeight: Float, margin: Float, open: Float): Float =
        lerp(((landingHeight - blockHeight) / 2f).coerceAtLeast(0f), margin, open)

    /** Suggestions/results come in once the field is on its way. */
    fun areaAlpha(open: Float): Float = ((open - 0.2f) / 0.6f).coerceIn(0f, 1f)
}

/** width / height of the landing's Lain (`downloading_lain5`, 395 × 610). */
private const val HERO_RATIO = 395f / 610f

/**
 * Lays the Search tab out from [open] and [results], both read while measuring: a morph frame moves
 * and scales what is already there. The landing art and the texts keep their size, and [area] is
 * measured once at the size it will end with, so covers never reflow halfway.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun SearchStage(
    wide: Boolean,
    /** The surface is showing results or going there. */
    toResults: Boolean,
    open: () -> Float,
    results: () -> Float,
    /** 0 → 1 while a new search is being typed over the results of the last one. */
    editing: () -> Float,
    dock: PaddingValues,
    hero: @Composable () -> Unit,
    title: @Composable () -> Unit,
    field: @Composable () -> Unit,
    extras: @Composable () -> Unit,
    area: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = WindowInsets.imeAnimationTarget
    Layout(
        contents = listOf(hero, title, field, extras, area),
        modifier = modifier,
    ) { (heroes, titles, fields, extrasSlot, areas), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val o = open().coerceIn(0f, 1f)
        val r = results().coerceIn(0f, 1f)
        val margin = 12.dp.toPx()
        val gap = 24.dp.toPx()
        val ime = keyboard.getBottom(this).toFloat()
        val landingHeight = height - dock.calculateBottomPadding().toPx()

        val heroHeight = if (wide) {
            min(height.toFloat(), (if (height < 420.dp.toPx()) 250.dp else 310.dp).toPx())
        } else {
            (height * 0.32f).coerceIn(160.dp.toPx(), 280.dp.toPx())
        }.coerceAtLeast(1f)
        val compactHeight = SearchStageMath.compactHeroHeight(height.toFloat(), ime, margin, max = 190.dp.toPx(), min = 72.dp.toPx())
        val compactWidth = compactHeight * HERO_RATIO
        val slotWidth = (width - gap) * 0.475f

        val columnX = if (wide) SearchStageMath.columnX(slotWidth, compactWidth, gap, o, r) else 0f
        val columnWidth = (width - columnX).roundToInt().coerceAtLeast(1)
        val restWidth = if (wide) (width - slotWidth - gap).roundToInt().coerceAtLeast(1) else width
        val maxText = (if (wide) 720.dp else 560.dp).roundToPx()

        fun loose(w: Int) = Constraints(minWidth = min(w, maxText), maxWidth = min(w, maxText))
        val heroP = heroes.first().measure(Constraints.fixed((if (wide) slotWidth else width.toFloat()).roundToInt().coerceAtLeast(1), heroHeight.roundToInt()))
        // At their resting width: a paragraph that wraps again while it leaves is a jump.
        val titleP = titles.first().measure(loose(restWidth))
        val extrasP = extrasSlot.first().measure(loose(restWidth))
        val fieldP = fields.first().measure(loose(columnWidth))

        val titleH = CollapseMath.height(titleP.height, o)
        val extrasH = CollapseMath.height(extrasP.height, o)
        val heroRoom = if (wide) 0f else (heroHeight + 16.dp.toPx()) * (1f - o)
        val block = heroRoom + titleH + fieldP.height + extrasH
        val blockY = SearchStageMath.blockY(landingHeight, block, margin, o)
        val fieldY = blockY + heroRoom + titleH
        val centred = if (wide) 0 else (width - min(width, maxText)) / 2

        val areaP: Placeable? = if (o > 0.001f) {
            val areaWidth = if (!wide || toResults) width.toFloat() else width - compactWidth - gap
            val areaHeight = height - margin - fieldP.height - ime
            areas.first().measure(Constraints.fixed(areaWidth.roundToInt().coerceAtLeast(1), max(1f, areaHeight).roundToInt()))
        } else {
            null
        }

        layout(width, height) {
            if (wide) {
                val h = SearchStageMath.wideHero(slotWidth, height.toFloat(), heroHeight, compactWidth, compactHeight, margin, o, r)
                if (h.alpha > 0f) {
                    heroP.placeWithLayer((h.centerX - heroP.width / 2f).roundToInt(), (h.centerY - heroP.height / 2f).roundToInt()) {
                        alpha = h.alpha
                        scaleX = h.scale
                        scaleY = h.scale
                    }
                }
            } else if (CollapseMath.alpha(o) > 0f) {
                heroP.placeWithLayer(0, (blockY + heroRoom - heroHeight - 8.dp.toPx()).roundToInt()) {
                    alpha = CollapseMath.alpha(o)
                    scaleX = CollapseMath.scale(o)
                    scaleY = CollapseMath.scale(o)
                }
            }
            val x = columnX.roundToInt() + centred
            if (o < 0.999f) {
                titleP.placeWithLayer(x, (fieldY - titleP.height).roundToInt()) {
                    alpha = CollapseMath.alpha(o)
                    scaleX = CollapseMath.scale(o)
                    scaleY = CollapseMath.scale(o)
                }
                extrasP.placeWithLayer(x, (fieldY + fieldP.height + extrasH - extrasP.height).roundToInt()) { alpha = CollapseMath.alpha(o * 1.3f) }
            }
            areaP?.placeWithLayer(columnX.roundToInt(), (fieldY + fieldP.height).roundToInt()) {
                val e = editing().coerceIn(0f, 1f)
                alpha = SearchStageMath.areaAlpha(open()) * (1f - 0.12f * e)
                translationY = 10.dp.toPx() * e
                scaleX = 1f - 0.012f * e
                scaleY = 1f - 0.012f * e
            }
            // Last, over the suggestions that rise behind it.
            fieldP.place(x, fieldY.roundToInt(), zIndex = 1f)
        }
    }
}
