package com.neveloopp.mochat.ui.theme

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object Themes {
    private val allowed = setOf("json", "png", "jpg", "jpeg", "webp", "ttf", "otf", "agsl")
    fun root(context: Context) = File(context.filesDir, "themes").apply { mkdirs() }
    fun id(name: String) = name.lowercase().map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").take(32).ifBlank { "tema" }

    fun installed(context: Context): List<Look> = root(context).listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name }.mapNotNull { runCatching { read(it) }.getOrNull() }

    private fun parse(text: String): Int? = runCatching { android.graphics.Color.parseColor(text) or (0xFF shl 24) }.getOrNull()
    private fun light(color: Int) = androidx.core.graphics.ColorUtils.calculateLuminance(color)
    private fun mix(a: Int, b: Int, amount: Float) = androidx.core.graphics.ColorUtils.blendARGB(a, b, amount)

    private fun dark(color: Int): Int {
        var result = color
        while (light(result) > 0.08) result = mix(result, android.graphics.Color.BLACK, 0.15f)
        return result
    }

    fun read(folder: File): Look {
        val manifest = JSONObject(File(folder, "manifest.json").readText())
        val colors = manifest.optJSONObject("colors") ?: JSONObject()
        fun color(key: String, fallback: Int) = parse(colors.optString(key)) ?: fallback
        fun file(path: String) = path.takeIf { it.isNotBlank() }?.let { File(folder, it) }
            ?.takeIf { it.isFile && it.canonicalPath.startsWith(folder.canonicalPath + "/") }
        val background = dark(color("background", 0xFF000000.toInt()))
        val surface = dark(color("surface", 0xFF141416.toInt()))
        var accent = color("accent", 0xFFE0E0E0.toInt())
        while (androidx.core.graphics.ColorUtils.calculateContrast(accent, background) < 4.5) accent = mix(accent, -1, 0.15f)
        fun long(value: Int) = value.toLong() and 0xFFFFFFFFL
        val white = -1
        val wallpaper = manifest.optJSONObject("background")
        val font = manifest.optJSONObject("font")
        return Look(
            manifest.optString("name").ifBlank { folder.name }.take(24), long(background), long(surface),
            long(mix(surface, white, 0.05f)), long(mix(surface, white, 0.11f)), long(mix(background, surface, 0.6f)), long(accent), 0xFF9A9AA2,
            folder = folder,
            colored = colors.length() > 0,
            mine = long(color("bubbleMine", accent)),
            other = long(color("bubbleOther", mix(surface, white, 0.05f))),
            corner = (manifest.optJSONObject("shapes")?.optInt("bubbleCorner", 22) ?: 22).coerceIn(4, 30),
            wallpaper = file(wallpaper?.optString("image").orEmpty()),
            dim = (wallpaper?.optDouble("dim", 0.35) ?: 0.35).toFloat().coerceIn(0.15f, 0.9f),
            font = file(font?.optString("regular").orEmpty()),
            shaders = Shaders.targets.mapNotNull { key ->
                file(manifest.optJSONObject("shaders")?.optString(key).orEmpty())?.takeIf { it.length() < 65536 }?.let { key to it }
            }.toMap(),
            glass = manifest.optJSONObject("glass"),
            shader = file(manifest.optJSONObject("glass")?.optString("shader").orEmpty())?.takeIf { it.length() < 65536 },
        )
    }

    fun import(context: Context, uri: Uri): String {
        val temp = File(root(context), ".import").apply { deleteRecursively(); mkdirs() }
        try {
            var total = 0L
            var count = 0
            ZipInputStream(context.contentResolver.openInputStream(uri)!!).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(++count <= 200) { "Demasiados archivos" }
                    val file = File(temp, entry.name)
                    if (entry.isDirectory || file.extension.lowercase() !in allowed || "__MACOSX" in entry.name) continue
                    require(file.canonicalPath.startsWith(temp.canonicalPath + "/")) { "Ruta no permitida" }
                    file.parentFile?.mkdirs()
                    file.outputStream().use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= 24L * 1024 * 1024) { "El tema pesa más de 24 MB" }
                            out.write(buffer, 0, read)
                        }
                    }
                }
            }
            val base = temp.walk().maxDepth(2).firstOrNull { it.name == "manifest.json" }?.parentFile ?: error("Falta manifest.json")
            val manifest = JSONObject(File(base, "manifest.json").readText())
            val target = File(root(context), id(manifest.optString("id").ifBlank { manifest.optString("name") }))
            read(base)
            target.deleteRecursively()
            require(base.renameTo(target)) { "No se pudo instalar" }
            return target.name
        } finally { temp.deleteRecursively() }
    }

    fun export(folder: File, out: OutputStream) = ZipOutputStream(out).use { zip ->
        folder.walk().filter { it.isFile }.forEach { file ->
            zip.putNextEntry(ZipEntry(file.relativeTo(folder).path))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}
