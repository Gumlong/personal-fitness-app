package com.personalfitness.app.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class ExerciseMedia(
    val preview: Uri?,
    val animation: Uri?,
    val credit: String? = null,
    val sourceUrl: String? = null,
    val licenseUrl: String? = null,
)

internal class ExerciseMediaLibrary(context: Context) {
    private val app = context.applicationContext
    private val directory = File(app.noBackupFilesDir, "exercise-media")
    private val index = AtomicFile(File(directory, "index.json"))
    private val state = MutableStateFlow<Map<String, ExerciseMedia>>(emptyMap())
    val media: StateFlow<Map<String, ExerciseMedia>> = state.asStateFlow()

    private val bundled = CoroutineScope(Dispatchers.IO).async {
        val entries = runCatching {
            app.assets.open("exercise-media/index.json").bufferedReader().use {
                readIndex(JSONArray(it.readText()), bundled = true)
            }
        }.getOrDefault(emptyMap())
        importLock.withLock {
            val imported = runCatching { readImportedIndex() }.getOrDefault(emptyMap())
            publish(entries, imported)
        }
        entries
    }

    suspend fun importZip(uri: Uri, knownIds: Set<String>): Int = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            throw IOException("请选择手机存储中的动作素材 ZIP。")
        }
        val bundledEntries = bundled.await()
        importLock.withLock {
            try {
                importPack(uri, knownIds, bundledEntries)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (limit: MediaLimitException) {
                throw limit
            } catch (_: Exception) {
                throw IOException("无法导入动作素材，请检查 ZIP 是否完整、手机空间是否充足。")
            }
        }
    }

    private suspend fun importPack(
        uri: Uri,
        knownIds: Set<String>,
        bundledEntries: Map<String, IndexedMedia>,
    ): Int {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException()
        val previous = readImportedIndex()
        cleanUnusedPacks(previous)

        val archive = File.createTempFile("archive-", ".zip", directory)
        val pack = File(directory, "pack-${UUID.randomUUID()}")
        var writingIndex = false
        try {
            val source = app.contentResolver.openInputStream(uri) ?: throw IOException()
            source.use { input ->
                archive.outputStream().use { output -> copyLimited(input, output, MAX_ARCHIVE_BYTES) }
            }
            if (!pack.mkdir()) throw IOException()
            val incoming = ZipFile(archive).use { extractPack(it, pack, knownIds) }
            val updated = previous.toMutableMap()
            var changed = 0
            for ((id, addition) in incoming) {
                val next = updated[id]?.withNewMedia(addition) ?: addition
                if (next != updated[id]) {
                    updated[id] = next
                    changed++
                }
            }
            if (changed == 0) return 0
            currentCoroutineContext().ensureActive()
            // Publish the immutable files and index as a single update once the import is complete.
            withContext(NonCancellable) {
                writingIndex = true
                writeImportedIndex(updated)
                publish(bundledEntries, updated)
            }
            return changed
        } finally {
            archive.delete()
            // Preserve the files if the index write may have committed. The next import removes
            // abandoned files against the last readable index.
            if (!writingIndex) removeUnusedMedia(pack, emptySet())
        }
    }

    private suspend fun extractPack(
        zip: ZipFile,
        pack: File,
        knownIds: Set<String>,
    ): Map<String, IndexedMedia> {
        if (zip.size() > MAX_ZIP_ENTRIES) throw MediaLimitException()
        val entries = zip.entries().asSequence().mapNotNull { entry ->
            if (entry.isDirectory) return@mapNotNull null
            val media = exerciseMediaZipEntry(entry.name) ?: return@mapNotNull null
            if (media.id !in knownIds) return@mapNotNull null
            entry to media
        }.toList()
        // Compatible packs have one data/exercises.json at their dataset root.
        val metadata = entries.asSequence().map { it.second.root }.distinct()
            .mapNotNull { root -> zip.getEntry(zipPath(root, "data/exercises.json"))?.let { root to it } }
            .firstOrNull()
        val credits = if (metadata == null || metadata.second.size > MAX_METADATA_BYTES) {
            emptyMap()
        } else {
            try {
                zip.getInputStream(metadata.second).use { source ->
                    readCredits(BoundedInputStream(source, MAX_METADATA_BYTES), metadata.first, knownIds)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                emptyMap()
            } catch (_: IllegalStateException) {
                emptyMap()
            }
        }

        var remaining = MAX_EXTRACTED_BYTES
        val rows = mutableMapOf<String, IndexedMedia>()
        val roots = mutableMapOf<String, String>()
        for ((entry, match) in entries) {
            currentCoroutineContext().ensureActive()
            val old = rows[match.id]
            if (old != null && roots[match.id] != match.root) continue
            if ((if (match.isAnimation) old?.animation else old?.preview) != null) continue
            if (entry.size == 0L || entry.size > MAX_MEDIA_BYTES) continue

            val name = "${match.id}.${if (match.isAnimation) "gif" else "jpg"}"
            val file = File(pack, name)
            val size = zip.getInputStream(entry).use { source ->
                file.outputStream().use { output ->
                    copyLimited(source, output, minOf(MAX_MEDIA_BYTES, remaining))
                }
            }
            remaining -= size
            if (!validMedia(file, match.isAnimation)) {
                file.delete()
                continue
            }

            val relative = "${pack.name}/$name"
            val credit = credits[entry.name] ?: Credit(credit = "本机导入")
            val incoming = if (match.isAnimation) IndexedMedia(animation = relative, credits = credit)
            else IndexedMedia(preview = relative, credits = credit)
            rows[match.id] = old?.withNewMedia(incoming) ?: incoming
            roots[match.id] = match.root
        }
        return rows
    }

    private fun publish(bundled: Map<String, IndexedMedia>, imported: Map<String, IndexedMedia>) {
        val bundledMedia = bundled.mapValues { (_, item) ->
            item.toMedia { Uri.parse("file:///android_asset/exercise-media/$it") }
        }
        val importedMedia = imported.mapNotNull { (id, item) ->
            val local = item.toMedia { path -> File(directory, path).takeIf(File::isFile)?.let(Uri::fromFile) }
            if (local.preview == null && local.animation == null) null else id to local
        }.toMap()
        state.value = bundledMedia + importedMedia
    }

    private fun readImportedIndex(): Map<String, IndexedMedia> {
        val stored = try {
            index.readFully().toString(Charsets.UTF_8)
        } catch (missing: FileNotFoundException) {
            if (index.baseFile.exists()) throw missing
            return emptyMap()
        }
        return readIndex(JSONArray(stored), bundled = false)
    }

    private fun writeImportedIndex(items: Map<String, IndexedMedia>) {
        val array = JSONArray()
        for ((id, item) in items) {
            array.put(
                JSONObject()
                    .put("id", id)
                    .put("preview", item.preview)
                    .put("animation", item.animation)
                    .put("credit", item.credits.credit)
                    .put("sourceUrl", item.credits.sourceUrl)
                    .put("licenseUrl", item.credits.licenseUrl),
            )
        }
        val contents = array.toString().toByteArray(Charsets.UTF_8)
        val stream = index.startWrite()
        try {
            stream.write(contents)
        } catch (failure: Exception) {
            index.failWrite(stream)
            throw failure
        }
        index.finishWrite(stream)
        // AtomicFile can log rename errors rather than throwing.
        if (!index.readFully().contentEquals(contents)) throw IOException()
    }

    private fun cleanUnusedPacks(used: Map<String, IndexedMedia>) {
        val keep = used.values.flatMap { listOfNotNull(it.preview, it.animation) }.toSet()
        for (file in directory.listFiles().orEmpty()) {
            if (file.isDirectory && PACK_NAME.matches(file.name)) removeUnusedMedia(file, keep)
            if (file.isFile && TEMP_ARCHIVE_NAME.matches(file.name)) file.delete()
        }
    }

    private fun removeUnusedMedia(pack: File, keep: Set<String>) {
        pack.listFiles()?.forEach { file ->
            if ("${pack.name}/${file.name}" !in keep) file.delete()
        }
        pack.delete()
    }

    private companion object {
        val importLock = Mutex()
    }
}

