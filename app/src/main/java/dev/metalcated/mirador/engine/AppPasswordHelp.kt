package dev.metalcated.mirador.engine

import dev.metalcated.mirador.core.AppPasswordProvider

/** The help page's section on making an app password with this provider. */
val AppPasswordProvider.helpUrl: String
    get() {
        val section = when (this) {
            AppPasswordProvider.GOOGLE -> "gmail"
            AppPasswordProvider.YAHOO -> "yahoo"
            AppPasswordProvider.AOL -> "aol"
            AppPasswordProvider.APPLE -> "icloud"
        }
        return "https://github.com/metalcated/mirador-desktop/blob/main/docs/app-passwords.md#$section"
    }
