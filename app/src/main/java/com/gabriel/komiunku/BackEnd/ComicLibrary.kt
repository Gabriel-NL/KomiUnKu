package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

data class ChapterFile(val id: Int, val number: String, val location: String)

data class ComicManifest(val title: String, val chapters: List<ChapterFile>, val tags: Set<String>)

data class LibraryBook(
    val name: String,
    val location: String,
    val chapters: List<ChapterFile>,
    val cover: String? = null,
    val folderID: Long? = null,
    val tags: Set<String> = emptySet(),
    val lastUpdated: Long = 0L,
)

object ComicLibrary {
    fun scan(context: Context, directory: DocumentFile): List<LibraryBook> {
        val books = mutableListOf<LibraryBook>()
        fun visit(folder: DocumentFile) {
            val children = folder.listFiles()
            val files = children.filter { it.isFile }.associateBy { it.name.orEmpty() }
            val archives = files.filterKeys { it.endsWith(".cbz", true) }
                .mapValues { it.value.uri.toString() }
            val modified = archives.entries.associate { (name, uri) ->
                uri to files.getValue(name).lastModified()
            }
            val xml = files.entries.firstOrNull { it.key.equals("ComicInfo.xml", true) }?.value
            val claimed = mutableSetOf<String>()
            if (xml != null && archives.isNotEmpty()) {
                try {
                    val text = context.contentResolver.openInputStream(xml.uri)!!.bufferedReader().use { it.readText() }
                    val manifest = parse(text, archives)
                    if (manifest != null) {
                        val title = folder.name.orEmpty()
                        val id = title.substringAfterLast('[', "").removeSuffix("]").toLongOrNull()
                        val cover = files.entries.firstOrNull { it.key.equals("cover.webp", true) }
                        books.add(
                            LibraryBook(
                                manifest.title.ifBlank { title.substringBeforeLast(" [") },
                                folder.uri.toString(),
                                manifest.chapters,
                                cover?.value?.uri?.toString(),
                                id?.takeIf { title.endsWith("]") && it > 0 },
                                manifest.tags,
                                manifest.chapters.maxOf { modified.getValue(it.location) },
                            ),
                        )
                        claimed.addAll(manifest.chapters.map { it.location })
                    }
                } catch (e: Exception) {
                    Log.w("ComicLibrary", "Invalid ComicInfo.xml, using standalone archives", e)
                }
            }
            for ((name, uri) in archives) {
                if (uri !in claimed) {
                    books.add(
                        LibraryBook(
                            name.dropLast(4),
                            uri,
                            listOf(ChapterFile(1, "1", uri)),
                            lastUpdated = modified.getValue(uri),
                        ),
                    )
                }
            }
            children.filter { it.isDirectory }.forEach { visit(it) }
        }
        visit(directory)
        return books
    }

    // Only direct sibling archives can be referenced. XML order defines reading order.
    fun parse(text: String, archives: Map<String, String>): ComicManifest? {
        require(!text.contains("<!DOCTYPE", ignoreCase = true))
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(InputSource(StringReader(text.removePrefix("\uFEFF")))).documentElement
        require(root.tagName == "ComicInfo")
        val sections = root.getElementsByTagName("Chapters")
        if (sections.length == 0) {
            return null
        }
        require(sections.length == 1)
        val nodes = (sections.item(0) as Element).getElementsByTagName("Chapter")
        val ids = mutableSetOf<Int>()
        val used = mutableSetOf<String>()
        val chapters = mutableListOf<ChapterFile>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as Element
            val id = node.getAttribute("ID").toInt()
            val number = node.getAttribute("Number").trim()
            val file = node.getAttribute("File")
            require(id > 0 && ids.add(id) && number.isNotEmpty() && used.add(file))
            val location = archives[file] ?: continue
            chapters.add(ChapterFile(id, number, location))
        }
        if (chapters.isEmpty()) {
            return null
        }
        val name = listOf("Series", "Title").map {
            root.getElementsByTagName(it).item(0)?.textContent.orEmpty().trim()
        }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val tags = mutableSetOf<String>()
        for (field in listOf("Genre", "Tags")) {
            val fields = root.getElementsByTagName(field)
            for (i in 0 until fields.length) {
                val node = fields.item(i)
                if (node.parentNode == root) {
                    node.textContent.orEmpty().split(',', ';')
                        .map { it.trim().lowercase() }
                        .filterTo(tags) { it.isNotEmpty() }
                }
            }
        }
        return ComicManifest(name, chapters, tags)
    }
}
