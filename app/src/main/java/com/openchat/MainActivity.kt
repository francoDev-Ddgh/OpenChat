@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalTextApi::class)

package com.openchat

import android.os.Bundle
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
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
import androidx.compose.ui.text.input.ImeAction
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

private class Chat(
    val id: Int,
    val title: String,
    val messages: SnapshotStateList<String> = mutableStateListOf()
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
    val hiddenMessages = remember { mutableStateListOf<String>() }
    var currentId by remember { mutableStateOf<Int?>(null) }
    var nextId by remember { mutableStateOf(1) }
    var hidden by remember { mutableStateOf(false) }
    var oldestFirst by remember { mutableStateOf(false) }

    var inputText by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    val messages: List<String> = if (hidden) {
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
        resetSearch()
        scope.launch { drawerState.close() }
    }

    fun send() {
        val text = inputText.trim()
        if (text.isEmpty()) return
        val target = if (hidden) {
            hiddenMessages
        } else {
            chats.firstOrNull { it.id == currentId }?.messages ?: Chat(nextId, text).also {
                chats.add(it)
                currentId = it.id
                nextId++
            }.messages
        }
        target.add(text)
        inputText = ""
        resetSearch()
        scope.launch { listState.animateScrollToItem(target.lastIndex) }
    }

    val visibleMessages = if (showSearch && searchText.isNotBlank()) {
        messages.filter { it.contains(searchText, ignoreCase = true) }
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
                    onSend = { send() },
                    onAttach = { }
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
fun MessageBubble(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            color = Accent,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
fun InputBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onAttach,
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.background, CircleShape)
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Adjuntar")
            }

            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = TextStyle(fontFamily = AppFont, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(Accent),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) {
                            Text("Escribe un mensaje…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                        }
                        innerTextField()
                    }
                }
            )

            if (text.isNotBlank()) {
                IconButton(
                    onClick = onSend,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Accent, CircleShape)
                ) {
                    Icon(Icons.Filled.Send, contentDescription = "Enviar", tint = Color.White)
                }
            }
        }
    }
}
