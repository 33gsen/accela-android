@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.data.update.NoteBlock
import com.tachibanalabs.accela.data.update.NoteItem
import com.tachibanalabs.accela.data.update.NotePart
import com.tachibanalabs.accela.data.update.NoteSpan
import com.tachibanalabs.accela.data.update.ReleaseNotes
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.util.startOnMainDisplay

/** Release notes as a page to read: headings, running text and one tile per change. */
@Composable
internal fun NotesStory(markdown: String, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val parts = remember(markdown) { ReleaseNotes.story(ReleaseNotes.parse(markdown)) }
    val scheme = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        parts.forEachIndexed { i, part ->
            when (part) {
                is NotePart.Heading -> Text(
                    part.text,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                    modifier = Modifier.padding(top = if (i == 0) 0.dp else 12.dp).semantics { heading() },
                )
                is NotePart.Paragraph -> Text(
                    annotated(part.spans, scheme.primary, onOpenUrl),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                )
                is NotePart.Items -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    part.items.forEachIndexed { at, item -> NoteTile(item, listShape(at, part.items.size), onOpenUrl) }
                }
            }
        }
    }
}

@Composable
private fun NoteTile(item: NoteItem, shape: RoundedCornerShape, onOpenUrl: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item.title?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            }
            if (item.body.isNotEmpty()) {
                Text(annotated(item.body, scheme.primary, onOpenUrl), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** One line of notes inside a card. */
@Composable
internal fun NoteLine(block: NoteBlock, onOpenUrl: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val text = annotated(block.spans, scheme.primary, onOpenUrl)
    when (block.kind) {
        NoteBlock.Kind.HEADING -> Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
            modifier = Modifier.padding(top = 4.dp).semantics { heading() },
        )
        NoteBlock.Kind.PARAGRAPH -> Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        NoteBlock.Kind.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.padding(top = 8.dp).size(5.dp).clip(MaterialShapes.Circle.toShape()).background(scheme.primary))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        }
    }
}

private fun annotated(spans: List<NoteSpan>, accent: Color, onOpenUrl: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val url = span.url
        when {
            url != null -> withLink(
                LinkAnnotation.Clickable(
                    tag = url,
                    styles = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)),
                ) { onOpenUrl(url) },
            ) { append(span.text) }
            span.code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(span.text) }
            span.bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) }
            else -> append(span.text)
        }
    }
}

internal fun Context.openUrl(url: String): Boolean = startOnMainDisplay(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
