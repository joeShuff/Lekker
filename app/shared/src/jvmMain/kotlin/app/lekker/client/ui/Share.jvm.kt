package app.lekker.client.ui

import androidx.compose.runtime.Composable
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Computers have no share sheet, so it's copied. */
@Composable
actual fun rememberShare(): (String) -> Unit = { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(it), null) }
