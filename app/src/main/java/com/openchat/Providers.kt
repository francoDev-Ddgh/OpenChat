package com.openchat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@Composable
fun ProvidersScreen() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp)
    ) {
        providers.forEach { provider ->
            ProviderRow(provider.name, onClick = { }) { ProviderBadge(provider) }
        }
        HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        ProviderRow("Agregar Proveedor", onClick = { }) {
            Icon(Icons.Filled.Add, contentDescription = null)
        }
    }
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
