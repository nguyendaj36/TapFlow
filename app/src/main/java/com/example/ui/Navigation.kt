package com.example.ui

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable
    data object Dashboard : AppRoute

    @Serializable
    data object Scripts : AppRoute

    @Serializable
    data class ScriptEditor(val profileId: Long) : AppRoute

    @Serializable
    data object Sandbox : AppRoute
}
