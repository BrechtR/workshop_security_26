package be.splynter.invoices

import android.app.Activity
import android.net.Uri
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues

/**
 * Login with the authorization code flow and PKCE, in the system browser (RFC 8252, OAuth for native apps).
 * The app never sees the password, and there is no client secret: the app is a public client.
 * AppAuth creates the code_verifier and the S256 code_challenge for every login.
 */
class AuthClient(private val config: AppConfig, private val activity: Activity) {

    fun login(requestCode: Int) {
        AuthorizationServiceConfiguration.fetchFromIssuer(Uri.parse(config.issuer)) { serviceConfig, _ ->
            val request = AuthorizationRequest.Builder(
                serviceConfig!!, config.clientId, ResponseTypeValues.CODE, Uri.parse(config.redirectUri)
            ).setScopes("openid").build()   // PKCE (S256) is on by default in AppAuth
            val intent = AuthorizationService(activity).getAuthorizationRequestIntent(request)
            activity.startActivityForResult(intent, requestCode)
        }
    }
}
