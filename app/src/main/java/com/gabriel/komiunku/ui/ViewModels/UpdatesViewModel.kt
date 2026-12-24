package com.gabriel.komiunku.ui.ViewModels

import android.app.Application
import android.graphics.BitmapFactory
import androidx.lifecycle.*
import com.gabriel.komiunku.BackEnd.Updates.*
import com.gabriel.komiunku.BackEnd.Versioning.*
import com.gabriel.komiunku.settings.AppSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*

// ========== STATE ==========

internal data class UpdateState(
    val rows: List<UpdateRow> = emptyList(),
    val history: Map<Long, UpdateRow> = emptyMap(),
    val expanded: Set<String> = emptySet(),
    val local: Boolean = true,
    val online: Boolean = true,
    val loading: Boolean = true,
    val error: String? = null,
    val root: String? = null,
)

internal class UpdatesViewModel(
    private val app: Application,
    private val saved: SavedStateHandle,
) : AndroidViewModel(app) {
    private val mutable = MutableStateFlow(UpdateState(
        local = saved["local"] ?: true, online = saved["online"] ?: true))
    val state = mutable.asStateFlow()
    private val prefs = app.getSharedPreferences("update-dismissals", 0)
    private val writes = Mutex()
    private var load: Job? = null
    private var store: VersionStore? = null
    private val pending = mutableSetOf<String>()
    private var catalogue = emptyList<MangaCatalogueEntry>()

    // ========== FEED ==========

    private fun releases(): List<Release> = emptyList()

    fun reload(entries: List<MangaCatalogueEntry>) {
        catalogue = entries
        load?.cancel()
        val root = AppSettings.getMainFolder(app)
        if (root?.toString() != mutable.value.root || root == null) {
            store = null
            mutable.value = UpdateState(local = state.value.local, online = state.value.online,
                root = root?.toString(), loading = root != null)
        }
        if (root == null) { return }
        mutable.update { it.copy(loading = true, error = null) }
        load = viewModelScope.launch {
            try {
                val (source, history, rows) = withContext(Dispatchers.IO) {
                    val source = VersionStore.lock.withLock { VersionStore(app, root) }
                    val versions = source.history
                    val titles = entries.associate { it.mangaID to it.mangaName }
                    val all = localRows(source.library, versions, titles, emptySet()).filter { it.mangaID in titles }
                    fun hidden(key: String) = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
                    val tokens = all.flatMap { hidden(it.key) }.toSet()
                    val local = localRows(source.library, versions, titles, tokens).filter { it.mangaID in titles }
                    val online = onlineRows(source.library, releases(), titles, ::hidden).filter { it.mangaID in titles }
                    Triple(source, all.associateBy { it.mangaID }, local + online)
                }
                if (AppSettings.getMainFolder(app) != root) { return@launch }
                store = source
                val visible = rows.filterNot { it.key in pending }
                mutable.update { old ->
                    old.copy(rows = visible, history = history, loading = false,
                        expanded = old.expanded.intersect(visible.map { it.key }.toSet()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(loading = false, error = failure.message ?: "Cannot load updates") }
            }
        }
    }

    suspend fun cover(library: String, name: String) = withContext(Dispatchers.IO) {
        val bytes = VersionStore.lock.withLock {
            val source = checkNotNull(store)
            check(source.library == library && source.root == AppSettings.getMainFolder(app))
            source.asset(name)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    // ========== ACTIONS ==========

    fun toggle(local: Boolean) {
        val old = state.value
        val next = if (local) { old.copy(local = !old.local) } else { old.copy(online = !old.online) }
        saved["local"] = next.local
        saved["online"] = next.online
        mutable.value = next.copy(expanded = emptySet())
    }

    fun collapse() {
        mutable.update { it.copy(expanded = emptySet()) }
    }

    fun expand(key: String, open: Boolean) {
        mutable.update { it.copy(expanded = if (open) { it.expanded + key } else { it.expanded - key }) }
    }

    fun dismiss(row: UpdateRow, onFailure: () -> Unit) {
        if (!pending.add(row.key)) { return }
        mutable.update { it.copy(rows = it.rows - row, expanded = it.expanded - row.key) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    writes.withLock {
                        val old = prefs.getStringSet(row.key, emptySet()).orEmpty().toSet()
                        if (!prefs.edit().putStringSet(row.key, old + row.tokens()).commit()) {
                            prefs.edit().putStringSet(row.key, old).commit()
                            error("Dismissal failed")
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onFailure()
            } finally {
                pending.remove(row.key)
                if (isActive) { reload(catalogue) }
            }
        }
    }
}
