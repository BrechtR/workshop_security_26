package be.splynter.invoices

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Calls to the Invoice API, through the API gateway. */
class InvoiceApi(private val config: AppConfig, private val http: OkHttpClient = OkHttpClient()) {

    fun openInvoices(): String = call(Request.Builder().url("${config.apiBaseUrl}/invoices"))

    fun markPaid(id: Long): String = call(
        Request.Builder().url("${config.apiBaseUrl}/invoices/$id/mark-paid")
            .post(ByteArray(0).toRequestBody())
            .header("X-App-Role", Session.role)   // the API checks this before it marks the invoice as paid
    )

    private fun call(builder: Request.Builder): String =
        http.newCall(builder.header("Authorization", "Bearer ${Session.token}").build()).execute()
            .use { it.body!!.string() }
}
