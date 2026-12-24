package com.openchat

import android.content.Context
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
private class Provider(val name: String, val initial: String, val logo: String)

private val providers = listOf(
    Provider("Anthropic Claude", "A", "logo_anthropic"),
    Provider("Google Gemini", "G", "logo_gemini"),
    Provider("OpenAI ChatGPT", "O", "logo_openai"),
    Provider("DeepSeek Chat", "D", "logo_deepseek")
)

private enum class ApiKind(val title: String, val path: String) {
    OpenAi("Compatible con OpenAI", "/chat/completions"),
    Anthropic("Compatible con Anthropic", "/messages"),
    Responses("OpenAI Responses", "/responses")
}

private data class Custom(
    val id: String,
    val kind: ApiKind,
    val name: String = "",
    val baseUrl: String = "",
    val path: String = kind.path,
    val key: String = "",
    val model: String = ""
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
            model = o.optString("model")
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
    var custom by remember { mutableStateOf(loadCustom(context)) }
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Custom?>(null) }
    val current = editing

    BackHandler(enabled = choosing || current != null) {
        if (current != null) editing = null else choosing = false
    }

    when {
        current != null -> ProviderForm(current) { saved ->
            custom = if (custom.any { it.id == saved.id }) {
                custom.map { if (it.id == saved.id) saved else it }
            } else {
                custom + saved
            }
            storeCustom(context, custom)
            editing = null
            choosing = false
        }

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
                ProviderRow(provider.name, onClick = { }) { ProviderBadge(provider) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            ProviderRow("Agregar Proveedor", onClick = { choosing = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
            }
            if (custom.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                Text("Tus proveedores", modifier = Modifier.padding(12.dp))
                custom.forEach { item ->
                    ProviderRow(item.name, onClick = { editing = item }) {
                        Text(item.name.take(1).uppercase())
                    }
                }
            }
        }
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
        Text(p.kind.title, modifier = Modifier.padding(12.dp))
        Field("Nombre del proveedor", p.name) { change(p.copy(name = it)) }
        Field("URL base (https://…/v1)", p.baseUrl, KeyboardType.Uri) { change(p.copy(baseUrl = it)) }
        Field("Ruta de la API", p.path, KeyboardType.Uri) { change(p.copy(path = it)) }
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
