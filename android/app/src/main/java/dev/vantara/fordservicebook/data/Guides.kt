package dev.vantara.fordservicebook.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * A repair guide bundled with the app.
 * [pdf] is a file name inside assets/guides/pdf, [video] a web link (may be blank).
 */
data class Guide(
    val id: String,
    val title: String,
    val model: String,
    val generation: String,
    val category: String,
    val pdf: String,
    val video: String,
    val url: String,
)

/**
 * The guides index (assets/guides/index.json), made by the AUTODOC workflow:
 * { "models": [ {id, name, generations:[{id,name,years}]} ], "guides": [ {id,title,model,generation,category,pdf,video,url} ] }
 * A build without guides simply has an empty index.
 */
class Guides(private val context: Context) {
    private val index: JSONObject? by lazy {
        try { JSONObject(context.assets.open("guides/index.json").bufferedReader().use { it.readText() }) } catch (_: Exception) { null }
    }

    val all: List<Guide> by lazy {
        val arr = index?.optJSONArray("guides") ?: return@lazy emptyList()
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Guide(
                o.optString("id"), o.optString("title"), o.optString("model"), o.optString("generation"),
                o.optString("category").ifBlank { "Other" }, o.optString("pdf"), o.optString("video"), o.optString("url"),
            )
        }
    }

    val models: List<FordModel> by lazy {
        val arr = index?.optJSONArray("models") ?: return@lazy emptyList()
        (0 until arr.length()).map { Models.parse(arr.getJSONObject(it)) }
    }

    val available get() = all.isNotEmpty()

    fun get(id: String) = all.firstOrNull { it.id == id }

    /** Guides for a car: its generation if we know it, otherwise everything for the model. */
    fun forCar(car: Car): List<Guide> {
        val model = all.filter { it.model == car.modelId }
        if (car.generation.isBlank()) return model
        return model.filter { it.generation.isBlank() || it.generation == car.generation }
    }

    /** Copies a bundled PDF out of the APK so it can be opened, printed or shared. */
    fun file(guide: Guide): File {
        val out = File(context.cacheDir, "guides/${guide.pdf}")
        if (!out.exists()) {
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, out.name + ".tmp")
            context.assets.open("guides/pdf/${guide.pdf}").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(out)
        }
        return out
    }
}
