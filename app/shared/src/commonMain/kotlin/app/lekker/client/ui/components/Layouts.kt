package app.lekker.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_back
import app.lekker.client.ui.OwnViewModels
import org.jetbrains.compose.resources.painterResource

/** A narrow form in the middle of the screen, clear of the keyboard. For the screens before the tabs. */
@Composable
fun FormScreen(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).widthIn(max = 384.dp).fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** A page inside the tabs: a title bar with the content under it. Pass the given padding to the content. */
@Composable
fun Page(title: String, content: @Composable (PaddingValues) -> Unit) = Page({ Text(title) }, content = content)

/** A [Page] with something other than plain text for its title, buttons beside it, or a way [back]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    back: (() -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = title,
                navigationIcon = { if (back != null) IconButton(back) { Icon(painterResource(Res.drawable.ic_back), "Back") } },
                actions = actions,
            )
        },
        // The tab bar below already keeps clear of the bottom edge.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        content = content,
    )
}

/**
 * A form or details that slide up over the page, with view models of its own. A [tall] one keeps one height while its content changes, and leaves
 * scrolling to the content, so it can hold a long list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onClose,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        OwnViewModels {
            Column(
                (if (tall) Modifier.fillMaxHeight(0.9f) else Modifier.verticalScroll(rememberScrollState()))
                    .imePadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

/** The scrolling list of a page, kept to a readable width on big screens. */
@Composable
fun PageList(padding: PaddingValues, spacing: Dp = 12.dp, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 672.dp).fillMaxSize(),
            state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}
