package com.neveloopp.mochat.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject

object Shaders {
    private val defaults = mapOf(
        "bevel" to 12f, "depth" to 26f, "falloff" to 2.5f, "dispersion" to 0.04f, "zoom" to 1f, "saturation" to 1.2f,
        "veil" to 0.1f, "highlight" to 0.6f, "rimFloor" to 0.11f, "rimWidth" to 1.2f, "rimVivid" to 0.58f,
        "lightX" to -0.6f, "lightY" to -0.8f, "tintAlpha" to 0.3f, "dimming" to 0.1f, "quality" to 1f,
    )

    val targets = listOf("screen", "home", "chat", "bubbleMine", "bubbleOther")

    private val declared = java.util.WeakHashMap<Any, Map<String, String>>()

    private fun uniforms(code: String) = Regex("""(layout\s*\(\s*color\s*\)\s*)?uniform\s+(\w+)\s+(\w+)\s*(\[)?""")
        .findAll(code.replace(Regex("""//.*|/\*[\s\S]*?\*/"""), " "))
        .filter { it.groupValues[4].isEmpty() }
        .associate { it.groupValues[3] to if (it.groupValues[1].isNotEmpty()) "color" else it.groupValues[2] }

    fun compile(code: String): Any? = if (Build.VERSION.SDK_INT >= 33) RuntimeShader(code).also { declared[it] = uniforms(code) } else null

    fun has(shader: Any, name: String) = declared[shader]?.containsKey(name) == true

    fun float(shader: Any, name: String, vararg values: Float) {
        val size = when (declared[shader]?.get(name)) { "float", "half" -> 1; "float2", "half2", "vec2" -> 2; "float3", "half3", "vec3" -> 3; "float4", "half4", "vec4" -> 4; else -> 0 }
        if (size == values.size && Build.VERSION.SDK_INT >= 33 && shader is RuntimeShader) shader.setFloatUniform(name, values)
    }

    fun color(shader: Any, name: String, argb: Int) {
        if (declared[shader]?.get(name) == "color" && Build.VERSION.SDK_INT >= 33 && shader is RuntimeShader) shader.setColorUniform(name, argb)
    }

    fun load(code: String, glass: JSONObject?, chrome: Color): Any? {
        if (Build.VERSION.SDK_INT < 33) return null
        val shader = compile(code) ?: return null
        val custom = glass?.optJSONObject("uniforms")
        val names = defaults.keys + custom?.keys()?.asSequence().orEmpty()
        names.forEach { name ->
            val value = custom?.optDouble(name, Double.NaN)?.takeUnless { it.isNaN() }?.toFloat() ?: defaults[name]
            if (value != null) float(shader, name, value)
        }
        color(shader, "chrome", chrome.toArgb())
        return shader
    }
}
