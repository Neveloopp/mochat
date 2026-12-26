package com.neveloopp.mochat.ui.screens

import androidx.compose.runtime.toMutableStateList
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.*
import org.json.JSONObject
import java.io.File

private fun toast(context: android.content.Context, text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
private fun hex(value: Long) = "#%06X".format(value and 0xFFFFFF)

private fun install(context: android.content.Context, key: String) {
    Ink.reload(context)
    Ink.use(Looks.indexOfFirst { it.folder?.name == key }.coerceAtLeast(0))
}

@Composable
fun ThemePicker() {
    val context = LocalContext.current
    var menu by remember { mutableStateOf<Look?>(null) }
    var editing by remember { mutableStateOf<Look?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { install(context, Themes.import(context, uri)) }
            .onSuccess { toast(context, "Tema instalado") }.onFailure { toast(context, it.message ?: "Zip no válido") }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val folder = menu?.folder
        if (uri != null && folder != null) runCatching { Themes.export(folder, context.contentResolver.openOutputStream(uri)!!) }
            .onFailure { toast(context, "No se pudo exportar") }
        menu = null
    }
    Group(title = "Tema") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Looks.forEachIndexed { i, look ->
                val chosen = Ink.selected == i
                val side by animateDpAsState(if (chosen) 50.dp else 40.dp, label = "look")
                Column(
                    Modifier.press3D(pressedScale = 0.9f).tap(onLongClick = { if (look.folder != null) menu = look }) { Ink.use(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(side).clip(CircleShape).background(Color(look.background))
                                .border(if (chosen) 3.dp else 1.dp, Color(look.accent), CircleShape)
                                .padding(10.dp).clip(CircleShape).background(Color(look.accent)),
                        )
                    }
                    Text(look.name, color = if (chosen) Ink.White else Ink.Soft, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Crear tema", Modifier.weight(1f)) { editing = Looks[Ink.selected.coerceIn(Looks.indices)] }
            PillButton("Importar zip", Modifier.weight(1f), primary = false) { importer.launch(arrayOf("application/zip", "application/octet-stream")) }
        }
        var shaders by remember { mutableStateOf(Ink.shadersOn()) }
        if (Ink.Problem.isNotEmpty()) Text(Ink.Problem, Modifier.padding(14.dp), color = Ink.Soft, style = MaterialTheme.typography.bodySmall)
        Entry("Shaders (Android 13 o superior)", trailing = { AppSwitch(shaders) { shaders = !shaders; Ink.setShaders(shaders) } })
    }
    menu?.let { look ->
        Sheet({ menu = null }) {
            Group(title = look.name) {
                Entry(if (Ink.isLayer(look.folder!!.name)) "Quitar capa" else "Activar como capa") { Ink.toggleLayer(look.folder!!.name); menu = null }
                Entry("Editar") { editing = look; menu = null }
                Entry("Exportar zip") { exporter.launch(look.folder!!.name + ".zip") }
                Entry("Eliminar") {
                    look.folder?.deleteRecursively()
                    Ink.reload(context)
                    Ink.use(0)
                    menu = null
                }
            }
        }
    }
    editing?.let { Studio(it) { editing = null } }
}

@Composable
private fun Studio(base: Look, onClose: () -> Unit) {
    val context = LocalContext.current
    val keys = listOf("background" to "Fondo", "surface" to "Paneles", "accent" to "Acento", "bubbleMine" to "Mi burbuja", "bubbleOther" to "Otra burbuja")
    val colors = remember { listOf(base.background, base.field, base.accent, base.mine ?: base.accent, base.other ?: base.focused).map { hex(it) }.toMutableStateList() }
    var slot by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(if (base.folder != null) base.name else "Mi tema") }
    var corner by remember { mutableFloatStateOf(base.corner.toFloat()) }
    var dim by remember { mutableFloatStateOf(base.dim) }
    var wallpaper by remember { mutableStateOf<android.net.Uri?>(null) }
    var font by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { wallpaper = it }
    var shader by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickShader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { shader = it }
    var target by remember { mutableIntStateOf(0) }
    val effects = remember { mutableStateMapOf<String, android.net.Uri>() }
    val pickEffect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) effects[Shaders.targets[target]] = it }
    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { font = it }
    fun value(i: Int) = runCatching { Color(android.graphics.Color.parseColor(colors[i])) }.getOrDefault(Color.Gray)
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(runCatching { android.graphics.Color.parseColor(colors[slot]) }.getOrDefault(0), it) }

    fun save() {
        val folder = base.folder?.takeIf { base.name == name.trim() } ?: File(Themes.root(context), Themes.id(name.trim()))
        folder.mkdirs()
        fun keep(uri: android.net.Uri?, old: File?, target: String): String? {
            val file = File(folder, target)
            if (uri != null) context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            else if (old != null && old != file) old.copyTo(file, overwrite = true)
            return target.takeIf { file.isFile }
        }
        val manifest = JSONObject().put("id", folder.name).put("name", name.trim()).put("version", "1.0")
            .put("colors", JSONObject().also { json -> keys.forEachIndexed { i, key -> json.put(key.first, colors[i]) } })
            .put("shapes", JSONObject().put("bubbleCorner", corner.toInt()))
        keep(wallpaper, base.wallpaper, "wallpaper.img.webp")?.let { manifest.put("background", JSONObject().put("image", it).put("dim", dim.toDouble())) }
        keep(font, base.font, "font.ttf")?.let { manifest.put("font", JSONObject().put("regular", it)) }
        keep(shader, base.shader, "glass.agsl")?.let {
            val glass = JSONObject(base.glass?.toString() ?: "{\"blur\": 7}").put("shader", it)
            if (android.os.Build.VERSION.SDK_INT >= 33) android.graphics.RuntimeShader(File(folder, it).readText())
            manifest.put("glass", glass)
        }
        val scripts = JSONObject()
        Shaders.targets.forEach { key ->
            keep(effects[key], base.shaders[key], "$key.agsl")?.let { Shaders.compile(File(folder, it).readText()); scripts.put(key, it) }
        }
        manifest.put("shaders", scripts)
        File(folder, "manifest.json").writeText(manifest.toString(2))
        install(context, folder.name)
    }

    Sheet(onClose) {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(value(0)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hola, así se ve", Modifier.clip(RoundedCornerShape(corner.dp)).background(value(4)).padding(12.dp), color = Ink.on(value(4)))
                Text("Me gusta", Modifier.align(Alignment.End).clip(RoundedCornerShape(corner.dp)).background(value(3)).padding(12.dp), color = Ink.on(value(3)))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(value(2)))
            }
            Field(name, { name = it.take(24) }, "Nombre del tema")
            Chips(keys.map { it.second }, slot, { slot = it })
            Field(colors[slot], { colors[slot] = it.take(7) }, "#RRGGBB")
            listOf(360f, 1f, 1f).forEachIndexed { i, max ->
                Slider(hsv[i], { next ->
                    val changed = hsv.copyOf().also { it[i] = next }
                    colors[slot] = hex(android.graphics.Color.HSVToColor(changed).toLong())
                }, valueRange = 0f..max)
            }
            Text("Esquinas de las burbujas", color = Ink.Soft)
            Slider(corner, { corner = it }, valueRange = 4f..30f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (wallpaper == null) "Fondo del chat" else "Fondo listo", Modifier.weight(1f), primary = false) { pickImage.launch(arrayOf("image/*")) }
                PillButton(if (font == null) "Fuente .ttf" else "Fuente lista", Modifier.weight(1f), primary = false) { pickFont.launch(arrayOf("*/*")) }
            }
            PillButton(if (shader == null) "Barra inferior .agsl" else "Shader elegido", Modifier.fillMaxWidth(), primary = false) { pickShader.launch(arrayOf("*/*")) }
            if (android.os.Build.VERSION.SDK_INT < 33) Text("Los shaders necesitan Android 13 o superior", color = Ink.Soft)
            Text("Shaders por zona", color = Ink.Soft)
            Chips(listOf("Toda la app", "Inicio", "Chat", "Mi burbuja", "Otra burbuja"), target, { target = it })
            PillButton(if (effects[Shaders.targets[target]] == null) "Elegir .agsl para esta zona" else "Elegido", Modifier.fillMaxWidth(), primary = false) { pickEffect.launch(arrayOf("*/*")) }
            Text("Oscurecer el fondo", color = Ink.Soft)
            Slider(dim, { dim = it }, valueRange = 0.15f..0.9f)
            PillButton("Guardar y aplicar", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
                runCatching { save() }.onSuccess { onClose() }.onFailure { toast(context, it.message?.take(300) ?: "No se pudo guardar el tema") }
            }
        }
    }
}
