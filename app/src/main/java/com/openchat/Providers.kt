package com.openchat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * logo: nombre de un drawable opcional (res/drawable/logo_*.png o .xml).
 * Si no existe, se muestra la inicial.
 */
private class Provider(
    val name: String,
    val initial: String,
    val logo: String,
    val kind: ApiKind,
    val url: String
) {
    val id = "preset_$logo"
}

private val providers = listOf(
    Provider("Anthropic Claude", "A", "logo_anthropic", ApiKind.Anthropic, "https://api.anthropic.com/v1"),
    Provider("Google Gemini", "G", "logo_gemini", ApiKind.OpenAi, "https://generativelanguage.googleapis.com/v1beta/openai"),
    Provider("OpenAI ChatGPT", "O", "logo_openai", ApiKind.OpenAi, "https://api.openai.com/v1"),
    Provider("DeepSeek Chat", "D", "logo_deepseek", ApiKind.OpenAi, "https://api.deepseek.com/v1")
)

internal enum class ApiKind(val title: String, val path: String) {
    OpenAi("Compatible con OpenAI", "/chat/completions"),
    Anthropic("Compatible con Anthropic", "/messages"),
    Responses("OpenAI Responses", "/responses")
}

internal data class Model(
    val id: String,
    val alias: String = "",
    val images: Boolean = false,
    val videos: Boolean = false,
    val files: Boolean = false,
    val tools: Boolean = false
)

internal data class ModelChoice(
    val label: String, val provider: String, val model: Model, val providerId: String = ""
)

/**
 * Modelos precargados de cada proveedor predefinido: al guardar la clave API
 * del proveedor, estos modelos quedan registrados en la DB y listos para
 * chatear sin descubrirlos. El alias es el nombre visible; el id es el que
 * se envía a la API (editable desde el detalle del proveedor). Las URLs y el
 * tipo de los presets no cambian.
 */
private val presetModels: Map<String, List<Model>> = mapOf(
    // Google Gemini (endpoint compatible con OpenAI)
    "preset_logo_gemini" to listOf(
        Model(id = "gemini-3.8-flash", alias = "Gemini 3.8 Flash", images = true, videos = true, files = true, tools = true),
        Model(id = "gemini-4-hydrogen", alias = "Gemini 4 Hydrogen", images = true, videos = true, files = true, tools = true),
        Model(id = "gemini-4-helium", alias = "Gemini 4 Helium", images = true, videos = true, files = true, tools = true)
    ),
    // DeepSeek
    "preset_logo_deepseek" to listOf(
        Model(id = "deepseek-v4.1-flash-1017", alias = "DeepSeek V4.1 Flash 1017", tools = true),
        Model(id = "deepseek-v4.1-flash-1214", alias = "DeepSeek V4.1 Flash 1214", tools = true),
        Model(id = "deepseek-v4-pro", alias = "DeepSeek V4 Pro", tools = true)
    ),
    // OpenAI
    "preset_logo_openai" to listOf(
        Model(id = "gpt-6-luna", alias = "GPT 6 Luna", images = true, files = true, tools = true),
        Model(id = "gpt-6.1-terra", alias = "GPT 6.1 Terra", images = true, files = true, tools = true),
        Model(id = "gpt-6.2-sol", alias = "GPT 6.2 Sol", images = true, files = true, tools = true),
        Model(id = "gpt-6.2-astra", alias = "GPT 6.2 Astra", images = true, files = true, tools = true),
        Model(id = "gpt-6.3-astra", alias = "GPT 6.3 Astra", images = true, files = true, tools = true)
    ),
    // Anthropic Claude
    "preset_logo_anthropic" to listOf(
        Model(id = "claude-opus-5", alias = "Opus 5", images = true, files = true, tools = true),
        Model(id = "claude-opus-5-5", alias = "Opus 5.5", images = true, files = true, tools = true),
        Model(id = "claude-opus-5-6", alias = "Opus 5.6", images = true, files = true, tools = true),
        Model(id = "claude-sonnet-5-5", alias = "Sonnet 5.5", images = true, files = true, tools = true),
        Model(id = "claude-sonnet-5-6", alias = "Sonnet 5.6", images = true, files = true, tools = true),
        Model(id = "claude-haiku-5-5", alias = "Haiku 5.5", images = true, files = true, tools = true)
    )
)

/** Añade los modelos precargados que falten a un proveedor predefinido. */
private fun withPresetDefaults(p: Custom): Custom {
    val defaults = presetModels[p.id] ?: return p
    val known = p.models.map { it.id }.toSet()
    return p.copy(models = p.models + defaults.filter { it.id !in known })
}

