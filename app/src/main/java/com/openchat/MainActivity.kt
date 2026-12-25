@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalTextApi::class)

package com.openchat

import androidx.compose.ui.draw.alpha
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import android.graphics.ImageDecoder
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.mikepenz.markdown.compose.components.MarkdownComponent
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCode
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxThemes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Accent = Color(0xFF2563EB)

private val LightColors = lightColorScheme(
    primary = Accent,
    background = Color(0xFFF0F0F0),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFDDDDDD),
    onBackground = Color(0xFF1F1F1F),
    onSurface = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFF6B7280)
)

private val DarkColors = darkColorScheme(
    primary = Accent,
    background = Color(0xFF111111),
    surface = Color(0xFF222222),
    surfaceVariant = Color(0xFF404040),
    onBackground = Color(0xFFEDEDED),
    onSurface = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF9A9A9A)
)

private class Attachment(
    val name: String,
    val image: ImageBitmap?,
    val mime: String? = null,
    /** JPEG de la miniatura en base64, para enviarlo a la API y guardarlo en la DB. */
    val data: String? = null
)

private class Message(
    val text: String,
    val files: List<Attachment>,
    val role: String = "user",
    val id: Long = 0,
    /** Mensaje solo en pantalla (errores): no se guarda ni se envía a la API. */
    val transient: Boolean = false,
    /** Pensamiento del modelo: se muestra atenuado, jamás entra en el historial enviado. */
    val thinking: String = ""
)

private class Chat(
    val id: Long,
    val title: String,
    val hidden: Boolean = false
)

/** Convierte un mensaje de la DB en mensaje de UI (decodifica las miniaturas). */
private fun StoredMessage.toUi(): Message {
    val files = attachments.map { a ->
        val bitmap = a.data?.let { encoded ->
            runCatching {
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        Attachment(a.name, bitmap?.asImageBitmap(), a.mime, a.data)
    }
    return Message(text, files, role, id, thinking = thinking)
}

private fun slab(weight: FontWeight) = Font(
    resId = R.font.roboto_slab,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

private val AppFont = FontFamily(
    slab(FontWeight.Normal),
    slab(FontWeight.Medium),
    slab(FontWeight.Bold)
)

private val AppTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontFamily = AppFont),
        titleLarge = titleLarge.copy(fontFamily = AppFont),
        bodyLarge = bodyLarge.copy(fontFamily = AppFont),
        bodyMedium = bodyMedium.copy(fontFamily = AppFont),
        bodySmall = bodySmall.copy(fontFamily = AppFont),
        labelLarge = labelLarge.copy(fontFamily = AppFont)
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                typography = AppTypography,
                colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors
            ) {
                OpenChatApp()
            }
        }
    }
}

@Composable
fun OpenChatApp() {
    var showSettings by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // El chat sigue compuesto debajo para no perder las conversaciones
    Box(modifier = Modifier.fillMaxSize()) {
        OpenChatScreen(onSettings = {
            focus.clearFocus()
            showSettings = true
        })
        if (showSettings) SettingsFlow(onClose = { showSettings = false })
    }
}

