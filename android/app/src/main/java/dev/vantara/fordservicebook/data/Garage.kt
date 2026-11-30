package dev.vantara.fordservicebook.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One saved car. Everything apart from [id], [name] and [modelId] is optional. */
data class Car(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val modelId: String,
    val generation: String = "",
    val vin: String = "",
    val reg: String = "",
    val year: Int? = null,
    val engine: String = "",
    val fuel: String = "",
    val colour: String = "",
    val motDue: String = "",      // yyyy-MM-dd
    val serviceMonths: Int = 12,
    val serviceMiles: Int = 12_000,
) {
    fun toJson() = JSONObject().apply {
        put("id", id); put("name", name); put("modelId", modelId); put("generation", generation)
        put("vin", vin); put("reg", reg); year?.let { put("year", it) }; put("engine", engine)
        put("fuel", fuel); put("colour", colour); put("motDue", motDue)
        put("serviceMonths", serviceMonths); put("serviceMiles", serviceMiles)
    }

    companion object {
        fun from(o: JSONObject) = Car(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name"), modelId = o.optString("modelId"), generation = o.optString("generation"),
            vin = o.optString("vin"), reg = o.optString("reg"), year = if (o.has("year")) o.optInt("year") else null,
            engine = o.optString("engine"), fuel = o.optString("fuel"), colour = o.optString("colour"),
            motDue = o.optString("motDue"), serviceMonths = o.optInt("serviceMonths", 12),
            serviceMiles = o.optInt("serviceMiles", 12_000),
        )
    }
}

/** A list of JSON records kept in one file in the app's private storage. */
open class JsonList<T>(context: Context, name: String, private val read: (JSONObject) -> T, private val write: (T) -> JSONObject) {
    private val file = File(context.filesDir, "$name.json")
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<T>> = _items

    private fun load(): List<T> = try {
        val arr = JSONArray(file.takeIf { it.exists() }?.readText() ?: "[]")
        (0 until arr.length()).map { read(arr.getJSONObject(it)) }
    } catch (_: Exception) { emptyList() }

    @Synchronized
    protected fun save(list: List<T>) {
        val arr = JSONArray().also { a -> list.forEach { a.put(write(it)) } }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
        _items.value = list
    }

    val value: List<T> get() = _items.value
}

/** "My garage": the cars you've saved, stored on the device only. */
class Garage(context: Context) : JsonList<Car>(context, "garage", Car::from, Car::toJson) {
    fun get(id: String) = value.firstOrNull { it.id == id }
    fun put(car: Car) = save(value.filterNot { it.id == car.id } + car)
    fun remove(id: String) = save(value.filterNot { it.id == id })
}