/**
 * Una sola vez: los proveedores predefinidos ya configurados antes de esta
 * versión reciben sus modelos precargados. Después no se fuerza nada más
 * (los modelos se pueden quitar o editar con normalidad).
 */
private fun seedPresetModelsOnce(context: Context, list: List<Custom>): List<Custom> {
    val prefs = context.getSharedPreferences("providers", Context.MODE_PRIVATE)
    if (prefs.getBoolean("preset_models_seeded_v1", false)) return list
    val seeded = list.map { withPresetDefaults(it) }
    if (seeded != list) storeCustom(context, seeded)
    prefs.edit().putBoolean("preset_models_seeded_v1", true).apply()
    return seeded
}

/** Modelos que el usuario agregó a sus proveedores, para el selector del chat. */
internal fun addedModels(context: Context): List<ModelChoice> {
    val all = loadCustom(context).flatMap { p -> p.models.map { p to it } }
    val names = all.map { it.second.alias.ifBlank { it.second.id } }
    return all.mapIndexed { i, (p, m) ->
        val name = names[i]
        val label = if (names.count { it == name } > 1) "$name (${p.name})" else name
        ModelChoice(label, p.name, m, p.id)
    }
}

internal data class Custom(
    val id: String,
    val kind: ApiKind,
    val name: String = "",
    val baseUrl: String = "",
    val path: String = kind.path,
    val key: String = "",
    val model: String = "",
    val models: List<Model> = emptyList()
)

/** Cifra la clave API con una llave AES del Android Keystore. */
internal object Vault {
    private const val ALIAS = "openchat_api_keys"

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun seal(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun open(data: String): String = runCatching {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrDefault("")
}

/** Proveedores y modelos guardados en openchat.db (clave cifrada con Vault). */
internal fun loadCustom(context: Context): List<Custom> {
    val fromDb = runCatching { OpenChatDb.get(context).listProviders() }.getOrDefault(emptyList())
    if (fromDb.isNotEmpty()) return seedPresetModelsOnce(context, fromDb)

    // Migración única: lo que hubiera en el antiguo SharedPreferences pasa a la DB.
    val legacy = runCatching {
        val prefs = context.getSharedPreferences("providers", Context.MODE_PRIVATE)
        val array = JSONArray(prefs.getString("list", "[]"))
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Custom(
                id = o.getString("id"),
                kind = ApiKind.valueOf(o.getString("kind")),
                name = o.getString("name"),
                baseUrl = o.getString("baseUrl"),
                path = o.getString("path"),
                key = Vault.open(o.getString("key")),
                model = o.optString("model"),
                models = o.optJSONArray("models")?.let { m ->
                    List(m.length()) { j ->
                        val x = m.getJSONObject(j)
                        Model(
                            x.getString("id"), x.optString("alias"), x.optBoolean("images"),
                            x.optBoolean("videos"), x.optBoolean("files"), x.optBoolean("tools")
                        )
                    }
                }.orEmpty()
            )
        }
    }.getOrDefault(emptyList())
    if (legacy.isNotEmpty()) {
        storeCustom(context, legacy)
        context.getSharedPreferences("providers", Context.MODE_PRIVATE)
            .edit().remove("list").apply()
    }
    return seedPresetModelsOnce(context, legacy)
}

private fun storeCustom(context: Context, list: List<Custom>) {
    OpenChatDb.get(context).replaceProviders(list)
}

/** Con modelo hace una petición real a la ruta elegida; sin modelo consulta /models. */
private fun testConnection(p: Custom): String = try {
    val real = p.model.isNotBlank()
    val url = p.baseUrl.trim().trimEnd('/') + if (real) p.path.trim() else "/models"
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = false
        if (p.kind == ApiKind.Anthropic) {
            connection.setRequestProperty("x-api-key", p.key.trim())
            connection.setRequestProperty("anthropic-version", "2023-06-01")
        } else {
            connection.setRequestProperty("Authorization", "Bearer " + p.key.trim())
        }
        if (real) {
            val body = JSONObject().put("model", p.model.trim())
            val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "Hola"))
            when (p.kind) {
                ApiKind.OpenAi -> body.put("messages", messages)
                ApiKind.Anthropic -> body.put("messages", messages).put("max_tokens", 16)
                ApiKind.Responses -> body.put("input", "Hola")
            }
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = connection.responseCode
        if (code in 200..299) {
            "Conexión correcta (HTTP $code)"
        } else {
            val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            "Error HTTP $code: " + detail.take(300)
        }
    } finally {
        connection.disconnect()
    }
} catch (e: Exception) {
    "No se pudo conectar: " + (e.message ?: e.javaClass.simpleName)
}

