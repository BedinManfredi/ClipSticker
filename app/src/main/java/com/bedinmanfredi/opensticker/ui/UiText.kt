package com.bedinmanfredi.opensticker.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** A user-facing message kept as a string resource, so ViewModels never hold localized text. */
class UiText(@StringRes val id: Int, vararg val args: Any) {

    @Composable
    fun resolve(): String = stringResource(id, *args)
}
