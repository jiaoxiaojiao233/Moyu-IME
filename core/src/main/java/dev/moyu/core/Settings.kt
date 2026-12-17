package dev.moyu.core

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.json.JSONArray

private val Context.storage by preferencesDataStore("moyu")
data class Profile(
    val id: String, val name: String, val base: String, val model: String,
    val prompt: String, val format: String, val stream: Boolean, val vision: Boolean,
    val tokens: Int, val first: Int, val total: Int, val temperature: Double? = null
) {
    fun encode() = JSONObject().put("id", id).put("name", name).put("base", base)
        .put("model", model).put("prompt", prompt).put("format",format)
        .put("stream",stream).put("vision",vision).put("tokens",tokens)
        .put("first",first).put("total",total).put("temp",temperature)
    companion object {
        fun decode(j: JSONObject) = Profile(j.getString("id"),j.getString("name"),
            j.getString("base"), j.getString("model"), j.getString("prompt"),
            j.getString("format"), j.getBoolean("stream"),j.getBoolean("vision"),
            j.getInt("tokens"),j.getInt("first"),j.getInt("total"),
            j.optDouble("temp").takeIf { it.isFinite() })
    }
}
class Settings(context: Context) {
    private val store = context.applicationContext.storage
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loaded = CompletableDeferred<Unit>()
    private val updates = kotlinx.coroutines.sync.Mutex()
    private val state = MutableStateFlow<Map<String,String>>(emptyMap())
    val data = state.asStateFlow()
    suspend fun awaitReady() { loaded.await() }
    init { scope.launch {
        runCatching {
            store.edit { prefs ->
                val keys=prefs.asMap().keys
                if(keys.isNotEmpty() && stringPreferencesKey("assistantMigration") !in keys)
                    prefs[stringPreferencesKey("upgraded")]="true"
                keys.map { it.name }.filter { it.startsWith("keyboard.") || it=="height" || it=="vibrate" }
                    .forEach { prefs.remove(stringPreferencesKey(it)) }
                prefs[stringPreferencesKey("assistantMigration")]="1"
            }
        }
        store.data.map { p -> p.asMap().mapKeys { it.key.name }.mapValues { it.value.toString() } }
        .catch { emit(emptyMap()) }.collect { state.value=it; loaded.complete(Unit) } } }
    operator fun get(key: String, default: String = "") = data.value[key] ?: default
    fun int(key: String, default: Int) = get(key).toIntOrNull() ?: default
    fun flag(key: String, default: Boolean = false) = get(key).toBooleanStrictOrNull() ?: default
    fun set(key: String, value: Any) { scope.launch(start=CoroutineStart.UNDISPATCHED) { try {update(mapOf(key to value.toString()))} catch(_:java.io.IOException){} } }
    suspend fun update(values: Map<String,String>) {
        updates.withLock {
        val snapshot = store.edit { p ->
            values.forEach { (k,v) -> p[stringPreferencesKey(k)] = v }
        }
        data.first { d -> values.all { (k,_) -> d[k] == snapshot[stringPreferencesKey(k)] } }
        }
    }
    fun profiles(): List<Profile> = runCatching {
        val a = JSONArray(get("profiles","[]"))
        List(a.length()) { Profile.decode(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun active(visual: Boolean = false) = profiles().firstOrNull {
        it.id == get(if(visual) "visual" else "text") && (!visual || it.vision)
    }
}