/** Mensaje del historial que se envía a la API; [images] son JPEG en base64. */
internal data class ChatPayloadMessage(
    val role: String, val text: String, val images: List<String> = emptyList()
)

private fun contentToText(node: Any?): String = when (node) {
    is String -> node
    is JSONArray -> (0 until node.length()).joinToString("") { i ->
        val part = node.optJSONObject(i)
        part?.optString("text")?.ifBlank { part.optString("content") }.orEmpty()
    }
    is JSONObject -> node.optString("text").ifBlank { node.optString("content") }
    else -> ""
}

/** Conexión POST al endpoint del proveedor, con su autenticación según el tipo. */
private fun openChatConnection(p: Custom, url: URL): HttpURLConnection {
    val connection = url.openConnection() as HttpURLConnection
    connection.connectTimeout = 15000
    connection.readTimeout = 120000
    connection.instanceFollowRedirects = false
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json")
    if (p.kind == ApiKind.Anthropic) {
        connection.setRequestProperty("x-api-key", p.key.trim())
        connection.setRequestProperty("anthropic-version", "2023-06-01")
    } else {
        connection.setRequestProperty("Authorization", "Bearer " + p.key.trim())
    }
    return connection
}

/**
 * Cuerpo de la petición según el tipo de API. El historial solo lleva el
 * texto final visible de cada turno (nunca el pensamiento del modelo),
 * así el contexto reenviado no gasta tokens de razonamiento.
 */
/** Bajo/Medio/Alto del selector -> valor de esfuerzo de las APIs. */
private fun effortValue(effort: String): String = when (effort) {
    "Bajo" -> "low"
    "Alto" -> "high"
    else -> "medium"
}

private fun isDeepSeek(p: Custom, modelId: String): Boolean =
    (p.baseUrl + " " + p.name + " " + modelId).lowercase().contains("deepseek")

private fun isQwen(p: Custom, modelId: String): Boolean {
    val haystack = (p.baseUrl + " " + p.name + " " + modelId).lowercase()
    return haystack.contains("qwen") || haystack.contains("dashscope") || haystack.contains("qwq")
}

/** Solo se envian parametros de razonamiento a modelos que los admiten. */
private fun isReasoningModel(modelId: String): Boolean {
    val m = modelId.lowercase()
    return listOf(
        "deepseek", "qwen", "qwq", "gpt-5", "gpt-6", "o1-", "o3-", "o4-",
        "gemini", "grok", "reasoner", "thinking", "glm-", "kimi"
    ).any { m.contains(it) }
}

private fun isAdaptiveClaude(modelId: String): Boolean {
    val m = modelId.lowercase()
    return m.contains("claude") && listOf(
        "opus-5", "sonnet-5", "haiku-5", "opus-4-6", "opus-4-7", "opus-4-8", "sonnet-4-6"
    ).any { m.contains(it) }
}

/** Google/Gemini/Gemma: por URL del endpoint o por el nombre del proveedor. */
internal fun isGoogleProvider(p: Custom): Boolean {
    val haystack = (p.baseUrl + " " + p.name).lowercase()
    return haystack.contains("google") || haystack.contains("gemini") ||
        haystack.contains("gemma") || haystack.contains("generativelanguage")
}

