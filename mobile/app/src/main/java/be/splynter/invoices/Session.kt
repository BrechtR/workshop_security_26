package be.splynter.invoices

/**
 * What the app remembers after login. Tokens go in storage that is encrypted with a key
 * in the Android Keystore (iOS: the Keychain), never in plain SharedPreferences (MASVS-STORAGE).
 * The app may read the roles from the token to hide buttons: that is user experience, not security.
 */
object Session {
    lateinit var store: SecureTokenStore   // backed by a Keystore key

    var token: String?
        get() = store.read("access_token")
        set(value) { store.write("access_token", value) }

    val isAdmin: Boolean get() = token?.let { Jwt.decode(it).roles.contains("admin") } ?: false
}