internal data class ExerciseMediaZipEntry(val id: String, val root: String, val isAnimation: Boolean)

internal fun exerciseMediaZipEntry(path: String): ExerciseMediaZipEntry? {
    if (path.length > 512 || path.any { it == '\\' || it.isISOControl() }) return null
    val parts = path.split('/')
    if (parts.size !in 2..8 || parts.any { it.isEmpty() || it == "." || it == ".." }) return null
    val match = ZIP_IMAGE_NAME.matchEntire(parts.last()) ?: return null
    val isAnimation = match.groupValues[2].equals("gif", ignoreCase = true)
    val folder = if (isAnimation) "videos" else "images"
    if (!parts[parts.lastIndex - 1].equals(folder, ignoreCase = true)) return null
    return ExerciseMediaZipEntry(match.groupValues[1], parts.dropLast(2).joinToString("/"), isAnimation)
}

private data class IndexedMedia(
    val preview: String? = null,
    val animation: String? = null,
    val credits: Credit,
) {
    fun toMedia(resolve: (String) -> Uri?) = ExerciseMedia(
        preview?.let(resolve),
        animation?.let(resolve),
        credits.credit,
        credits.sourceUrl,
        credits.licenseUrl,
    )

    fun withNewMedia(new: IndexedMedia): IndexedMedia = when {
        credits == new.credits -> new.copy(preview = new.preview ?: preview, animation = new.animation ?: animation)
        new.preview != null && new.animation != null -> new
        preview != null && animation != null -> this
        new.animation != null -> new
        animation != null -> this
        else -> new
    }
}

private data class Credit(
    val credit: String? = null,
    val sourceUrl: String? = null,
    val licenseUrl: String? = null,
)

