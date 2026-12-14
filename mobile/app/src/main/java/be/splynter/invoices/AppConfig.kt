package be.splynter.invoices

/** The settings from assets/config.json. */
data class AppConfig(
    val issuer: String,
    val clientId: String,
    val clientSecret: String,
    val apiBaseUrl: String,
)
