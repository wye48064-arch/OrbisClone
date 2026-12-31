package com.wye.orbis.data.books

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.UUID
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Book(val id: String, val title: String, val author: String, val chapters: List<String>,
    val lengths: List<Int>, val cover: File?) {
    val total = lengths.sum().coerceAtLeast(1)
    fun progress(chapter: Int, offset: Int) =
        ((lengths.take(chapter).sum() + offset).toFloat() / total).coerceIn(0f, 1f)
}

internal fun decodeText(bytes: ByteArray): String {
    val raw = when {
        bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte() -> bytes.toString(Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte() -> bytes.toString(Charsets.UTF_16BE)
        else -> runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrElse { bytes.toString(charset("GB18030")) }
    }
    return raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
}

private val heading = Regex("""(?i)^(第[零〇一二三四五六七八九十百千万两0-9０-９]+[章节卷回部篇]|chapter\s+\d+|序章|楔子|尾声|后记).*""")

// 长章节拆成小段，阅读时只测量当前位置的文本。
internal fun splitText(text: String, name: String, emit: (String, String) -> Unit) {
    var label = name
    var part = 1
    val body = StringBuilder()
    fun flush() {
        val value = body.toString().trim()
        if (value.isNotEmpty()) {
            emit(if (part == 1) label else "$label · $part", value)
            part++
        }
        body.clear()
    }
    for (line in text.lineSequence()) {
        if (line.length <= 80 && heading.matches(line.trim())) {
            flush()
            label = line.trim()
            part = 1
        }
        var from = 0
        while (from < line.length) {
            if (body.length >= 12000) flush()
            var end = minOf(line.length, from + 12000 - body.length)
            if (end < line.length && line[end - 1].isHighSurrogate()) end--
            body.append(line, from, end)
            from = end
            if (end < line.length) flush()
        }
        body.append('\n')
    }
    flush()
}

private fun InputStream.limited(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val block = ByteArray(16384)
    while (true) {
        val read = read(block)
        if (read < 0) break
        require(out.size() + read <= limit) { "文件超出本地阅读容量" }
        out.write(block, 0, read)
    }
    return out.toByteArray()
}

private fun xml(bytes: ByteArray): Element {
    val raw = bytes.decodeToString()
    require(!raw.contains("<!ENTITY", true) && !raw.contains("<!DOCTYPE", true)) { "不支持含外部声明的目录" }
    val builder = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> throw IllegalArgumentException("目录不允许外部资源") }
    return builder.parse(raw.byteInputStream()).documentElement
}

private fun Element.elements(name: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", name)
    return List(nodes.length) { nodes.item(it) as Element }
}

private const val MB = 1024 * 1024

/** EPUB 按 OPF spine 顺序取正文。只读指定 ZIP 条目，不向磁盘解压外部路径。 */
internal fun readEpub(file: File, cover: File, emit: (String, String) -> Unit): Pair<String, String> =
    ZipFile(file).use { zip ->
        var remaining = 64 * MB
        fun entry(path: String, limit: Int): ByteArray {
            val item = requireNotNull(zip.getEntry(path)) { "EPUB 缺少目录或正文" }
            return zip.getInputStream(item).use { it.limited(minOf(limit, remaining)) }
                .also { remaining -= it.size }
        }
        val opfPath = xml(entry("META-INF/container.xml", MB)).elements("rootfile").first().getAttribute("full-path")
        val opf = xml(entry(opfPath, 2 * MB))
        val items = opf.elements("item").associateBy { it.getAttribute("id") }
        fun path(item: Element): String {
            val href = URLDecoder.decode(item.getAttribute("href").substringBefore('#').replace("+", "%2B"), "UTF-8")
            return File(File(opfPath).parentFile, href).normalize().invariantSeparatorsPath
        }
        val coverId = opf.elements("meta").firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content")
        val artwork = items.values.firstOrNull { it.getAttribute("properties").contains("cover-image") } ?: items[coverId]
        if (artwork != null) runCatching { cover.writeBytes(entry(path(artwork), 6 * MB)) }
        val order = opf.elements("itemref")
        require(order.size <= 5000) { "EPUB 章节过多" }
        for (ref in order) {
            val item = items[ref.getAttribute("idref")] ?: continue
            if (!item.getAttribute("media-type").contains("html")) continue
            val markup = entry(path(item), 8 * MB).decodeToString().substringAfterBody()
            val body = Html.fromHtml(markup, Html.FROM_HTML_MODE_COMPACT).toString().trim()
            if (body.isBlank()) continue
            val label = body.lineSequence().first().trim().take(32)
            splitText(body, label, emit)
        }
        opf.elements("title").firstOrNull()?.textContent.orEmpty().trim() to
            opf.elements("creator").firstOrNull()?.textContent.orEmpty().trim()
    }