@Composable
fun OpenChatScreen(onSettings: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    val context = LocalContext.current
    val db = remember { OpenChatDb.get(context) }
    var chats by remember { mutableStateOf(db.listChats(false).map { Chat(it.id, it.title, it.hidden) }) }
    val currentMessages = remember { mutableStateListOf<Message>() }
    var currentId by remember { mutableStateOf<Long?>(null) }
    var hiddenId by remember { mutableStateOf<Long?>(null) }
    var hidden by remember { mutableStateOf(false) }
    var oldestFirst by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    // Auto-scroll del streaming: sigue el final hasta que el usuario se
    // desplaza manualmente hacia arriba; al volver al final se reactiva.
    var stickToBottom by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward to listState.isScrollInProgress }
            .collect { (forward, inProgress) ->
                if (inProgress && forward) stickToBottom = false
                else if (!forward) stickToBottom = true
            }
    }
    var selectingId by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var editText by remember { mutableStateOf("") }

    var inputText by remember { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<Attachment>() }
    var model by remember { mutableStateOf(addedModels(context).firstOrNull()?.label ?: "Sin modelo") }
    var effort by remember { mutableStateOf("Medio") }
    var safety by remember { mutableStateOf("Default") }
    var showSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    val messages: List<Message> = currentMessages

    fun refreshChats() {
        chats = db.listChats(false).map { Chat(it.id, it.title, it.hidden) }
    }

    fun loadMessages(chatId: Long?) {
        currentMessages.clear()
        if (chatId != null) {
            db.listMessages(chatId).forEach { currentMessages.add(it.toUi()) }
        }
    }

    fun resetSearch() {
        showSearch = false
        searchText = ""
    }

    fun openChat(id: Long?) {
        currentId = id
        hidden = false
        hiddenId = null
        selectingId = null
        loadMessages(id)
        inputText = ""
        attachments.clear()
        resetSearch()
        scope.launch { drawerState.close() }
    }

    /** Modelo/proveedor elegidos en el selector; avisa y devuelve null si no hay. */
    fun resolveModel(): Pair<ModelChoice, Custom>? {
        val choice = addedModels(context).find { it.label == model }
        val provider = choice?.let { c -> loadCustom(context).firstOrNull { it.id == c.providerId } }
        if (choice == null || provider == null || provider.key.isBlank()) {
            Toast.makeText(
                context,
                "Elige un modelo de un proveedor con clave configurada",
                Toast.LENGTH_SHORT
            ).show()
            return null
        }
        return choice to provider
    }

    /**
     * Pide una respuesta con el historial actual (las APIs son sin estado:
     * el contexto es exactamente esta lista). Si [replaceAssistantId] no es
     * nulo, esa respuesta se excluye del historial y solo se sustituye en la
     * DB cuando la nueva llega bien; si falla, la anterior queda intacta.
     */
    fun launchRequest(
        chatId: Long, choice: ModelChoice, provider: Custom,
        replaceAssistantId: Long? = null, safetyOff: Boolean = false,
        effort: String = "Medio"
    ) {
        sending = true
        stickToBottom = true
        scope.launch {
            // El historial SOLO lleva el texto final visible de cada turno:
            // el pensamiento se guarda aparte y nunca se reenvia como contexto.
            val history = currentMessages
                .filter { !it.transient && it.id != replaceAssistantId }
                .map { msg ->
                    ChatPayloadMessage(
                        msg.role, msg.text,
                        msg.files.mapNotNull { it.data }
                    )
                }
            val partial = Message("", emptyList(), "assistant", 0, transient = true)
            currentMessages.add(partial)
            val partialIndex = currentMessages.lastIndex
            if (stickToBottom) {
                runCatching { listState.scrollToItem(partialIndex) }
            }
            val answerBuilder = StringBuilder()
            val thinkingBuilder = StringBuilder()
            fun publish() {
                if (partialIndex in currentMessages.indices &&
                    currentMessages[partialIndex].transient
                ) {
                    currentMessages[partialIndex] = Message(
                        answerBuilder.toString(), emptyList(), "assistant", 0,
                        transient = true, thinking = thinkingBuilder.toString()
                    )
                }
            }
            fun removePartial() {
                if (partialIndex in currentMessages.indices &&
                    currentMessages[partialIndex].transient &&
                    currentMessages[partialIndex].role == "assistant"
                ) {
                    currentMessages.removeAt(partialIndex)
                }
            }
            try {
                streamChatCompletion(provider, choice.model.id, history, safetyOff, effort).collect { chunk ->
                    when (chunk) {
                        is StreamChunk.Thinking -> {
                            thinkingBuilder.append(chunk.text)
                            publish()
                            if (stickToBottom) {
                                runCatching { listState.scrollToItem(currentMessages.lastIndex) }
                            }
                        }
                        is StreamChunk.Text -> {
                            answerBuilder.append(chunk.text)
                            publish()
                            if (stickToBottom) {
                                runCatching { listState.scrollToItem(currentMessages.lastIndex) }
                            }
                        }
                    }
                }
                if (answerBuilder.isBlank()) {
                    throw IllegalStateException("Respuesta vacía del proveedor")
                }
                val answer = answerBuilder.toString()
                val thinking = thinkingBuilder.toString()
                if (replaceAssistantId != null) {
                    removePartial()
                    val newId = db.replaceAssistantMessage(chatId, replaceAssistantId, answer, thinking)
                    val index = currentMessages.indexOfFirst { it.id == replaceAssistantId }
                    if (index >= 0) {
                        currentMessages[index] = Message(
                            answer, emptyList(), "assistant", newId, thinking = thinking
                        )
                    }
                } else {
                    val newId = db.insertMessage(
                        chatId, "assistant", answer, emptyList(), thinking
                    )
                    if (partialIndex in currentMessages.indices) {
                        currentMessages[partialIndex] = Message(
                            answer, emptyList(), "assistant", newId, thinking = thinking
                        )
                    }
                }
                refreshChats()
            } catch (e: Exception) {
                removePartial()
                currentMessages.add(
                    Message(
                        "Error al conectar con ${provider.name}: ${e.message ?: e.javaClass.simpleName}",
                        emptyList(), "assistant", transient = true
                    )
                )
            } finally {
                sending = false
                if (currentMessages.isNotEmpty() && stickToBottom) {
                    runCatching { listState.animateScrollToItem(currentMessages.lastIndex) }
                }
            }
        }
    }

    fun send() {
        val text = inputText.trim()
        if ((text.isEmpty() && attachments.isEmpty()) || sending) return
        val sentFiles = attachments.toList()
        val (choice, provider) = resolveModel() ?: return
        // Al enviar, el teclado se retira automaticamente.
        focus.clearFocus()

        scope.launch {
            val chatId = when {
                hidden -> hiddenId ?: db.getOrCreateHiddenChat().also { hiddenId = it }
                currentId != null -> currentId!!
                else -> {
                    val title = text.ifEmpty { sentFiles.first().name }.take(60)
                    db.createChat(title, hidden = false).also { currentId = it }
                }
            }
            val stored = sentFiles.map { StoredAttachment(it.name, it.mime, it.data) }
            val userId = db.insertMessage(chatId, "user", text, stored)
            currentMessages.add(Message(text, sentFiles, "user", userId))
            inputText = ""
            attachments.clear()
            resetSearch()
            refreshChats()
            launchRequest(
                chatId, choice, provider,
                safetyOff = safety == "OFF" && isGoogleProvider(provider),
            effort = effort
            )
        }
    }

    /**
     * Edita un mensaje del usuario: cambia su texto en la DB, borra todo el
     * contexto posterior (mensajes con id mayor) y pide una respuesta nueva
     * con el historial truncado. Los adjuntos del mensaje se conservan.
     */
    fun confirmEdit() {
        val target = editing ?: return
        val newText = editText.trim()
        if (newText.isEmpty() || sending) return
        val chatId = if (hidden) hiddenId else currentId
        if (chatId == null) {
            editing = null
            return
        }
        val (choice, provider) = resolveModel() ?: return
        db.editUserMessage(chatId, target.id, newText)
        loadMessages(chatId)
        editing = null
        resetSearch()
        refreshChats()
        launchRequest(
            chatId, choice, provider,
            safetyOff = safety == "OFF" && isGoogleProvider(provider),
            effort = effort
        )
    }

    /** Regenera la última respuesta real del asistente (ver launchRequest). */
    fun regenerate() {
        if (sending) return
        val chatId: Long = if (hidden) hiddenId ?: return else currentId ?: return
        val lastReal = currentMessages.lastOrNull { !it.transient } ?: return
        if (lastReal.role != "assistant") return
        val (choice, provider) = resolveModel() ?: return
        currentMessages.removeAll { it.transient }
        launchRequest(
            chatId, choice, provider,
            replaceAssistantId = lastReal.id,
            safetyOff = safety == "OFF" && isGoogleProvider(provider),
            effort = effort
        )
    }

    // Solo se puede regenerar si la ultima respuesta real es del asistente.
    val lastRealOverall = messages.lastOrNull { !it.transient }
    val lastAssistantId = if (sending || lastRealOverall?.role != "assistant") null
    else lastRealOverall.id

    val visibleMessages = if (showSearch && searchText.isNotBlank()) {
        messages.filter { it.text.contains(searchText, ignoreCase = true) }
    } else {
        messages.toList()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            SidePanel(
                chats = if (oldestFirst) chats.toList() else chats.asReversed().toList(),
                selectedId = if (hidden) null else currentId,
                onOrder = { oldestFirst = !oldestFirst },
                onSelect = { openChat(it) },
                onNewChat = { openChat(null) },
                onSettings = onSettings
            )
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = { if (hidden) Text("Chat oculto", fontSize = 18.sp) },
                    navigationIcon = {
                        IconButton(onClick = {
                            focus.clearFocus()
                            scope.launch { drawerState.open() }
                        }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Abrir panel")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) searchText = ""
                        }) {
                            Icon(Icons.Filled.Search, contentDescription = "Buscar")
                        }
                        IconButton(onClick = {
                            hidden = !hidden
                            if (hidden) {
                                val hid = hiddenId ?: db.getOrCreateHiddenChat().also { hiddenId = it }
                                loadMessages(hid)
                            } else {
                                loadMessages(currentId)
                            }
                            attachments.clear()
                            resetSearch()
                        }) {
                            Icon(
                                Icons.Outlined.VisibilityOff,
                                contentDescription = "Chat oculto",
                                tint = if (hidden) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            bottomBar = {
                InputBar(
                    text = inputText,
                    onTextChange = { inputText = it },
                    attachments = attachments,
                    model = model,
                    onModel = { model = it },
                    effort = effort,
                    onEffort = { effort = it },
                    safety = safety,
                    onSafety = { safety = it },
                    sending = sending,
                    onOpenSettings = onSettings,
                    onSend = { send() }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (showSearch) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        placeholder = { Text("Buscar en este chat") },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        messages.isEmpty() -> Unit
                        visibleMessages.isEmpty() -> Text(
                            text = "Sin resultados",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        else -> LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(visibleMessages) { msg ->
                                MessageBubble(
                                    msg,
                                    onEditUser = {
                                        if (!sending) {
                                            editing = msg
                                            editText = msg.text
                                        }
                                    },
                                    onRegenerate = if (msg.id != 0L && msg.id == lastAssistantId) {
                                        { regenerate() }
                                    } else null,
                                    selecting = selectingId == msg.id && msg.id != 0L,
                                    onSelectingChange = { on ->
                                        selectingId = if (on) msg.id else null
                                    }
                                )
                            }
                        }
                    }
                    // Boton circular para bajar hasta el final de un vistazo.
                    AnimatedVisibility(
                        visible = listState.canScrollForward && visibleMessages.isNotEmpty(),
                        enter = fadeIn(animationSpec = tween(180)) + scaleIn(
                            initialScale = 0.8f,
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                        exit = fadeOut(animationSpec = tween(140)) + scaleOut(
                            targetScale = 0.8f,
                            animationSpec = tween(140)
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                    ) {
                        Surface(
                            onClick = {
                                stickToBottom = true
                                scope.launch {
                                    runCatching {
                                        listState.animateScrollToItem(visibleMessages.lastIndex)
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 6.dp,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.ArrowDownward,
                                    contentDescription = "Bajar al final del chat"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editing != null) {
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Editar mensaje") },
            text = {
                Column {
                    Text(
                        "Se borrará el contexto posterior a este mensaje y se enviará de nuevo.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = editText,
                        onValueChange = { editText = it },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editText.isNotBlank() && !sending,
                    onClick = { confirmEdit() }
                ) { Text("Guardar y reenviar") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun SidePanel(
    chats: List<Chat>,
    selectedId: Long?,
    onOrder: () -> Unit,
    onSelect: (Long) -> Unit,
    onNewChat: () -> Unit,
    onSettings: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(0.87f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "OpenChat",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(start = 22.dp, top = 16.dp, bottom = 24.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 12.dp)
                ) {
                    Text(
                        text = "Recientes",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onOrder) {
                        Icon(
                            Icons.Filled.FilterList,
                            contentDescription = "Cambiar orden",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (chats.isEmpty()) {
                    Text(
                        text = "Sin chats todavía",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(22.dp)
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 11.dp, end = 11.dp, bottom = 96.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(chats, key = { it.id }) { chat ->
                        Text(
                            text = chat.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (chat.id == selectedId) MaterialTheme.colorScheme.surfaceVariant
                                    else Color.Transparent
                                )
                                .clickable { onSelect(chat.id) }
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onSettings,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = "Ajustes")
            }

            IconButton(
                onClick = onNewChat,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.onBackground, CircleShape)
            ) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = "Nuevo chat",
                    tint = MaterialTheme.colorScheme.background
                )
            }
        }
    }
}

/**
 * Respuestas de la IA renderizadas como Markdown (GFM) con la librería
 * multiplatform-markdown-renderer. Solo se usa en mensajes del asistente:
 * el texto guardado en la DB no se modifica y los mensajes del usuario
 * siguen en texto plano. Sin WebView ni ejecución de HTML: el parser
 * produce componentes Compose y los enlaces se limitan a http/https.
 * Es una función pura del texto, así que también sirve si en el futuro
 * las respuestas llegan por streaming.
 */
/**
 * Cuadro de codigo: contenedor con cabecera (lenguaje + boton copiar) y el
 * codigo resaltado dentro, con desplazamiento horizontal en pantallas
 * estrechas. El resaltado lo hace la libreria Highlights con el tema segun
 * el modo oscuro/claro del sistema.
 */
@Composable
private fun CodeBox(code: String, language: String?, highlights: Highlights.Builder) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    // Mas de 30 lineas: se muestra solo el principio y un boton para desplegar.
    var expanded by remember { mutableStateOf(false) }
    val lineCount = remember(code) {
        if (code.isEmpty()) 0 else code.count { it == '\n' } + if (code.endsWith("\n")) 0 else 1
    }
    val collapsible = lineCount > 30
    val shownCode = if (collapsible && !expanded) {
        code.lineSequence().take(30).joinToString("\n")
    } else {
        code
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(260))
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.onSurface.copy(alpha = 0.08f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp)
        ) {
            Text(
                text = (language?.takeIf { it.isNotBlank() } ?: "code").uppercase(),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val clip = ClipData.newPlainText("Código", code)
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copiar código",
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        MarkdownHighlightedCode(shownCode, language, highlights)
        if (collapsible) {
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp
                    else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (expanded) "Mostrar menos"
                    else "Mostrar todo el código ($lineCount líneas)",
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun AssistantMarkdown(content: String) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography

    // Solo enlaces web seguros: nada de intent:, javascript: ni otros esquemas.
    val safeUriHandler = remember(context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                runCatching {
                    val parsed = Uri.parse(uri)
                    val name = parsed.scheme?.lowercase()
                    if (name == "http" || name == "https") {
                        context.startActivity(Intent(Intent.ACTION_VIEW, parsed))
                    }
                }
            }
        }
    }

    // Cuadros de codigo: cabecera con lenguaje + boton copiar + codigo resaltado.
    val isDark = isSystemInDarkTheme()
    val highlightsBuilder = remember(isDark) {
        Highlights.Builder(theme = SyntaxThemes.default(darkMode = isDark))
    }
    val codeBoxFence: MarkdownComponent = { model ->
        MarkdownCodeFence(model.content, model.node) { code, language ->
            CodeBox(code, language, highlightsBuilder)
        }
    }
    val codeBoxBlock: MarkdownComponent = { model ->
        MarkdownCodeBlock(model.content, model.node) { code, language ->
            CodeBox(code, language, highlightsBuilder)
        }
    }

    CompositionLocalProvider(LocalUriHandler provides safeUriHandler) {
        Markdown(
            content = content,
            colors = markdownColor(
                text = scheme.onSurface,
                codeText = scheme.onSurface,
                inlineCodeText = scheme.onSurface,
                linkText = Accent,
                codeBackground = scheme.onSurface.copy(alpha = 0.08f),
                inlineCodeBackground = scheme.onSurface.copy(alpha = 0.10f),
                dividerColor = scheme.onSurface.copy(alpha = 0.18f),
                tableText = scheme.onSurface,
                tableBackground = scheme.onSurface.copy(alpha = 0.04f)
            ),
            typography = markdownTypography(
                h1 = type.headlineMedium.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
                h2 = type.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                h3 = type.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                h4 = type.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
                h5 = type.titleMedium.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold),
                h6 = type.titleMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                text = type.bodyLarge,
                paragraph = type.bodyLarge,
                ordered = type.bodyLarge,
                bullet = type.bodyLarge,
                list = type.bodyLarge,
                quote = type.bodyLarge.copy(fontStyle = FontStyle.Italic),
                code = type.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp
                ),
                inlineCode = type.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp
                ),
                link = type.bodyLarge.copy(
                    fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline
                )
            ),
            components = markdownComponents(
                codeBlock = codeBoxBlock,
                codeFence = codeBoxFence
            ),
            modifier = Modifier
        )
    }
}

@Composable
private fun MessageBubble(
    message: Message,
    onEditUser: () -> Unit = {},
    onRegenerate: (() -> Unit)? = null,
    selecting: Boolean = false,
    onSelectingChange: (Boolean) -> Unit = {}
) {
    val mine = message.role != "assistant"
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var menuPoint by remember { mutableStateOf(Offset.Zero) }
    // Pensamiento: abierto solo mientras aun no llega la respuesta; al llegar
    // el primer texto se retrae solo (una vez) a la etiqueta "Pensado".
    var thinkingExpanded by remember {
        mutableStateOf(message.id == 0L && message.text.isEmpty())
    }
    var autoCollapsed by remember { mutableStateOf(false) }
    LaunchedEffect(message.text) {
        if (message.text.isNotEmpty() && !autoCollapsed) {
            thinkingExpanded = false
            autoCollapsed = true
        }
    }

    fun copyMessage() {
        val clip = ClipData.newPlainText("Mensaje", message.text)
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(context, "Mensaje copiado", Toast.LENGTH_SHORT).show()
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (message.files.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                message.files.forEach { AttachmentTile(it, onRemove = null) }
            }
        }
        if (!mine && message.thinking.isNotBlank()) {
            val tint = MaterialTheme.colorScheme.onSurface
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(tint.copy(alpha = 0.05f))
                        .clickable { thinkingExpanded = !thinkingExpanded }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        when {
                            thinkingExpanded && message.text.isEmpty() -> "Pensando…"
                            thinkingExpanded -> "Pensamiento"
                            else -> "Pensado"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        if (thinkingExpanded) Icons.Filled.KeyboardArrowUp
                        else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                AnimatedVisibility(
                    visible = thinkingExpanded,
                    enter = expandVertically(
                        animationSpec = tween(280)
                    ) + fadeIn(animationSpec = tween(200)),
                    exit = shrinkVertically(
                        animationSpec = tween(240)
                    ) + fadeOut(animationSpec = tween(160))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(tint.copy(alpha = 0.05f))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = message.thinking,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontStyle = FontStyle.Italic,
                            color = tint.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
        if (message.text.isNotEmpty()) {
            if (mine) {
                // Mensajes del usuario: burbuja azul a la derecha, sin cambios.
                Surface(
                    shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
                    color = Accent,
                    modifier = Modifier.widthIn(max = 320.dp)
                ) {
                    Box(
                        modifier = Modifier.pointerInput(message.id) {
                            detectTapGestures(onLongPress = { offset ->
                                menuPoint = offset
                                menuOpen = true
                            })
                        }
                    ) {
                        Text(
                            text = message.text,
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                        if (menuOpen) {
                            MessageActionPopup(menuPoint, onDismiss = { menuOpen = false }) {
                                MenuRow("Editar", icon = Icons.Outlined.Edit, onClick = {
                                    menuOpen = false
                                    onEditUser()
                                })
                                MenuRow("Copiar todo el mensaje", icon = Icons.Filled.ContentCopy, onClick = {
                                    menuOpen = false
                                    copyMessage()
                                })
                            }
                        }
                    }
                }
            } else {
                // Respuestas de la IA: sin burbuja, fondo ni bordes; el Markdown
                // va directo sobre el fondo principal a todo el ancho disponible
                // (codigo y tablas mantienen su desplazamiento horizontal interno).
                Box(
                    modifier = Modifier.fillMaxWidth().then(
                        if (selecting) Modifier else Modifier.pointerInput(message.id) {
                            detectTapGestures(onLongPress = { offset ->
                                menuPoint = offset
                                menuOpen = true
                            })
                        }
                    )
                ) {
                    if (selecting) {
                        SelectionContainer {
                            AssistantMarkdown(message.text)
                        }
                    } else {
                        AssistantMarkdown(message.text)
                    }
                    if (menuOpen) {
                        MessageActionPopup(menuPoint, onDismiss = { menuOpen = false }) {
                            if (onRegenerate != null) {
                                MenuRow("Regenerar respuesta", icon = Icons.Filled.Refresh, onClick = {
                                    menuOpen = false
                                    onRegenerate.invoke()
                                })
                            }
                            MenuRow("Seleccionar texto", icon = Icons.Filled.SelectAll, onClick = {
                                menuOpen = false
                                onSelectingChange(true)
                            })
                            MenuRow("Copiar todo el mensaje", icon = Icons.Filled.ContentCopy, onClick = {
                                menuOpen = false
                                copyMessage()
                            })
                        }
                    }
                }
            }
        }
        if (!mine && selecting) {
            TextButton(
                onClick = { onSelectingChange(false) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Listo", fontSize = 12.sp)
            }
        }
    }
}

/** Posiciona el popup en el punto exacto de la pulsacion, sin salirse de la ventana. */
private class AtPointProvider(private val point: Offset) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = (anchorBounds.left + point.x.toInt())
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val yBelow = anchorBounds.top + point.y.toInt()
        val y = if (yBelow + popupContentSize.height <= windowSize.height) yBelow
        else (yBelow - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(
            x,
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        )
    }
}

/** Ventanita emergente de acciones de un mensaje, con el estilo de los menus actuales. */
@Composable
private fun MessageActionPopup(
    point: Offset,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val provider = remember(point) { AtPointProvider(point) }
    val visible = remember(point) { MutableTransitionState(false) }.apply { targetState = true }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(animationSpec = tween(160)) + scaleIn(
                initialScale = 0.85f,
                transformOrigin = TransformOrigin(0f, 0f),
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
                shadowElevation = 12.dp,
                modifier = Modifier.width(240.dp).padding(6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun AttachmentTile(file: Attachment, onRemove: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .size(92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (file.image != null) {
            Image(
                bitmap = file.image,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = file.name,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }
        if (onRemove != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onRemove)
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Quitar",
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun loadAttachment(context: Context, uri: Uri): Attachment {
    var name = "Archivo"
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
    }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    val bitmap = runCatching {
        if (mime?.startsWith("image/") != true) return@runCatching null
        decodeThumbnail(context, uri)
    }.getOrNull()
    val data = bitmap?.let { bmp ->
        runCatching {
            val stream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
    return Attachment(name, bitmap?.asImageBitmap(), mime, data)
}

private fun decodeThumbnail(context: Context, uri: Uri): Bitmap? {
    fun sampleFor(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > 512) sample *= 2
        return sample
    }
    // ImageDecoder respeta la rotacion de las fotos de la camara
    if (Build.VERSION.SDK_INT >= 28) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.setTargetSampleSize(sampleFor(info.size.width, info.size.height))
        }
    }
    fun open() = context.contentResolver.openInputStream(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight)
    }
    return open()?.use { BitmapFactory.decodeStream(it, null, options) }
}

private class AboveComposer(private val side: Int, private val top: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ) = IntOffset(
        anchorBounds.left + side,
        (anchorBounds.top - popupContentSize.height).coerceAtLeast(top)
    )
}

@Composable
private fun MenuCard(width: Int, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { AboveComposer(10.dp.roundToPx(), 40.dp.roundToPx()) }
    }
    val visible = remember { MutableTransitionState(false) }.apply { targetState = true }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false)
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(animationSpec = tween(180)) + scaleIn(
                initialScale = 0.82f,
                transformOrigin = TransformOrigin(0f, 1f),
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .padding(6.dp)
                    .width(width.dp)
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun MenuRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        if (icon != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = "Elegido", tint = Accent)
    }
}

@Composable
private fun InputBar(
    text: String,
    onTextChange: (String) -> Unit,
    attachments: SnapshotStateList<Attachment>,
    model: String,
    onModel: (String) -> Unit,
    effort: String,
    onEffort: (String) -> Unit,
    safety: String = "Default",
    onSafety: (String) -> Unit = {},
    sending: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onSend: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAttach by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }
    val added = remember(showModels, showAttach) { addedModels(context) }
    val caps = added.find { it.label == model }?.model
    // El control de seguridad solo aplica a modelos Google/Gemini/Gemma.
    val isGoogleModel = (added.find { it.label == model }?.provider.orEmpty() + " " + model)
        .lowercase().let { it.contains("google") || it.contains("gemini") || it.contains("gemma") }

    fun unsupported() {
        showAttach = false
        Toast.makeText(context, "Este modelo no soporta este formato", Toast.LENGTH_SHORT).show()
    }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    fun add(uris: List<Uri>) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { uris.map { loadAttachment(context, it) } }
            attachments.addAll(loaded)
        }
    }

    // Camara del sistema, foto a resolucion completa
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) cameraUri?.let { add(listOf(Uri.parse(it))) }
    }
    // Selector de medios de Android
    val photos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { add(it) }
    // Explorador de documentos del sistema (DocumentsUI)
    val files = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { add(it) }

    fun open(what: String, action: () -> Unit) {
        showAttach = false
        runCatching(action).onFailure {
            Toast.makeText(context, "No se pudo abrir $what", Toast.LENGTH_SHORT).show()
        }
    }

    val canSend = (text.isNotBlank() || attachments.isNotEmpty()) && !sending
    val chip = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                if (attachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        attachments.forEach { file ->
                            AttachmentTile(file, onRemove = { attachments.remove(file) })
                        }
                    }
                }

                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    textStyle = TextStyle(
                        fontFamily = AppFont,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(Accent),
                    maxLines = 9,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (text.isEmpty()) {
                                Text(
                                    "Escribe un mensaje…",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 16.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    IconButton(
                        onClick = {
                            showModels = false
                            showAttach = true
                        },
                        modifier = Modifier.size(42.dp).background(chip, CircleShape)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Adjuntar")
                    }

                    // El contenedor ocupa todo el espacio flexible: el boton de enviar
                    // siempre queda visible. La pastilla se ajusta a ese hueco y el
                    // nombre del modelo se trunca con ellipsis si no cabe (el valor
                    // completo se conserva intacto en `model`).
                    Row(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(chip)
                                .clickable {
                                    showAttach = false
                                    showModels = true
                                }
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                model,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                effort,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onSend,
                        enabled = canSend,
                        modifier = Modifier
                            .size(42.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = if (canSend) 1f else 0.3f),
                                CircleShape
                            )
                    ) {
                        if (sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Filled.ArrowUpward,
                                contentDescription = "Enviar",
                                tint = MaterialTheme.colorScheme.surface
                            )
                        }
                    }
                }
            }
        }

        if (showAttach) {
            MenuCard(width = 220, onDismiss = { showAttach = false }) {
                MenuRow("Cámara", icon = Icons.Outlined.PhotoCamera, enabled = caps?.images != false, onClick = {
                    if (caps?.images == false) return@MenuRow unsupported()
                    open("la cámara") {
                        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                        val file = File(dir, "foto_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        cameraUri = uri.toString()
                        camera.launch(uri)
                    }
                })
                MenuRow("Fotos", icon = Icons.Outlined.Photo, enabled = caps == null || caps.images || caps.videos, onClick = {
                    if (caps != null && !caps.images && !caps.videos) return@MenuRow unsupported()
                    open("las fotos") {
                        photos.launch(
                            PickVisualMediaRequest(
                                when {
                                    caps?.videos == false -> ActivityResultContracts.PickVisualMedia.ImageOnly
                                    caps?.images == false -> ActivityResultContracts.PickVisualMedia.VideoOnly
                                    else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                }
                            )
                        )
                    }
                })
                MenuRow("Archivos", icon = Icons.Outlined.UploadFile, enabled = caps?.files != false, onClick = {
                    if (caps?.files == false) return@MenuRow unsupported()
                    open("los archivos") { files.launch(arrayOf("*/*")) }
                })
                if (isGoogleModel) {
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    Text(
                        "Seguridad",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background, CircleShape)
                            .padding(4.dp)
                    ) {
                        listOf("Default", "OFF").forEach { option ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(if (safety == option) Accent else Color.Transparent)
                                    .clickable { onSafety(option) }
                            ) {
                                Text(
                                    option,
                                    fontSize = 13.sp,
                                    color = if (safety == option) Color.White
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Text(
                        if (safety == "OFF") "Sin bloqueos (BLOCK_NONE)" else "Ajustes del proveedor",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp)
                    )
                }
            }
        }

        if (showModels) {
            MenuCard(width = 270, onDismiss = { showModels = false }) {
                if (added.isEmpty()) {
                    MenuRow(
                        "Sin modelos configurados",
                        subtitle = "Agrega un proveedor y sus modelos",
                        onClick = {
                            showModels = false
                            onOpenSettings()
                        }
                    )
                }
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    added.forEach { choice ->
                        MenuRow(choice.label, subtitle = choice.provider, selected = choice.label == model, onClick = {
                            onModel(choice.label)
                            showModels = false
                        })
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                Text(
                    "Razonamiento",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background, CircleShape)
                        .padding(4.dp)
                ) {
                    listOf("OFF", "Bajo", "Medio", "Alto").forEach { option ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (option == effort) Accent else Color.Transparent)
                                .clickable { onEffort(option) }
                        ) {
                            Text(
                                option,
                                fontSize = 13.sp,
                                color = if (option == effort) Color.White
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
