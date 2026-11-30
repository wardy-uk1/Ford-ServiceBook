package dev.vantara.fordservicebook.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

// ---------------------------------------------------------------- your own PDFs

data class Doc(val id: String = UUID.randomUUID().toString(), val carId: String, val title: String, val file: String, val added: String = LocalDate.now().toString()) {
    fun toJson() = JSONObject().put("id", id).put("carId", carId).put("title", title).put("file", file).put("added", added)
    companion object { fun from(o: JSONObject) = Doc(o.getString("id"), o.getString("carId"), o.optString("title"), o.getString("file"), o.optString("added")) }
}

/** PDFs you've imported (owner's manual, Haynes, receipts), copied into the app so they work offline. */
class Docs(private val context: Context) : JsonList<Doc>(context, "docs", Doc::from, Doc::toJson) {
    private val dir get() = File(context.filesDir, "docs").apply { mkdirs() }
    fun file(doc: Doc) = File(dir, doc.file)
    fun forCar(carId: String) = value.filter { it.carId == carId }.sortedBy { it.title.lowercase() }

    fun import(carId: String, uri: Uri): Doc {
        val name = displayName(context, uri) ?: "Document.pdf"
        val doc = Doc(carId = carId, title = name.removeSuffix(".pdf").removeSuffix(".PDF"), file = "${UUID.randomUUID()}.pdf")
        context.contentResolver.openInputStream(uri)!!.use { input -> file(doc).outputStream().use { input.copyTo(it) } }
        save(value + doc)
        return doc
    }

    fun rename(id: String, title: String) = save(value.map { if (it.id == id) it.copy(title = title) else it })
    fun remove(id: String) {
        value.firstOrNull { it.id == id }?.let { file(it).delete() }
        save(value.filterNot { it.id == id })
    }
    fun removeCar(carId: String) = value.filter { it.carId == carId }.forEach { remove(it.id) }
}

// ---------------------------------------------------------------- DIY notes

data class Note(
    val id: String = UUID.randomUUID().toString(), val carId: String, val title: String, val body: String,
    val date: String = LocalDate.now().toString(), val photos: List<String> = emptyList(),
) {
    fun toJson() = JSONObject().put("id", id).put("carId", carId).put("title", title).put("body", body).put("date", date)
        .put("photos", JSONArray(photos))
    companion object {
        fun from(o: JSONObject): Note {
            val p = o.optJSONArray("photos") ?: JSONArray()
            return Note(o.getString("id"), o.getString("carId"), o.optString("title"), o.optString("body"), o.optString("date"), (0 until p.length()).map { p.getString(it) })
        }
    }
}

/** Your write-ups of jobs: steps, torque figures, part numbers, photos. */
class Notes(private val context: Context) : JsonList<Note>(context, "notes", Note::from, Note::toJson) {
    private val dir get() = File(context.filesDir, "photos").apply { mkdirs() }
    fun photo(name: String) = File(dir, name)
    fun get(id: String) = value.firstOrNull { it.id == id }
    fun forCar(carId: String) = value.filter { it.carId == carId }.sortedByDescending { it.date }
    fun put(note: Note) = save(value.filterNot { it.id == note.id } + note)

    fun addPhoto(uri: Uri): String {
        val name = "${UUID.randomUUID()}.jpg"
        context.contentResolver.openInputStream(uri)!!.use { input -> photo(name).outputStream().use { input.copyTo(it) } }
        return name
    }

    fun remove(id: String) {
        get(id)?.photos?.forEach { photo(it).delete() }
        save(value.filterNot { it.id == id })
    }
    fun removeCar(carId: String) = value.filter { it.carId == carId }.forEach { remove(it.id) }
}

// ---------------------------------------------------------------- service log

data class LogEntry(
    val id: String = UUID.randomUUID().toString(), val carId: String, val date: String, val mileage: Int?,
    val kind: String, val details: String = "", val cost: String = "",
) {
    val isService get() = kind == KIND_SERVICE
    fun toJson() = JSONObject().put("id", id).put("carId", carId).put("date", date).put("mileage", mileage ?: JSONObject.NULL)
        .put("kind", kind).put("details", details).put("cost", cost)
    companion object {
        const val KIND_SERVICE = "Service"
        val KINDS = listOf(KIND_SERVICE, "MOT", "Repair", "Parts", "Tyres", "Fuel", "Other")
        fun from(o: JSONObject) = LogEntry(
            o.getString("id"), o.getString("carId"), o.optString("date"),
            if (o.isNull("mileage") || !o.has("mileage")) null else o.optInt("mileage"),
            o.optString("kind", "Other"), o.optString("details"), o.optString("cost"),
        )
    }
}

data class Due(val label: String, val date: LocalDate?, val miles: Int?, val overdue: Boolean, val soon: Boolean)

class ServiceLog(context: Context) : JsonList<LogEntry>(context, "servicelog", LogEntry::from, LogEntry::toJson) {
    fun forCar(carId: String) = value.filter { it.carId == carId }.sortedWith(compareByDescending<LogEntry> { it.date }.thenByDescending { it.mileage ?: 0 })
    fun put(e: LogEntry) = save(value.filterNot { it.id == e.id } + e)
    fun remove(id: String) = save(value.filterNot { it.id == id })
    fun removeCar(carId: String) = save(value.filterNot { it.carId == carId })

    fun latestMileage(carId: String) = forCar(carId).mapNotNull { it.mileage }.maxOrNull()

    /** When the next service and MOT are due. */
    fun due(car: Car, today: LocalDate = LocalDate.now()): List<Due> {
        val out = mutableListOf<Due>()
        val last = forCar(car.id).firstOrNull { it.isService }
        if (last != null) {
            val date = runCatching { LocalDate.parse(last.date).plusMonths(car.serviceMonths.toLong()) }.getOrNull()
            val miles = last.mileage?.plus(car.serviceMiles)
            val now = latestMileage(car.id)
            val overdue = (date != null && date.isBefore(today)) || (miles != null && now != null && now >= miles)
            val soon = (date != null && date.isBefore(today.plusDays(30))) || (miles != null && now != null && now >= miles - 1000)
            out += Due("Service", date, miles, overdue, soon)
        }
        runCatching { LocalDate.parse(car.motDue) }.getOrNull()?.let { d ->
            out += Due("MOT", d, null, d.isBefore(today), d.isBefore(today.plusDays(30)))
        }
        return out
    }
}

fun displayName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
} catch (_: Exception) { null }
