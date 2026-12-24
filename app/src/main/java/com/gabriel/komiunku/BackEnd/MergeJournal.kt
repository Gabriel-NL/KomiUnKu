package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.Versioning.VersionStore
import com.gabriel.komiunku.BackEnd.Versioning.publishMerge
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

// ========== DURABLE FILE OPERATIONS ==========

internal class MergeJournal(private val context: Context, private val root: Uri) {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("chapter-merge", Context.MODE_PRIVATE)
    private val key = root.toString()
    val token = UUID.randomUUID().toString()
    private val backups = JSONArray()
    private val created = JSONArray()
    private val state = JSONObject().put("token", token).put("backups", backups).put("created", created)

    private fun persist() {
        check(prefs.edit().putString(key, state.toString()).commit()) { "Cannot save recovery journal." }
    }

    private fun files(parent: Uri) = ComicLibrary.children(context, parent)

    fun signature(uri: Uri, output: OutputStream? = null): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        checkNotNull(resolver.openInputStream(uri)).use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) { break }
                digest.update(buffer, 0, count)
                output?.write(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun create(parent: Uri, name: String, type: String): Uri {
        check(files(parent).none { it.name.equals(name, true) }) { "$name already exists." }
        val uri = checkNotNull(Docs.createDocument(resolver, parent, type, name))
        val item = JSONObject().put("uri", uri.toString()).put("parent", parent.toString())
        created.put(item)
        persist()
        check(files(parent).single { it.uri == uri }.name == name) { "Storage renamed $name." }
        return uri
    }

    fun copy(source: Uri, target: Uri) {
        val original = checkNotNull(resolver.openOutputStream(target, "wt")).use { signature(source, it) }
        check(signature(target) == original) { "Copy verification failed." }
    }

    // Keep originals in place under unique backup names until SQLite commits.
    fun hold(parent: Uri, file: ComicLibrary.Child, expected: String) {
        val backup = ".komi-$token-${backups.length()}.bak"
        check(files(parent).none { it.name == backup })
        check(signature(file.uri) == expected) { "Source changed. Refresh and retry." }
        backups.put(JSONObject().put("parent", parent.toString()).put("name", file.name)
            .put("backup", backup).put("hash", expected))
        persist()
        val moved = checkNotNull(Docs.renameDocument(resolver, file.uri, backup))
        check(files(parent).single { it.uri == moved }.name == backup && signature(moved) == expected)
    }

    fun ready(report: String?, emptyFolder: String?) {
        for (i in 0 until created.length()) {
            val item = created.getJSONObject(i)
            val uri = Uri.parse(item.getString("uri"))
            val file = files(Uri.parse(item.getString("parent"))).single { it.uri == uri }
            if (!file.folder) { item.put("hash", signature(uri)) }
        }
        state.put("report", report).put("folder", emptyFolder)
        persist()
    }

    // ========== RESTART RECOVERY ==========

    fun recover() {
        val pending = prefs.getString(key, null)?.let { JSONObject(it) } ?: return
        val committed = MangaRepository(context).mergeCommitted(pending.getString("token"))
        if (committed) {
            val outputs = pending.getJSONArray("created")
            for (i in 0 until outputs.length()) {
                val output = outputs.getJSONObject(i)
                if (output.has("hash")) {
                    check(signature(Uri.parse(output.getString("uri"))) == output.getString("hash")) {
                        "Merged files changed. Recovery copies retained."
                    }
                }
            }
            if (pending.has("report")) { VersionStore(context, root).publishMerge(pending.getString("report")) }
        } else {
            val entries = pending.getJSONArray("created")
            for (i in entries.length() - 1 downTo 0) {
                val item = entries.getJSONObject(i)
                val parent = Uri.parse(item.getString("parent"))
                val uri = Uri.parse(item.getString("uri"))
                val file = files(parent).singleOrNull { it.uri == uri }
                if (file != null) {
                    check(!file.folder || files(uri).isEmpty())
                    check(Docs.deleteDocument(resolver, uri))
                }
                entries.remove(i)
                check(prefs.edit().putString(key, pending.toString()).commit())
            }
        }
        val originals = pending.getJSONArray("backups")
        for (i in originals.length() - 1 downTo 0) {
            val item = originals.getJSONObject(i)
            val parent = Uri.parse(item.getString("parent"))
            val name = item.getString("name")
            val children = files(parent)
            val copy = children.singleOrNull { it.name == item.getString("backup") }
            if (copy != null) {
                check(signature(copy.uri) == item.getString("hash")) { "Recovery copy changed." }
                if (committed) {
                    check(Docs.deleteDocument(resolver, copy.uri))
                } else {
                    check(children.none { it.name == name }) { "Cannot restore occupied file $name." }
                    checkNotNull(Docs.renameDocument(resolver, copy.uri, name))
                }
            }
            if (!committed) {
                check(signature(files(parent).single { it.name == name }.uri) == item.getString("hash"))
            }
            originals.remove(i)
            check(prefs.edit().putString(key, pending.toString()).commit())
        }
        if (committed && pending.has("folder")) {
            val folder = Uri.parse(pending.getString("folder"))
            val directory = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, folder)
            if (directory?.exists() == true && files(folder).isEmpty()) {
                check(Docs.deleteDocument(resolver, folder))
            }
        }
        check(prefs.edit().remove(key).commit())
    }
}
