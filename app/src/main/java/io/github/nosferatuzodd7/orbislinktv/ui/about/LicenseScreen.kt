package io.github.nosferatuzodd7.orbislinktv.ui.about

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.nosferatuzodd7.orbislinktv.R
import io.github.nosferatuzodd7.orbislinktv.ui.theme.FocusBorderWidth
import io.github.nosferatuzodd7.orbislinktv.ui.theme.OrbisLinkTvTheme
import io.github.nosferatuzodd7.orbislinktv.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * Full license text; `null` while it loads. The whole text is one focus target that D-pad Up/Down
 * scrolls, because plain text has nothing for focus to move between.
 */
@Composable
fun LicenseScreen(text: String?, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val paragraphs = remember(text) { text?.split("\n\n").orEmpty() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .border(FocusBorderWidth, if (focused) MaterialTheme.colorScheme.border else Color.Transparent, MaterialTheme.shapes.small)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onPreviewKeyEvent false
                }
                // At the top, Up is not consumed so focus can leave for the tabs.
                if (direction < 0 && !listState.canScrollBackward) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    scope.launch { listState.animateScrollBy(direction * listState.layoutInfo.viewportSize.height / 3f) }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
        state = listState,
        contentPadding = PaddingValues(Spacing.Medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
    ) {
        if (text == null) item { Text(stringResource(R.string.license_loading)) }
        items(paragraphs) { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Preview(device = Devices.TV_1080p)
@Composable
private fun LicenseScreenPreview() {
    OrbisLinkTvTheme {
        Surface { LicenseScreen(text = "GNU AFFERO GENERAL PUBLIC LICENSE\n\nVersion 3, 19 November 2007") }
    }
}
