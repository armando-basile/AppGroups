package it.armando.appgroups

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Dialog to add or edit a web app in the group: URL and name, with an icon fetched from the site.
 * If the fetch fails (or the user prefers so), a Material symbol on a colour is used instead, like the group icons.
 */
@Composable
fun WebAppDialog(
    initial: AppRef?,
    onConfirm: (AppRef, ByteArray?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var urlInput by remember { mutableStateOf(initial?.url ?: "") }
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var labelTouched by remember { mutableStateOf(initial?.label?.isNotBlank() == true) }
    var symbol by remember { mutableStateOf(initial?.symbol?.takeIf { it.isNotEmpty() } ?: "web") }
    var color by remember { mutableStateOf(initial?.color?.takeIf { it != 0 } ?: SymbolIcons.colors.first()) }
    var showPickers by remember { mutableStateOf(initial?.symbol?.isNotEmpty() == true) }
    var storedPng by remember(initial) { mutableStateOf<ByteArray?>(null) }
    var fetchedPng by remember { mutableStateOf<ByteArray?>(null) }
    var fetching by remember { mutableStateOf(false) }
    var fetchFailed by remember { mutableStateOf(false) }

    LaunchedEffect(initial) {
        if (initial?.url != null) {
            storedPng = withContext(Dispatchers.IO) { GroupRepository(context).webIconPng(initial.url) }
        }
    }

    val normalized = remember(urlInput) { WebAppFetcher.normalizeUrl(urlInput) }
    LaunchedEffect(normalized) {
        // Debounced auto-fetch: only when the URL becomes valid and differs from the one being edited.
        if (normalized == null || normalized == initial?.url) return@LaunchedEffect
        delay(600)
        fetching = true
        fetchFailed = false
        val result = WebAppFetcher.fetch(normalized)
        fetching = false
        if (result == null) {
            fetchFailed = true
            showPickers = true
        } else {
            if (!labelTouched) result.title?.let { label = it }
            if (result.iconPng != null) fetchedPng = result.iconPng else {
                fetchFailed = true
                showPickers = true
            }
        }
    }

    val symbolPainter = rememberVectorPainter(SymbolIcons.vector(symbol))
    val preview = remember(fetchedPng, storedPng) {
        (fetchedPng ?: storedPng)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.add_web_app else R.string.edit_web_app)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text(stringResource(R.string.web_url)) },
                    singleLine = true,
                    isError = urlInput.isNotBlank() && normalized == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(color)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bitmap = preview
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp).clip(CircleShape),
                            )
                        } else {
                            Icon(
                                painter = symbolPainter,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        if (fetching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = label,
                        onValueChange = {
                            label = it
                            labelTouched = true
                        },
                        label = { Text(stringResource(R.string.web_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (fetchFailed) {
                    Text(
                        text = stringResource(R.string.web_fetch_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else if (!showPickers && (preview != null || initial != null)) {
                    TextButton(onClick = { showPickers = true }, modifier = Modifier.padding(top = 4.dp)) {
                        Text(stringResource(R.string.web_choose_icon))
                    }
                }
                if (showPickers) {
                    SymbolPickers(
                        selectedColor = color,
                        onColorPick = { color = it },
                        selectedSymbol = symbol,
                        onSymbolPick = { symbol = it },
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = normalized != null && label.isNotBlank() && !fetching,
                onClick = {
                    val ref = AppRef(
                        pkg = "",
                        cls = "",
                        user = 0,
                        url = normalized,
                        label = label.trim(),
                        symbol = symbol,
                        color = color,
                    )
                    val png = when {
                        fetchedPng != null -> fetchedPng
                        // Editing without changing the URL: keep whatever icon is already stored (maybe none).
                        normalized == initial?.url -> null
                        else -> WebAppFetcher.toStoredPng(IconRenderer.fromSymbol(context, symbolPainter, color))
                    }
                    onConfirm(ref, png)
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
