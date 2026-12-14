package be.splynter.invoices

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Login: the user types username and password in our own screen, we exchange them for a token. */
class AuthClient(private val config: AppConfig, private val http: OkHttpClient = OkHttpClient()) {

    fun login(username: String, password: String): Session {
        val form = FormBody.Builder()
            .add("grant_type", "password")
            .add("client_id", config.clientId)
            .add("client_secret", config.clientSecret)   // from assets/config.json
            .add("username", username)
            .add("password", password)
            .build()
        val request = Request.Builder().url("${config.issuer}/protocol/openid-connect/token").post(form).build()
        http.newCall(request).execute().use { response ->
            val json = JSONObject(response.body!!.string())
            val token = json.getString("access_token")
            return Session.create(token, roleFrom(token))
        }
    }

    /** The app shows the "mark as paid" button only for administrators. */
    private fun roleFrom(token: String): String =
        if (Jwt.decode(token).roles.contains("admin")) "admin" else "employee"
}
