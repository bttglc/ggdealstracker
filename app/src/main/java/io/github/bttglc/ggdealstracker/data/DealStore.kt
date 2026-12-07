package io.github.bttglc.ggdealstracker.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Last fetched snapshot, kept in a file and mirrored in a StateFlow so the widget and the
 * settings screen redraw as soon as a refresh finishes.
 */
class DealStore private constructor(private val file: File) {

    private val _snapshot = MutableStateFlow(read())
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    /** True while a refresh runs in this process. */
    val refreshing = MutableStateFlow(false)

    @Synchronized
    fun save(snapshot: Snapshot) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(snapshot.toJson().toString())
        tmp.renameTo(file)
        _snapshot.value = snapshot
    }

    @Synchronized
    fun clear() {
        file.delete()
        _snapshot.value = null
    }

    private fun read(): Snapshot? = try {
        if (file.exists()) Snapshot.fromJson(JSONObject(file.readText())) else null
    } catch (e: Exception) {
        null
    }

    companion object {
        @Volatile
        private var instance: DealStore? = null

        fun get(context: Context): DealStore = instance ?: synchronized(this) {
            instance ?: DealStore(File(context.applicationContext.filesDir, "snapshot.json"))
                .also { instance = it }
        }
    }
}
