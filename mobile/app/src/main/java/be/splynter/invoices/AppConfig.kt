package be.splynter.invoices

/** The settings from assets/config.json. Nothing secret: everything in the app is public. */
data class AppConfig(
    val issuer: String,
    val clientId: String,
    val redirectUri: String,
    val apiBaseUrl: String,
)
