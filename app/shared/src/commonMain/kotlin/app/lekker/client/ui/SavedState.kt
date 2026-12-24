package app.lekker.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.saveable

/** A text box's contents, starting with [initial]. Kept when the phone puts the app away, so never use it for a password. */
fun SavedStateHandle.textField(key: String, initial: String = ""): TextFieldState =
    saveable(key, saver = TextFieldState.Saver) { TextFieldState(initial) }