private fun String.substringAfterBody(): String {
    val start = Regex("(?i)<body[^>]*>").find(this)?.range?.last ?: return this
    return substring(start + 1).substringBefore("</body>")
        .replace(Regex("(?is)<(style|script)\\b[^>]*>.*?</\\1>"), "")
}

class BookLibrary(context: Context) {
    private val app = context.applicationContext
    private val root = File(app.filesDir, "books")
    val prefs = app.getSharedPreferences("orbis_books", 0)

    suspend fun import(uri: Uri): Book = withContext(Dispatchers.IO) {
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
        val epub = name.endsWith(".epub", true) || resolver.getType(uri) == "application/epub+zip"
        require(epub || name.endsWith(".txt", true) || resolver.getType(uri) == "text/plain") { "请选择 TXT 或 EPUB 文件" }
        val id = UUID.randomUUID().toString()
        val dir = File(root, id)
        check(dir.mkdirs())
        val chapters = mutableListOf<String>()
        val lengths = mutableListOf<Int>()
        fun append(label: String, text: String) {
            require(chapters.size < 8000) { "本书章节过多" }
            File(dir, "c"+chapters.size).writeText(text)
            chapters.add(label)
            lengths.add(text.length)
        }
        try {
            val meta = requireNotNull(resolver.openInputStream(uri)).use { input ->
                if (epub) {
                    val archive = File(dir, "source.epub")
                    archive.outputStream().use { output ->
                        val buffer = ByteArray(32768)
                        var count = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            require(count <= 128 * MB) { "EPUB 超过 128 MB" }
                            output.write(buffer, 0, n)
                        }
                    }
                    readEpub(archive, File(dir, "cover"), ::append).also { archive.delete() }
                } else {
                    splitText(decodeText(input.limited(32 * MB)), "正文", ::append)
                    "" to ""
                }
            }
            require(chapters.isNotEmpty()) { "未找到可阅读的文字，请使用未加密的文字版电子书" }
            val title = meta.first.ifBlank { name.substringBeforeLast('.') }
            val data = JSONObject().put("title", title).put("author", meta.second)
                .put("chapters", JSONArray(chapters)).put("lengths", JSONArray(lengths))
            File(dir, "index.json").writeText(data.toString())
            readBook(dir)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }

    private fun readBook(dir: File): Book {
        val data = JSONObject(File(dir, "index.json").readText())
        val labels = data.getJSONArray("chapters")
        val lengths = data.getJSONArray("lengths")
        return Book(dir.name, data.getString("title"), data.getString("author"),
            List(labels.length()) { labels.getString(it) }, List(lengths.length()) { lengths.getInt(it) },
            File(dir, "cover").takeIf { it.isFile })
    }

    private fun hiddenIds(): MutableSet<String> = prefs.getStringSet("hidden_shelf", emptySet()).orEmpty().toMutableSet()

    fun isHiddenOnShelf(id: String): Boolean = id in hiddenIds()

    /** Soft shelf removal: hides from shelf without deleting the user's imported book files. */
    fun setHiddenOnShelf(id: String, hidden: Boolean) {
        val set = hiddenIds()
        if (hidden) set.add(id) else set.remove(id)
        prefs.edit().putStringSet("hidden_shelf", set).apply()
    }

    suspend fun bookById(id: String): Book? = withContext(Dispatchers.IO) {
        val dir = File(root, id)
        if (!dir.isDirectory || !File(dir, "index.json").isFile) null
        else runCatching { readBook(dir) }.getOrNull()
    }

    suspend fun shelf() = withContext(Dispatchers.IO) {
        val hidden = hiddenIds()
        root.listFiles().orEmpty().filter { it.name !in hidden }.sortedByDescending { it.lastModified() }.mapNotNull { runCatching { readBook(it) }.getOrNull() }
            .sortedByDescending { prefs.getLong("read:"+it.id, 0) }
    }

    suspend fun chapter(book: Book, index: Int) = withContext(Dispatchers.IO) {
        File(File(root, book.id), "c$index").readText()
    }
}
