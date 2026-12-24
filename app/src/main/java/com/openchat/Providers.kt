package com.openchat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Check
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

private enum class ApiKind(val title: String, val path: String) {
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

internal data class ModelChoice(val label: String, val provider: String, val model: Model)

/** Modelos que el usuario agregó a sus proveedores, para el selector del chat. */
internal fun addedModels(context: Context): List<ModelChoice> {
    val all = loadCustom(context).flatMap { p -> p.models.map { p.name to it } }
    val names = all.map { it.second.alias.ifBlank { it.second.id } }
    return all.mapIndexed { i, (provider, m) ->
        val name = names[i]
        ModelChoice(if (names.count { it == name } > 1) "$name ($provider)" else name, provider, m)
    }
}

private data class Custom(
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
private object Vault {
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

private fun prefs(context: Context) = context.getSharedPreferences("providers", Context.MODE_PRIVATE)

private fun loadCustom(context: Context): List<Custom> = runCatching {
    val array = JSONArray(prefs(context).getString("list", "[]"))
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

private fun storeCustom(context: Context, list: List<Custom>) {
    val array = JSONArray()
    list.forEach {
        array.put(
            JSONObject()
                .put("id", it.id).put("kind", it.kind.name).put("name", it.name)
                .put("baseUrl", it.baseUrl).put("path", it.path)
                .put("key", Vault.seal(it.key)).put("model", it.model)
                .put("models", JSONArray().apply {
                    it.models.forEach { m ->
                        put(
                            JSONObject().put("id", m.id).put("alias", m.alias).put("images", m.images)
                                .put("videos", m.videos).put("files", m.files).put("tools", m.tools)
                        )
                    }
                })
        )
    }
    prefs(context).edit().putString("list", array.toString()).apply()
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
        form != null -> ProviderForm(form) {
            store(it)
            editing = null
            choosing = false
            viewing = it.id
        }

        detail != null -> ProviderDetail(detail, onChange = { store(it) }, onEdit = { editing = detail })

        choosing -> Card {
            Text("¿Con qué API es compatible?", modifier = Modifier.padding(12.dp))
            ApiKind.entries.forEach { kind ->
                ProviderRow(kind.title, onClick = { editing = Custom(UUID.randomUUID().toString(), kind) }) {
                    Text(kind.title.first().toString())
                }
            }
        }

        else -> Card {
            providers.forEach { provider ->
                ProviderRow(provider.name, onClick = {
                    if (saved.any { it.id == provider.id }) {
                        viewing = provider.id
                    } else {
                        editing = Custom(provider.id, provider.kind, provider.name, provider.url)
                    }
                }) { ProviderBadge(provider) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            ProviderRow("Agregar Proveedor", onClick = { choosing = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
            }
            val own = saved.filterNot { it.id.startsWith("preset_") }
            if (own.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                Text("Tus proveedores", modifier = Modifier.padding(12.dp))
                own.forEach { item ->
                    ProviderRow(item.name, onClick = { viewing = item.id }) {
                        Text(item.name.take(1).uppercase())
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderDetail(p: Custom, onChange: (Custom) -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    var discovering by remember { mutableStateOf(false) }
    var modelForm by remember { mutableStateOf<Model?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(p.name, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(96.dp))
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Clave API", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("••••••••••••" + if (p.key.length > 8) p.key.takeLast(4) else "")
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
        Spacer(Modifier.height(12.dp))
        if (!p.id.startsWith("preset_")) {
            Panel {
                Button(onClick = { discovering = true }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    Text("Descubrir modelos")
                }
                OutlinedButton(
                    onClick = { modelForm = Model("") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                ) { Text("Añadir modelo") }
                p.models.forEach { m ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { modelForm = m }.padding(start = 12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(m.alias.ifBlank { m.id }, fontSize = 15.sp)
                            if (m.alias.isNotBlank()) Text(m.id, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            onChange(p.copy(models = p.models.filterNot { it.id == m.id }))
                        }) { Text("Quitar") }
                    }
                }
            }
        }
        TextButton(onClick = onEdit) { Text("Editar configuración") }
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

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        content = content
    )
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
        check(connection.responseCode in 200..299) { "Error HTTP ${connection.responseCode}" }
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
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        content = content
    )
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
        Text(if (preset) p.name else p.kind.title, modifier = Modifier.padding(12.dp))
        if (!preset) {
            Field("Nombre del proveedor", p.name) { change(p.copy(name = it)) }
            Field("URL base (https://…/v1)", p.baseUrl, KeyboardType.Uri) { change(p.copy(baseUrl = it)) }
            Field("Ruta de la API", p.path, KeyboardType.Uri) { change(p.copy(path = it)) }
        }
        Field("Clave API", p.key, KeyboardType.Password) { change(p.copy(key = it)) }
        if (!preset) Field("Modelo para probar (opcional)", p.model) { change(p.copy(model = it)) }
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
private fun ProviderRow(name: String, onClick: () -> Unit, badge: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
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
        Text(name, fontSize = 15.sp)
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
