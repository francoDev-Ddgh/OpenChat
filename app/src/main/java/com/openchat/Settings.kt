@file:OptIn(ExperimentalMaterial3Api::class)

package com.openchat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class SettingsSection(val title: String, val icon: ImageVector) {
    Providers("Proveedores", Icons.Outlined.Cloud),
    General("General", Icons.Outlined.Tune),
    Instructions("Instrucciones personalizadas", Icons.Outlined.Description),
    Artifacts("Generación de artefactos", Icons.Outlined.AutoAwesome),
    WebProvider("Proveedor web", Icons.Outlined.Language)
}

/** Ajustes: lista de apartados y, encima, la pantalla del apartado elegido. */
@Composable
fun SettingsFlow(onClose: () -> Unit) {
    var section by remember { mutableStateOf<SettingsSection?>(null) }
    val current = section

    BackHandler { if (current != null) section = null else onClose() }

    if (current == null) {
        SettingsPage(title = "Ajustes", onBack = onClose) {
            // Misma superficie que el selector de modelos: 26dp, borde 1dp, sombra 12dp
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
                shadowElevation = 12.dp,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp)
                ) {
                    SettingsSection.entries.forEach { item ->
                        SettingsRow(item) { section = item }
                    }
                }
            }
        }
    } else {
        SettingsPage(title = current.title, onBack = { section = null }) {
            if (current == SettingsSection.Providers) ProvidersScreen()
            else ComingSoon(current.icon)
        }
    }
}

@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    // Surface bloquea los toques hacia la pantalla de chat que queda debajo
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRow(item: SettingsSection, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        IconCircle(item.icon, 40)
        Spacer(Modifier.width(14.dp))
        Text(item.title, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun IconCircle(icon: ImageVector, size: Int) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), CircleShape)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size((size / 2).dp))
    }
}

@Composable
private fun ComingSoon(icon: ImageVector) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IconCircle(icon, 72)
        Spacer(Modifier.height(16.dp))
        Text("Próximamente", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
