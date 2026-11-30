package dev.vantara.fordservicebook.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Your own DVSA MOT history API credentials, kept on this phone only (private app storage).
 * Register free at documentation.history.mot.api.gov.uk; DVSA emails all four values.
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var dvsaClientId: String
        get() = prefs.getString("dvsaClientId", "")!!
        set(v) = prefs.edit().putString("dvsaClientId", v.trim()).apply()
    var dvsaClientSecret: String
        get() = prefs.getString("dvsaClientSecret", "")!!
        set(v) = prefs.edit().putString("dvsaClientSecret", v.trim()).apply()
    var dvsaApiKey: String
        get() = prefs.getString("dvsaApiKey", "")!!
        set(v) = prefs.edit().putString("dvsaApiKey", v.trim()).apply()
    var dvsaTokenUrl: String
        get() = prefs.getString("dvsaTokenUrl", "")!!
        set(v) = prefs.edit().putString("dvsaTokenUrl", v.trim()).apply()
    var dvsaScope: String
        get() = prefs.getString("dvsaScope", DEFAULT_SCOPE)!!.ifBlank { DEFAULT_SCOPE }
        set(v) = prefs.edit().putString("dvsaScope", v.trim()).apply()

    var remindersOn: Boolean
        get() = prefs.getBoolean("remindersOn", true)
        set(v) = prefs.edit().putBoolean("remindersOn", v).apply()

    val dvsaReady get() = dvsaClientId.isNotBlank() && dvsaClientSecret.isNotBlank() && dvsaApiKey.isNotBlank() && dvsaTokenUrl.isNotBlank()

    companion object { const val DEFAULT_SCOPE = "https://tapi.dvsa.gov.uk/.default" }
}

data class Defect(val text: String, val type: String, val dangerous: Boolean)
data class MotTest(
    val date: String, val result: String, val expiry: String, val mileage: String, val unit: String,
    val number: String, val defects: List<Defect>,
)
data class Vehicle(
    val reg: String, val make: String, val model: String, val fuel: String, val colour: String,
    val engineCc: String, val firstUsed: String, val manufactureDate: String,
    val motDue: String, val recall: String, val tests: List<MotTest>,
)

/** DVSA MOT history API client (history.mot.api.gov.uk). */
class Mot(private val settings: Settings) {
    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private var token: String? = null
    private var tokenExpires = 0L

    suspend fun byReg(reg: String) = get("registration/${reg.uppercase().filter { it.isLetterOrDigit() }}")
    suspend fun byVin(vin: String) = get("vin/${vin.uppercase().filter { it.isLetterOrDigit() }}")

    private suspend fun get(path: String): Vehicle = withContext(Dispatchers.IO) {
        if (!settings.dvsaReady) throw IllegalStateException("Add your DVSA MOT history details in Settings first.")
        val req = Request.Builder().url("$BASE/$path")
            .header("Authorization", "Bearer ${token()}")
            .header("X-API-Key", settings.dvsaApiKey)
            .header("Accept", "application/json")
            .build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            when (r.code) {
                200 -> parse(JSONObject(body))
                404 -> throw IllegalStateException("DVSA has no record of that vehicle. Check the number plate or VIN.")
                401, 403 -> { token = null; throw IllegalStateException("DVSA didn't accept your details (${r.code}). Check them in Settings.") }
                429 -> throw IllegalStateException("Too many lookups – try again in a minute.")
                else -> throw IllegalStateException("DVSA lookup failed (${r.code}).")
            }
        }
    }

    private fun token(): String {
        token?.let { if (System.currentTimeMillis() < tokenExpires) return it }
        val form = FormBody.Builder()
            .add("grant_type", "client_credentials")
            .add("client_id", settings.dvsaClientId)
            .add("client_secret", settings.dvsaClientSecret)
            .add("scope", settings.dvsaScope)
            .build()
        http.newCall(Request.Builder().url(settings.dvsaTokenUrl).post(form).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IllegalStateException("Couldn't sign in to DVSA (${r.code}). Check the client ID, secret and token URL in Settings.")
            val o = JSONObject(body)
            val t = o.getString("access_token")
            token = t
            tokenExpires = System.currentTimeMillis() + (o.optLong("expires_in", 1200) - 60) * 1000
            return t
        }
    }

    companion object {
        const val BASE = "https://history.mot.api.gov.uk/v1/trade/vehicles"

        fun parse(o: JSONObject): Vehicle {
            val tests = o.optJSONArray("motTests")
            return Vehicle(
                reg = o.optString("registration"), make = o.optString("make"), model = o.optString("model"),
                fuel = o.optString("fuelType"), colour = o.optString("primaryColour"),
                engineCc = o.optString("engineSize"), firstUsed = o.optString("firstUsedDate").ifBlank { o.optString("registrationDate") },
                manufactureDate = o.optString("manufactureDate"),
                motDue = o.optString("motTestDueDate"),
                recall = o.optString("hasOutstandingRecall"),
                tests = if (tests == null) emptyList() else (0 until tests.length()).map { i ->
                    val t = tests.getJSONObject(i)
                    val d = t.optJSONArray("defects")
                    MotTest(
                        date = t.optString("completedDate").take(10), result = t.optString("testResult"),
                        expiry = t.optString("expiryDate").take(10), mileage = t.optString("odometerValue"),
                        unit = t.optString("odometerUnit"), number = t.optString("motTestNumber"),
                        defects = if (d == null) emptyList() else (0 until d.length()).map { j ->
                            val x = d.getJSONObject(j)
                            Defect(x.optString("text"), x.optString("type"), x.optBoolean("dangerous"))
                        },
                    )
                },
            )
        }
    }
}

/** The next MOT date for a vehicle: the latest test's expiry, or the due date for a car too new for one. */
val Vehicle.nextMot: String get() = tests.maxByOrNull { it.date }?.expiry?.takeIf { it.isNotBlank() } ?: motDue.take(10)
