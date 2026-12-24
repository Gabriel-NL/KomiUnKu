package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.xml.sax.InputSource

object ComicInfoManager {
    internal fun parseRoot(text: String): Element {
        require(!text.contains("<!DOCTYPE", ignoreCase = true))
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(InputSource(StringReader(text.removePrefix("\uFEFF")))).documentElement
        require(root.tagName == "ComicInfo")
        return root
    }

    internal fun rewriteNames(
        original: ByteArray,
        official: String,
        alternatives: List<String>,
    ): ByteArray {
        val root = parseRoot(original.decodeToString(throwOnInvalidSequence = true))
        val document = root.ownerDocument
        val children = root.childNodes
        for (index in children.length - 1 downTo 0) {
            val child = children.item(index)
            if (child.nodeName == "OfficialName" || child.nodeName == "AlternativeNames") {
                root.removeChild(child)
            }
        }
        root.appendChild(document.createElement("OfficialName").apply { textContent = official })
        val aliases = document.createElement("AlternativeNames")
        for (name in alternatives) {
            aliases.appendChild(document.createElement("Name").apply { textContent = name })
        }
        root.appendChild(aliases)
        return serialize(root)
    }

    internal fun rewriteTags(original: ByteArray, tags: Set<String>): ByteArray {
        val root = parseRoot(original.decodeToString(throwOnInvalidSequence = true))
        val document = root.ownerDocument
        val children = root.childNodes
        for (i in children.length - 1 downTo 0) {
            val child = children.item(i)
            if (child is Element && child.tagName == "KomiUnKuTags") {
                root.removeChild(child)
            }
        }
        // An empty override means the user deliberately cleared the imported tags.
        val container = document.createElement("KomiUnKuTags")
        for (tag in normalizeTags(tags).sorted()) {
            container.appendChild(document.createElement("Tag").apply { textContent = tag })
        }
        root.appendChild(container)
        return serialize(root)
    }

    internal fun serialize(root: Element): ByteArray {
        return ByteArrayOutputStream().use { output ->
            val transformer = TransformerFactory.newInstance().newTransformer()
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            transformer.transform(DOMSource(root.ownerDocument), StreamResult(output))
            output.toByteArray()
        }
    }

    internal fun rewriteInfo(original: ByteArray, info: PublicationInfo, summary: String): ByteArray {
        val root = parseRoot(original.decodeToString(throwOnInvalidSequence = true))
        val fields = mapOf(
            "Writer" to info.author.trim(),
            "Penciller" to info.artist.trim(),
            "KomiUnKuStatus" to info.status.name,
            "Summary" to summary.trim(),
        )
        for (index in root.childNodes.length - 1 downTo 0) {
            val child = root.childNodes.item(index)
            if (child.nodeName in fields) {
                root.removeChild(child)
            }
        }
        for ((name, value) in fields) {
            if (value.isNotEmpty()) {
                root.appendChild(root.ownerDocument.createElement(name).apply { textContent = value })
            }
        }
        return serialize(root)
    }

    // ========== INTERRUPTED WRITES ==========

    private fun recovery(context: Context) =
        context.getSharedPreferences("pending-xml", Context.MODE_PRIVATE)

    internal fun recover(context: Context, uri: Uri) {
        val pending = recovery(context)
        val key = uri.toString()
        val encoded = pending.getString(key, null) ?: return
        val resolver = context.contentResolver
        val original = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        fun read() = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
        val bytes = read()
        val intended = pending.getString("$key#target", null)
        if (!bytes.contentEquals(original) &&
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP) != intended) {
            check(bytes.isEmpty() || (intended != null &&
                android.util.Base64.decode(intended, android.util.Base64.NO_WRAP)
                    .take(bytes.size) == bytes.toList())) {
                "Unrecognized XML changes. Recovery copy retained for $uri."
            }
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(original) }
            check(read().contentEquals(original))
        }
        check(pending.edit().remove(key).remove("$key#target").commit())
    }

    @Synchronized
    internal fun updateMetadata(
        context: Context,
        uri: Uri,
        updateDatabase: () -> Unit,
        transform: (ByteArray) -> ByteArray,
    ) {
        val resolver = context.contentResolver
        fun read() = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
        fun write(bytes: ByteArray) {
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            check(read().contentEquals(bytes)) { "Could not verify ComicInfo.xml." }
        }

        val original = read()
        val updated = transform(original)
        parseRoot(updated.decodeToString())
        val pending = recovery(context)
        val key = uri.toString()
        check(pending.edit()
            .putString(key, android.util.Base64.encodeToString(original, android.util.Base64.NO_WRAP))
            .putString("$key#target", android.util.Base64.encodeToString(updated, android.util.Base64.NO_WRAP))
            .commit())
        try {
            commitMetadata(original, updated, ::write, updateDatabase)
        } catch (failure: Exception) {
            if (failure.suppressed.isNotEmpty()) {
                throw IllegalStateException("XML restore failed. Recovery copy retained.", failure)
                    .apply { addSuppressed(failure.suppressed.first()) }
            }
            throw failure
        }
        pending.edit().remove(key).remove("$key#target").apply()
    }

    internal fun commitMetadata(
        original: ByteArray,
        updated: ByteArray,
        write: (ByteArray) -> Unit,
        updateDatabase: () -> Unit,
    ) {
        try {
            write(updated)
            updateDatabase()
        } catch (failure: Exception) {
            try {
                write(original)
            } catch (rollback: Exception) {
                failure.addSuppressed(rollback)
            }
            throw failure
        }
    }
}
