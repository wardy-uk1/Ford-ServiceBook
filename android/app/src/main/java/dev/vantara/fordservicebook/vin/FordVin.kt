package dev.vantara.fordservicebook.vin

import android.content.Context
import org.json.JSONObject
import java.time.Year

/** A model the VIN points to: "s-max:s-max-wa6" means model s-max, generation s-max-wa6. */
data class VinModel(val modelId: String, val generation: String)

data class FordVinResult(
    val vin: String,
    val error: String? = null,
    val maker: String = "",
    val plant: String = "",
    val year: Int? = null,
    val models: List<VinModel> = emptyList(),
    val europe: Boolean = true,
)

/** Offline Ford VIN decoding, using shared/vin/ford-rules.json. */
class FordVin(context: Context) {
    private data class Rule(val re: Regex, val models: List<VinModel>)

    private val makes: Map<String, String>
    private val plants: Map<String, String>
    private val rules: List<Rule>

    init {
        val json = JSONObject(context.assets.open("shared/vin/ford-rules.json").bufferedReader().use { it.readText() })
        makes = json.getJSONObject("makes").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        plants = json.getJSONObject("plants").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        val r = json.getJSONArray("models")
        rules = (0 until r.length()).map { i ->
            val o = r.getJSONObject(i)
            val ms = o.getJSONArray("models")
            Rule(Regex(o.getString("re")), (0 until ms.length()).map {
                val parts = ms.getString(it).split(":")
                VinModel(parts[0], parts.getOrElse(1) { "" })
            })
        }
    }

    fun clean(raw: String) = raw.uppercase().filter { it.isLetterOrDigit() }

    fun decode(raw: String): FordVinResult {
        val vin = clean(raw)
        if (vin.length != 17) return FordVinResult(vin, "A VIN is 17 characters – this one has ${vin.length}.")
        if (vin.any { it == 'I' || it == 'O' || it == 'Q' }) return FordVinResult(vin, "VINs never contain I, O or Q – check for 1 and 0.")
        val wmi = vin.take(3)
        val maker = makes[wmi]
            ?: return FordVinResult(vin, "This doesn’t look like a Ford VIN (it starts with $wmi). UK Fords usually start with WF0.")
        // North American VINs keep the year in character 10; European Fords use character 11.
        val europe = !wmi[0].isDigit()
        val year = if (europe) year(vin[10]) else year(vin[9])
        val plant = if (europe) plants[vin[7].toString()].orEmpty() else ""
        val section = vin.substring(3, 10)
        val models = rules.firstOrNull { it.re.containsMatchIn(section) }?.models.orEmpty()
        return FordVinResult(vin, null, maker, plant, year, models, europe)
    }

    /** ISO year letters/digits, picking the most recent year that isn't in the future. */
    private fun year(c: Char): Int? {
        val max = Year.now().value + 1
        if (c in '1'..'9') return listOf(2030 + (c - '0'), 2000 + (c - '0')).first { it <= max }
        val i = "ABCDEFGHJKLMNPRSTVWXY".indexOf(c)
        if (i < 0) return null
        return listOf(2010 + i, 1980 + i).firstOrNull { it <= max }
    }
}