private fun readIndex(array: JSONArray, bundled: Boolean): Map<String, IndexedMedia> = buildMap {
    val validPath = if (bundled) BUILTIN_PATH else IMPORTED_PATH
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val id = row.optionalText("id") ?: continue
        val preview = row.optionalText("preview")?.takeIf(validPath::matches)
        val animation = row.optionalText("animation")?.takeIf(validPath::matches)
        if (preview == null && animation == null) continue
        put(
            id,
            IndexedMedia(
                preview,
                animation,
                Credit(row.optionalText("credit"), safeWebUrl(row.optionalText("sourceUrl")), safeWebUrl(row.optionalText("licenseUrl"))),
            ),
        )
    }
}

private suspend fun readCredits(
    input: InputStream,
    root: String,
    knownIds: Set<String>,
): Map<String, Credit> = buildMap {
    JsonReader(input.bufferedReader(Charsets.UTF_8)).use { reader ->
        reader.beginArray()
        while (reader.hasNext()) {
            currentCoroutineContext().ensureActive()
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                continue
            }
            val fields = mutableMapOf<String, String>()
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                if (key in CREDIT_FIELDS && reader.peek() == JsonToken.STRING) {
                    fields[key] = reader.nextString().take(512)
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            val id = fields["id"] ?: continue
            if (id !in knownIds) continue
            val text = (fields["attribution"] ?: fields["credit"])?.takeIf(String::isNotBlank) ?: continue
            val credit = if (text == GYM_VISUAL_CREDIT) {
                Credit(text, GYM_VISUAL_SOURCE, GYM_VISUAL_LICENSE)
            } else {
                Credit(text, safeWebUrl(fields["sourceUrl"]), safeWebUrl(fields["licenseUrl"]))
            }
            for ((key, animation) in listOf("image" to false, "gif_url" to true)) {
                val path = fields[key]?.let { zipPath(root, it) } ?: continue
                val entry = exerciseMediaZipEntry(path)
                if (entry?.id == id && entry.root == root && entry.isAnimation == animation) put(path, credit)
            }
        }
        reader.endArray()
    }
}

private fun zipPath(root: String, path: String): String = if (root.isEmpty()) path else "$root/$path"

private fun JSONObject.optionalText(name: String): String? =
    (opt(name) as? String)?.trim()?.takeIf(String::isNotEmpty)

private fun safeWebUrl(url: String?): String? =
    url?.takeIf { Uri.parse(it).let { uri -> uri.scheme == "https" && !uri.host.isNullOrBlank() } }

private fun validMedia(file: File, animation: Boolean): Boolean {
    val validHeader = file.inputStream().buffered().use { input ->
        if (animation) {
            val bytes = ByteArray(6)
            val count = input.read(bytes)
            count == 6 && bytes.toString(Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")
        } else {
            input.read() == 0xff && input.read() == 0xd8 && input.read() == 0xff
        }
    }
    if (!validHeader) return false
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    return options.outWidth in 1..MAX_DIMENSION && options.outHeight in 1..MAX_DIMENSION
}

private suspend fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
    val buffer = ByteArray(16_384)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) return total
        total += count
        if (total > limit) throw MediaLimitException()
        output.write(buffer, 0, count)
    }
}

private class BoundedInputStream(input: InputStream, private var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int = super.read().also { if (it >= 0) consume(1) }

    override fun read(buffer: ByteArray, offset: Int, size: Int): Int =
        super.read(buffer, offset, size).also { if (it > 0) consume(it) }

    private fun consume(count: Int) {
        remaining -= count
        if (remaining < 0) throw MediaLimitException()
    }
}

private class MediaLimitException : IOException("素材 ZIP 超出导入限制，请缩小素材包后重试。")

private val ZIP_IMAGE_NAME = Regex("([0-9]{4})(?:-[A-Za-z0-9_-]+)?\\.(jpe?g|gif)", RegexOption.IGNORE_CASE)
private val PACK_NAME = Regex("pack-[a-f0-9-]{36}")
private val TEMP_ARCHIVE_NAME = Regex("archive--?[0-9]+\\.zip")
private val IMPORTED_PATH = Regex("pack-[a-f0-9-]{36}/[0-9]{4}\\.(jpg|gif)")
private val BUILTIN_PATH = Regex("(?:[A-Za-z0-9][A-Za-z0-9._-]*/)*[A-Za-z0-9][A-Za-z0-9._-]*")
private val CREDIT_FIELDS = setOf("id", "image", "gif_url", "attribution", "credit", "sourceUrl", "licenseUrl")
private const val GYM_VISUAL_CREDIT = "© Gym visual — https://gymvisual.com/"
private const val GYM_VISUAL_SOURCE = "https://gymvisual.com/"
private const val GYM_VISUAL_LICENSE = "https://gymvisual.com/content/3-terms-and-conditions-of-use"
private const val MAX_ARCHIVE_BYTES = 192L * 1024 * 1024
private const val MAX_EXTRACTED_BYTES = 192L * 1024 * 1024
private const val MAX_MEDIA_BYTES = 4L * 1024 * 1024
private const val MAX_METADATA_BYTES = 24L * 1024 * 1024
private const val MAX_ZIP_ENTRIES = 6_000
private const val MAX_DIMENSION = 1_024