private fun buildChatBody(
    p: Custom, modelId: String, history: List<ChatPayloadMessage>, stream: Boolean,
    safetyOff: Boolean = false, effort: String = "Medio"
): JSONObject {
    val body = JSONObject().put("model", modelId.trim())
    if (stream) body.put("stream", true)
    when (p.kind) {
        ApiKind.Anthropic -> {
            body.put("max_tokens", 2048)
            body.put("messages", JSONArray().apply {
                history.filter { it.role == "user" || it.role == "assistant" }.forEach { msg ->
                    val content: Any = if (msg.images.isEmpty()) {
                        msg.text
                    } else {
                        JSONArray().apply {
                            msg.images.forEach { img ->
                                put(JSONObject()
                                    .put("type", "image")
                                    .put("source", JSONObject()
                                        .put("type", "base64")
                                        .put("media_type", "image/jpeg")
                                        .put("data", img)))
                            }
                            if (msg.text.isNotBlank()) put(JSONObject().put("type", "text").put("text", msg.text))
                        }
                    }
                    put(JSONObject().put("role", msg.role).put("content", content))
                }
            })
        }
        ApiKind.Responses -> {
            body.put("input", JSONArray().apply {
                history.forEach { msg ->
                    val content = JSONArray().apply {
                        if (msg.text.isNotBlank()) put(JSONObject().put("type", "input_text").put("text", msg.text))
                        msg.images.forEach { img ->
                            put(JSONObject()
                                .put("type", "input_image")
                                .put("image_url", "data:image/jpeg;base64,$img"))
                        }
                    }
                    put(JSONObject().put("role", msg.role).put("content", content))
                }
            })
        }
        ApiKind.OpenAi -> {
            body.put("messages", JSONArray().apply {
                history.forEach { msg ->
                    val content: Any = if (msg.images.isEmpty()) {
                        msg.text
                    } else {
                        JSONArray().apply {
                            if (msg.text.isNotBlank()) put(JSONObject().put("type", "text").put("text", msg.text))
                            msg.images.forEach { img ->
                                put(JSONObject()
                                    .put("type", "image_url")
                                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$img")))
                            }
                        }
                    }
                    put(JSONObject().put("role", msg.role).put("content", content))
                }
            })
        }
    }
    // Razonamiento segun el selector (OFF/Bajo/Medio/Alto), solo donde el
    // proveedor/modelo lo admite. En streaming ademas pedimos ver el
    // pensamiento cuando viene apagado por defecto (resumen en Responses;
    // thought summaries en Gemini, mas abajo).
    val mappedEffort = effortValue(effort)
    if (p.kind == ApiKind.Responses) {
        val reasoning = JSONObject()
        if (effort == "OFF") {
            val m = modelId.lowercase()
            if (m.contains("gpt-5") || m.contains("gpt-6")) reasoning.put("effort", "none")
        } else {
            reasoning.put("effort", mappedEffort)
            if (stream) reasoning.put("summary", "auto")
        }
        if (reasoning.length() > 0) body.put("reasoning", reasoning)
    }
    if (p.kind == ApiKind.Anthropic && effort != "OFF" && isAdaptiveClaude(modelId)) {
        body.put("thinking", JSONObject().put("type", "adaptive"))
        body.put("output_config", JSONObject().put("effort", mappedEffort))
    }
    if (p.kind == ApiKind.OpenAi) {
        val m = modelId.lowercase()
        when {
            isDeepSeek(p, modelId) -> {
                // DeepSeek: thinking enabled/disabled + reasoning_effort.
                body.put("thinking", JSONObject().put(
                    "type", if (effort == "OFF") "disabled" else "enabled"
                ))
                if (effort != "OFF") body.put("reasoning_effort", mappedEffort)
            }
            isQwen(p, modelId) -> {
                // Qwen (DashScope compatible): enable_thinking on/off.
                body.put("enable_thinking", effort != "OFF")
                if (effort != "OFF") body.put("reasoning_effort", mappedEffort)
            }
            isGoogleProvider(p) -> {
                if (effort == "OFF") {
                    // Apagado total solo en 2.5/Helium; en Gemini 3/4 no existe.
                    if (m.contains("helium") || m.contains("2.5")) {
                        body.put("reasoning_effort", "minimal")
                    }
                } else {
                    body.put("reasoning_effort", mappedEffort)
                }
            }
            isReasoningModel(modelId) -> {
                if (effort == "OFF") {
                    if (m.contains("gpt-5") || m.contains("gpt-6")) {
                        body.put("reasoning_effort", "none")
                    }
                } else {
                    body.put("reasoning_effort", mappedEffort)
                }
            }
        }
    }
    if (p.kind == ApiKind.OpenAi && isGoogleProvider(p)) {
        val google = JSONObject()
        if (stream) {
            google.put("thinking_config", JSONObject().put("include_thoughts", true))
        }
        if (safetyOff) {
            // Safety Settings en OFF: sin bloqueos (BLOCK_NONE en todas las categorias).
            google.put("safety_settings", JSONArray().apply {
                listOf(
                    "HARM_CATEGORY_HARASSMENT",
                    "HARM_CATEGORY_HATE_SPEECH",
                    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                    "HARM_CATEGORY_DANGEROUS_CONTENT"
                ).forEach { category ->
                    put(JSONObject()
                        .put("category", category)
                        .put("threshold", "BLOCK_NONE"))
                }
            })
        }
        if (google.length() > 0) {
            body.put("extra_body", JSONObject().put("google", google))
        }
    }
    return body
}

/**
 * Llamada real de chat contra el proveedor. Sin streaming: devuelve el texto
 * completo de la respuesta o lanza una excepción con el detalle del error.
 * El nivel de razonamiento del selector se aplica en buildChatBody.
 */
internal fun chatCompletion(
    p: Custom, modelId: String, history: List<ChatPayloadMessage>, effort: String = "Medio"
): String {
    val url = URL(p.baseUrl.trim().trimEnd('/') + p.path.trim())
    val connection = openChatConnection(p, url)
    try {
        val body = buildChatBody(p, modelId, history, stream = false, effort = effort)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = connection.responseCode
        if (code !in 200..299) {
            val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("HTTP $code: " + detail.take(500))
        }
        val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val text = when (p.kind) {
            ApiKind.Anthropic -> contentToText(root.optJSONArray("content"))
            ApiKind.Responses -> root.optString("output_text").ifBlank {
                val output = root.optJSONArray("output")
                if (output == null) "" else (0 until output.length()).joinToString("") { i ->
                    contentToText(output.optJSONObject(i)?.optJSONArray("content"))
                }
            }
            ApiKind.OpenAi -> contentToText(
                root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")
            )
        }
        if (text.isBlank()) throw IllegalStateException("Respuesta vacía del proveedor")
        return text.trim()
    } finally {
        connection.disconnect()
    }
}

/** Fragmento emitido durante el streaming: pensamiento del modelo o respuesta final. */
internal sealed interface StreamChunk {
    data class Thinking(val text: String) : StreamChunk
    data class Text(val text: String) : StreamChunk
}

/**
 * Interpreta un evento SSE (`data: {...}`) según el tipo de API:
 * - OpenAI/DeepSeek/Gemini (compatible): `delta.reasoning_content` (DeepSeek y
 *   resúmenes de pensamiento de Gemini), `delta.reasoning` (otros compatibles
 *   tipo OpenRouter) y `delta.thinking`; el texto va en `delta.content`. En
 *   Gemini/Vertex algunos chunks marcan el pensamiento con
 *   `delta.extra_content.google.thought=true` aunque venga como content.
 * - Anthropic: `content_block_delta` con `thinking_delta` / `text_delta`
 *   (`signature_delta` se ignora: no es texto legible).
 * - Responses: `response.output_text.delta` para la respuesta y
 *   `response.reasoning_summary_text.delta` / `response.reasoning_text.delta`
 *   para el razonamiento (los ítems reasoning cifrados nunca se muestran).
 */
private fun parseStreamChunks(kind: ApiKind, data: String): List<StreamChunk> {
    val root = runCatching { JSONObject(data) }.getOrNull() ?: return emptyList()
    val out = mutableListOf<StreamChunk>()
    when (kind) {
        ApiKind.Anthropic -> {
            when (root.optString("type")) {
                "error" -> throw IllegalStateException(
                    root.optJSONObject("error")?.optString("message")?.ifBlank { null }
                        ?: "Error de streaming de Anthropic"
                )
                "content_block_delta" -> {
                    val delta = root.optJSONObject("delta") ?: return emptyList()
                    when (delta.optString("type")) {
                        "thinking_delta" -> delta.optString("thinking")
                            .takeIf { it.isNotEmpty() }?.let { out += StreamChunk.Thinking(it) }
                        "text_delta" -> delta.optString("text")
                            .takeIf { it.isNotEmpty() }?.let { out += StreamChunk.Text(it) }
                    }
                }
            }
        }
        ApiKind.Responses -> {
            fun deltaText(): String = root.optString("delta")
            when (root.optString("type")) {
                "response.output_text.delta" -> deltaText()
                    .takeIf { it.isNotEmpty() }?.let { out += StreamChunk.Text(it) }
                "response.reasoning_summary_text.delta",
                "response.reasoning_text.delta" -> deltaText()
                    .takeIf { it.isNotEmpty() }?.let { out += StreamChunk.Thinking(it) }
                "response.error", "error" -> throw IllegalStateException(
                    root.optJSONObject("error")?.optString("message")?.ifBlank { null }
                        ?: "Error de streaming (Responses)"
                )
            }
        }
        ApiKind.OpenAi -> {
            val delta = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                ?: return emptyList()
            // Cada proveedor lo llama distinto: reasoning_content (DeepSeek,
            // Gemini, Qwen, xAI), reasoning (OpenRouter, Groq), thinking,
            // thought, thinking_content... Se aceptan todas las etiquetas.
            val seen = mutableSetOf<String>()
            fun addThinking(text: String) {
                if (text.isNotEmpty() && seen.add(text)) out += StreamChunk.Thinking(text)
            }
            listOf("reasoning_content", "reasoning", "thinking", "thought", "thinking_content", "reasoning_text")
                .forEach { key -> delta.optString(key).let { addThinking(it) } }
            // OpenRouter: reasoning_details[] solo si no vino ya el texto plano.
            if (out.isEmpty()) {
                val details = delta.optJSONArray("reasoning_details")
                if (details != null) {
                    for (i in 0 until details.length()) {
                        val part = details.optJSONObject(i) ?: continue
                        addThinking(part.optString("text"))
                    }
                }
            }
            val isThought = delta.optJSONObject("extra_content")
                ?.optJSONObject("google")?.optBoolean("thought") == true
            when (val node = delta.opt("content")) {
                is String -> if (node.isNotEmpty()) {
                    out += if (isThought) StreamChunk.Thinking(node) else StreamChunk.Text(node)
                }
                is JSONArray -> {
                    // Partes tipadas (p. ej. Mistral): thinking[] y text[] mezclados.
                    for (i in 0 until node.length()) {
                        val part = node.optJSONObject(i) ?: continue
                        when (part.optString("type")) {
                            "thinking" -> {
                                part.optString("thinking").let { addThinking(it) }
                                val nested = part.optJSONArray("thinking")
                                if (nested != null) {
                                    for (j in 0 until nested.length()) {
                                        val inner = nested.optJSONObject(j)
                                        addThinking(inner?.optString("text").orEmpty())
                                    }
                                }
                                if (part.optString("thinking").isEmpty() && nested == null) {
                                    addThinking(part.optString("text"))
                                }
                            }
                            else -> {
                                val text = contentToText(part)
                                if (text.isNotEmpty()) {
                                    out += if (isThought) StreamChunk.Thinking(text)
                                    else StreamChunk.Text(text)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    return out
}

/**
 * Streaming real por tokens (SSE) contra el proveedor. Emite los fragmentos
 * de pensamiento y de respuesta tal como llegan; la respuesta completa se
 * reconstruye en el llamador y es lo único que entra luego en el historial.
 */
internal fun streamChatCompletion(
    p: Custom, modelId: String, history: List<ChatPayloadMessage>,
    safetyOff: Boolean = false, effort: String = "Medio"
): Flow<StreamChunk> = callbackFlow {
    val url = URL(p.baseUrl.trim().trimEnd('/') + p.path.trim())
    val connection = openChatConnection(p, url)
    launch(Dispatchers.IO) {
        try {
            val body = buildChatBody(
                p, modelId, history, stream = true, safetyOff = safetyOff, effort = effort
            )
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("HTTP $code: " + detail.take(500))
            }
            connection.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (!line.startsWith("data:")) return@forEach
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") return@forEach
                    parseStreamChunks(p.kind, data).forEach { trySend(it) }
                }
            }
            close()
        } catch (e: Exception) {
            close(e)
        } finally {
            connection.disconnect()
        }
    }
    awaitClose { connection.disconnect() }
}

@Composable
fun ProvidersScreen() {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(loadCustom(context)) }
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Custom?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val form = editing
    val detail = saved.find { it.id == viewing }

    BackHandler(enabled = choosing || form != null || detail != null) {
        when {
            form != null -> editing = null
            detail != null -> viewing = null
            else -> choosing = false
        }
    }

    fun store(item: Custom) {
        saved = if (saved.any { it.id == item.id }) {
            saved.map { if (it.id == item.id) item else it }
        } else {
            saved + item
        }
        storeCustom(context, saved)
    }

    when {
        form != null -> ProviderForm(form) { result ->
            // Proveedor nuevo: precargar sus modelos si es uno predefinido.
            // Al editar uno ya guardado se respeta su lista tal cual.
            val toStore = if (saved.any { it.id == result.id }) result else withPresetDefaults(result)
            store(toStore)
            editing = null
            choosing = false
            viewing = result.id
        }

        detail != null -> ProviderDetail(
            detail,
            onChange = { store(it) },
            onEdit = { editing = detail },
            onDelete = {
                saved = saved.filterNot { it.id == detail.id }
                storeCustom(context, saved)
                viewing = null
            }
        )

        choosing -> Card {
            SelectorLabel("¿Con qué API es compatible?")
            ApiKind.entries.forEach { kind ->
                ProviderRow(
                    kind.title,
                    onClick = { editing = Custom(UUID.randomUUID().toString(), kind) },
                    subtitle = kind.path
                ) {
                    Text(kind.title.first().toString())
                }
            }
        }

        else -> Card {
            SelectorLabel("Proveedores")
            providers.forEach { provider ->
                val configured = saved.any { it.id == provider.id }
                ProviderRow(
                    provider.name,
                    onClick = {
                        if (configured) {
                            viewing = provider.id
                        } else {
                            editing = Custom(provider.id, provider.kind, provider.name, provider.url)
                        }
                    },
                    subtitle = provider.kind.title,
                    trailing = {
                        if (configured) Icon(
                            Icons.Filled.Check, contentDescription = "Configurado",
                            tint = MaterialTheme.colorScheme.primary
                        ) else Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) { ProviderBadge(provider) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            ProviderRow(
                "Agregar proveedor",
                onClick = { choosing = true },
                subtitle = "OpenAI, Anthropic o Responses"
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
            }
            val own = saved.filterNot { it.id.startsWith("preset_") }
            if (own.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                SelectorLabel("Tus proveedores")
                own.forEach { item ->
                    ProviderRow(
                        item.name,
                        onClick = { viewing = item.id },
                        subtitle = "${item.kind.title} · ${item.models.size} modelos"
                    ) {
                        Text(item.name.take(1).uppercase())
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderDetail(
    p: Custom, onChange: (Custom) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    val context = LocalContext.current
    var discovering by remember { mutableStateOf(false) }
    var modelForm by remember { mutableStateOf<Model?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        // Cabecera tipo selector: circulo + titulo 15sp + subtitulo 12sp
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
            ) {
                Text(p.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, fontSize = 15.sp)
                Text(
                    "${p.kind.title} · ${p.baseUrl}",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        SelectorLabel("Clave API")
        Panel {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Clave guardada", fontSize = 15.sp)
                    Text(
                        "••••••••••••" + if (p.key.length > 8) " " + p.key.takeLast(4) else "",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    val clip = ClipData.newPlainText("Clave API", p.key)
                    clip.description.extras = PersistableBundle().apply {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    Toast.makeText(context, "Clave copiada", Toast.LENGTH_SHORT).show()
                }) { Text("Copiar") }
            }
        }
        Spacer(Modifier.height(16.dp))
        SelectorLabel("Modelos")
        Panel {
            DetailActionRow(
                title = "Descubrir modelos", subtitle = "Desde la API del proveedor",
                icon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                onClick = { discovering = true }
            )
            DetailActionRow(
                title = "Añadir modelo", subtitle = "Escribe el ID y sus capacidades",
                icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp)) },
                onClick = { modelForm = Model("") }
            )
            if (p.models.isEmpty()) {
                Text(
                    "Sin modelos todavía",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            p.models.forEach { m ->
                val caps = listOf(
                    if (m.images) "Imágenes" else null,
                    if (m.videos) "Videos" else null,
                    if (m.files) "Archivos" else null,
                    if (m.tools) "Tools" else null
                ).filterNotNull().joinToString(" · ").ifBlank { "Sin capacidades" }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { modelForm = m }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.alias.ifBlank { m.id }, fontSize = 15.sp)
                        Text(
                            if (m.alias.isNotBlank()) "${m.id} · $caps" else caps,
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        onChange(p.copy(models = p.models.filterNot { it.id == m.id }))
                    }) { Text("Quitar") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onEdit) { Text("Editar configuración") }
        TextButton(onClick = { confirmDelete = true }) {
            Text("Eliminar proveedor", color = MaterialTheme.colorScheme.error)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
            },
            title = { Text("Eliminar proveedor") },
            text = { Text("Se borrara ${p.name} con su clave y sus modelos guardados.") }
        )
    }

    if (discovering) {
        DiscoverDialog(p, onAdd = { onChange(p.copy(models = p.models + Model(it))) }) { discovering = false }
    }
    modelForm?.let { original ->
        ModelDialog(original, onDismiss = { modelForm = null }) { m ->
            onChange(p.copy(models = p.models.filterNot { it.id == original.id || it.id == m.id } + m))
            modelForm = null
        }
    }
}

/** Etiqueta de sección estilo selector: 12sp en onSurfaceVariant. */
@Composable
private fun SelectorLabel(text: String) {
    Text(
        text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp)
    )
}

/** Superficie tipo MenuCard del selector de modelos: 26dp, borde 1dp, sombra 12dp. */
@Composable
private fun SelectorSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
        shadowElevation = 12.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(8.dp), content = content)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    SelectorSurface(content = content)
}

/** Fila con icono en circulo, titulo 15sp y subtitulo 12sp, como MenuRow. */
@Composable
private fun DetailActionRow(
    title: String, subtitle: String,
    icon: @Composable () -> Unit, onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(38.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
        ) {
            icon()
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Devuelve los ID de modelos del proveedor, o lanza una excepción con el motivo. */
private fun fetchModels(p: Custom): List<String> {
    val query = if (p.kind == ApiKind.Anthropic) "?limit=1000" else ""
    val connection = URL(p.baseUrl.trimEnd('/') + "/models" + query).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = false
        if (p.kind == ApiKind.Anthropic) {
            connection.setRequestProperty("x-api-key", p.key)
            connection.setRequestProperty("anthropic-version", "2023-06-01")
        } else {
            connection.setRequestProperty("Authorization", "Bearer " + p.key)
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("HTTP $code: " + detail.take(300))
        }
        val data = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getJSONArray("data")
        return List(data.length()) { data.getJSONObject(it).getString("id") }.sorted()
    } finally {
        connection.disconnect()
    }
}

@Composable
private fun DiscoverDialog(p: Custom, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var result by remember { mutableStateOf<Result<List<String>>?>(null) }
    var search by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { result = withContext(Dispatchers.IO) { runCatching { fetchModels(p) } } }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        title = { Text("Modelos disponibles") },
        text = {
            Column {
                Field("Buscar por ID", search) { search = it }
                val current = result
                if (current == null) {
                    CircularProgressIndicator(Modifier.padding(16.dp))
                } else {
                    current.exceptionOrNull()?.let { Text("No se pudo obtener la lista: ${it.message}") }
                    val shown = current.getOrNull().orEmpty().filter { it.contains(search.trim(), true) }
                    if (current.isSuccess && shown.isEmpty()) Text("Sin resultados")
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(shown) { id ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(id, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                val added = p.models.any { it.id == id }
                                IconButton(onClick = { onAdd(id) }, enabled = !added) {
                                    Icon(if (added) Icons.Filled.Check else Icons.Filled.Add, contentDescription = "Agregar")
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun ModelDialog(initial: Model, onDismiss: () -> Unit, onSave: (Model) -> Unit) {
    var m by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = m.id.isNotBlank(),
                onClick = { onSave(m.copy(id = m.id.trim(), alias = m.alias.trim())) }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        title = { Text(if (initial.id.isEmpty()) "Añadir modelo" else "Editar modelo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("ID del modelo", m.id) { m = m.copy(id = it) }
                Field("Alias (opcional)", m.alias) { m = m.copy(alias = it) }
                Check("Imágenes", m.images) { m = m.copy(images = it) }
                Check("Videos", m.videos) { m = m.copy(videos = it) }
                Check("Archivos", m.files) { m = m.copy(files = it) }
                Check("Tool Calling", m.tools) { m = m.copy(tools = it) }
            }
        }
    )
}

@Composable
private fun Check(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        SelectorSurface(content = content)
    }
}

@Composable
private fun ProviderForm(initial: Custom, onSave: (Custom) -> Unit) {
    var p by remember { mutableStateOf(initial) }
    var result by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val valid = p.name.isNotBlank() && p.baseUrl.trim().startsWith("https://") &&
        p.path.startsWith("/") && p.key.isNotBlank()

    fun change(value: Custom) {
        p = value
        result = ""
    }

    Card {
        val preset = p.id.startsWith("preset_")
        // Cabecera tipo selector: circulo + titulo 15sp + subtitulo 12sp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
            ) {
                Text((if (preset) p.name else p.kind.title).take(1))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (preset) p.name else p.kind.title, fontSize = 15.sp)
                Text(
                    if (preset) p.baseUrl else p.kind.path,
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                )
            }
        }
        if (!preset) {
            Field("Nombre del proveedor", p.name) { change(p.copy(name = it)) }
            Field("URL base (https://…/v1)", p.baseUrl, KeyboardType.Uri) { change(p.copy(baseUrl = it)) }
            Field("Ruta de la API", p.path, KeyboardType.Uri) { change(p.copy(path = it)) }
        }
        Field("Clave API", p.key, KeyboardType.Password) { change(p.copy(key = it)) }
        Field("Modelo para probar (opcional)", p.model) { change(p.copy(model = it)) }
        OutlinedButton(
            enabled = valid && !testing,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            onClick = {
                testing = true
                val sent = p
                scope.launch {
                    val answer = withContext(Dispatchers.IO) { testConnection(sent) }
                    if (sent == p) result = answer
                    testing = false
                }
            }
        ) { Text(if (testing) "Probando…" else "Probar conexión") }
        if (result.isNotEmpty()) Text(result, modifier = Modifier.padding(12.dp), fontSize = 13.sp)
        Button(
            enabled = valid,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            onClick = {
                onSave(p.copy(name = p.name.trim(), baseUrl = p.baseUrl.trim().trimEnd('/'), key = p.key.trim()))
            }
        ) { Text("Guardar") }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    type: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        shape = RoundedCornerShape(18.dp),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
private fun ProviderRow(
    name: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    badge: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
        ) {
            badge()
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 15.sp)
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun ProviderBadge(provider: Provider) {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(provider.logo, "drawable", context.packageName)
    if (id != 0) {
        Image(painterResource(id), contentDescription = null, modifier = Modifier.size(24.dp))
    } else {
        Text(provider.initial, style = MaterialTheme.typography.titleLarge, fontSize = 18.sp)
    }
}
