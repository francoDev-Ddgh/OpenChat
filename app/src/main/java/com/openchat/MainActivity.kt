@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalTextApi::class)

package com.openchat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.PopupProperties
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

private class Attachment(val name: String, val image: ImageBitmap?)

private class Message(val text: String, val files: List<Attachment>)

private class Chat(
    val id: Int,
    val title: String,
    val messages: SnapshotStateList<Message> = mutableStateListOf()
)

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
                OpenChatScreen()
            }
        }
    }
}

@Composable
fun OpenChatScreen() {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    val chats = remember { mutableStateListOf<Chat>() }
    val hiddenMessages = remember { mutableStateListOf<Message>() }
    var currentId by remember { mutableStateOf<Int?>(null) }
    var nextId by remember { mutableStateOf(1) }
    var hidden by remember { mutableStateOf(false) }
    var oldestFirst by remember { mutableStateOf(false) }

    var inputText by remember { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<Attachment>() }
    var model by remember { mutableStateOf("OpenChat 1") }
    var effort by remember { mutableStateOf("Medio") }
    var showSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    val messages: List<Message> = if (hidden) {
        hiddenMessages
    } else {
        chats.firstOrNull { it.id == currentId }?.messages ?: emptyList()
    }

    fun resetSearch() {
        showSearch = false
        searchText = ""
    }

    fun openChat(id: Int?) {
        currentId = id
        hidden = false
        hiddenMessages.clear()
        inputText = ""
        attachments.clear()
        resetSearch()
        scope.launch { drawerState.close() }
    }

    fun send() {
        val text = inputText.trim()
        if (text.isEmpty() && attachments.isEmpty()) return
        val message = Message(text, attachments.toList())
        val title = text.ifEmpty { message.files.first().name }.take(60)
        val target = if (hidden) {
            hiddenMessages
        } else {
            chats.firstOrNull { it.id == currentId }?.messages ?: Chat(nextId, title).also {
                chats.add(it)
                currentId = it.id
                nextId++
            }.messages
        }
        target.add(message)
        inputText = ""
        attachments.clear()
        resetSearch()
        scope.launch { listState.animateScrollToItem(target.lastIndex) }
    }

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
                onSettings = { }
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
                            hiddenMessages.clear()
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
                            items(visibleMessages) { MessageBubble(it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidePanel(
    chats: List<Chat>,
    selectedId: Int?,
    onOrder: () -> Unit,
    onSelect: (Int) -> Unit,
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

@Composable
private fun MessageBubble(message: Message) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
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
        if (message.text.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
                color = Accent,
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    text = message.text,
                    color = Color.White,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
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
    val image = runCatching {
        if (context.contentResolver.getType(uri)?.startsWith("image/") != true) return@runCatching null
        fun open() = context.contentResolver.openInputStream(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        open()?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
    }.getOrNull()
    return Attachment(name, image)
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
    onSend: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAttach by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }

    fun add(uris: List<Uri>) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { uris.map { loadAttachment(context, it) } }
            attachments.addAll(loaded)
        }
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { photo: Bitmap? ->
        if (photo != null) attachments.add(Attachment("Foto", photo.asImageBitmap()))
    }
    val photos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { add(it) }
    val files = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { add(it) }

    val canSend = text.isNotBlank() || attachments.isNotEmpty()
    val chip = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)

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
                Box {
                    IconButton(
                        onClick = { showAttach = true },
                        modifier = Modifier.size(42.dp).background(chip, CircleShape)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Adjuntar")
                    }
                    DropdownMenu(
                        expanded = showAttach,
                        onDismissRequest = { showAttach = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        properties = PopupProperties(focusable = false),
                        modifier = Modifier.width(230.dp)
                    ) {
                        AttachItem("Cámara", Icons.Outlined.PhotoCamera) {
                            showAttach = false
                            runCatching { camera.launch(null) }
                        }
                        AttachItem("Fotos", Icons.Outlined.Photo) {
                            showAttach = false
                            runCatching {
                                photos.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        }
                        AttachItem("Archivos", Icons.Outlined.UploadFile) {
                            showAttach = false
                            runCatching { files.launch(arrayOf("*/*")) }
                        }
                    }
                }

                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(chip)
                            .clickable { showModels = true }
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(model, fontSize = 13.sp, maxLines = 1)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            effort,
                            fontSize = 13.sp,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showModels,
                        onDismissRequest = { showModels = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        properties = PopupProperties(focusable = false),
                        modifier = Modifier.width(230.dp)
                    ) {
                        listOf("OpenChat 1", "OpenChat 1 Mini").forEach { option ->
                            ChoiceItem(option, option == model) {
                                onModel(option)
                                showModels = false
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        listOf("Bajo", "Medio", "Alto").forEach { option ->
                            ChoiceItem(option, option == effort) {
                                onEffort(option)
                                showModels = false
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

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

@Composable
private fun AttachItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick
    )
}

@Composable
private fun ChoiceItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = { if (selected) Icon(Icons.Filled.Check, contentDescription = "Elegido") },
        onClick = onClick
    )
}
