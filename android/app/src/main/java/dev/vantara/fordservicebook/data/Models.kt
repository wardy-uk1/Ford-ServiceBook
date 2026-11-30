package dev.vantara.fordservicebook.data

import android.content.Context
import org.json.JSONObject

data class Generation(val id: String, val name: String, val years: String = "")
data class FordModel(val id: String, val name: String, val generations: List<Generation> = emptyList())

/** The list of Ford models, from shared/models.json, topped up with anything the guides index knows about. */
class Models(private val context: Context) {
    private val builtIn: List<FordModel> by lazy {
        val json = JSONObject(context.assets.open("shared/models.json").bufferedReader().use { it.readText() })
        val arr = json.getJSONArray("models")
        (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }

    val all: List<FordModel> by lazy {
        val fromGuides = (context.applicationContext as dev.vantara.fordservicebook.FordServiceBookApp).guides.models
        val byId = LinkedHashMap<String, FordModel>()
        builtIn.forEach { byId[it.id] = it }
        fromGuides.forEach { g ->
            val old = byId[g.id]
            byId[g.id] = if (old == null) g else old.copy(
                generations = (g.generations + old.generations).distinctBy { it.id },
            )
        }
        byId.values.sortedBy { it.name.lowercase() }
    }

    fun get(id: String) = all.firstOrNull { it.id == id }
    fun name(id: String) = get(id)?.name ?: id.replace('-', ' ').replaceFirstChar { it.uppercase() }
    fun generationName(modelId: String, gen: String) = get(modelId)?.generations?.firstOrNull { it.id == gen }?.name ?: ""

    /** Match a DVSA model name such as "S-MAX ZETEC TDCI" to one of our models. */
    fun match(dvsaModel: String): FordModel? {
        val n = norm(dvsaModel)
        return all.filter { n.startsWith(norm(it.name)) || n.startsWith(norm(it.id)) }.maxByOrNull { it.name.length }
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    companion object {
        fun parse(o: JSONObject): FordModel {
            val gens = o.optJSONArray("generations")
            return FordModel(
                o.getString("id"), o.optString("name", o.getString("id")),
                if (gens == null) emptyList() else (0 until gens.length()).map {
                    val g = gens.getJSONObject(it)
                    Generation(g.getString("id"), g.optString("name", g.getString("id")), g.optString("years"))
                },
            )
        }
    }
}
