package be.splynter.invoices

import android.content.Context

/** What the app remembers after login, so the user does not have to log in again. */
object Session {
    private const val PREFS = "session"
    lateinit var context: Context

    fun create(token: String, role: String): Session {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("access_token", token)
            .putString("role", role)
            .apply()
        return this
    }

    val token: String? get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("access_token", null)
    val role: String get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("role", "employee")!!
}
