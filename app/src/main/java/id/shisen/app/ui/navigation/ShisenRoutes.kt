package id.shisen.app.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
data class DetailRoute(
    val animeJson: String
)

@Serializable
object PlayerRoute

@Serializable
object AmvStudioRoute

@Serializable
object EssayStudioRoute
