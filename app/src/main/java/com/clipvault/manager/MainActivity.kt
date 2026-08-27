package com.clipvault.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.clipvault.manager.data.AutoDeleteOption
import com.clipvault.manager.data.ClipCategory
import com.clipvault.manager.data.ClipItem
import com.clipvault.manager.service.ClipboardMonitorService
import com.clipvault.manager.ui.theme.ClipVaultTheme
import com.clipvault.manager.ui.theme.categoryColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: ClipViewModel
    private var clipboardManager: ClipboardManager? = null
    private var lastClipboardText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ClipViewModel(applicationContext) as T
            }
        })[ClipViewModel::class.java]

        clipboardManager = getSystemService()

        setContent {
            ClipVaultTheme {
                AppContent(
                    viewModel = viewModel,
                    onCopy = { text -> copyToClipboard(text) },
                    onShare = { text -> shareText(text) },
                    isAccessibilityEnabled = { isAccessibilityServiceEnabled() },
                    onRequestAccessibility = { openAccessibilitySettings() },
                    onStartMonitoring = { ClipboardMonitorService.start(this) }
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        viewModel.performCleanupIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        checkClipboard()
        startMonitorIfNeeded()
    }

    private fun startMonitorIfNeeded() {
        try { ClipboardMonitorService.start(this) } catch (_: Exception) {}
    }

    private fun checkClipboard() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this).toString()
            if (text.isBlank() || text == lastClipboardText) return
            lastClipboardText = text
            viewModel.insertClip(text)
        } catch (_: Exception) {}
    }

    private fun copyToClipboard(text: String) {
        try {
            val clip = ClipData.newPlainText("ClipVault", text)
            clipboardManager?.setPrimaryClip(clip)
            lastClipboardText = text
        } catch (_: Exception) {}
    }

    private fun shareText(text: String) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(intent, "Share via"))
        } catch (_: Exception) {}
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return try {
            val expected = "${packageName}/${packageName}.service.ClipAccessibilityService"
            val enabledServices = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(enabledServices)
            while (colonSplitter.hasNext()) {
                if (colonSplitter.next().equals(expected, ignoreCase = true)) return true
            }
            false
        } catch (_: Exception) { false }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AppContent(
    viewModel: ClipViewModel,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    isAccessibilityEnabled: () -> Boolean,
    onRequestAccessibility: () -> Unit,
    onStartMonitoring: () -> Unit
) {
    val clips by viewModel.clips.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val totalCount by viewModel.totalCount.collectAsState()
    val autoDelete by viewModel.autoDeleteOption.collectAsState()
    val editingItem by viewModel.editingItem.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf<ClipItem?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var accessibilityEnabled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            accessibilityEnabled = isAccessibilityEnabled()
            delay(1000)
        }
    }

    var lastPolled by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            try {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cm.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val txt = clip.getItemAt(0).coerceToText(context).toString().trim()
                    if (txt.isNotBlank() && txt != lastPolled) {
                        lastPolled = txt
                        viewModel.insertClip(txt)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(Unit) {
        onStartMonitoring()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text("ClipVault", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                            Text("$totalCount items • ${if (accessibilityEnabled) "Background ON" else "Background limited"}", style = MaterialTheme.typography.labelSmall, color = if (accessibilityEnabled) Color(0xFF00B894) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    try {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = cm.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            val txt = clip.getItemAt(0).coerceToText(context).toString()
                            if (txt.isNotBlank()) {
                                viewModel.insertClip(txt)
                                scope.launch { snackbarHostState.showSnackbar("Captured from clipboard") }
                            } else {
                                scope.launch { snackbarHostState.showSnackbar("Clipboard empty") }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Clipboard empty") }
                        }
                    } catch (_: Exception) {
                        scope.launch { snackbarHostState.showSnackbar("Failed to read clipboard") }
                    }
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Paste") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        },
        contentWindowInsets = WindowInsets(0,0,0,0)
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(
                visible = !accessibilityEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable background capture", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Tap to enable Accessibility Service — this lets ClipVault save every copy even when app is closed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f))
                        }
                        Button(onClick = onRequestAccessibility, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                            Text("Enable")
                        }
                    }
                }
            }

            SearchBar(
                query = searchQuery,
                onQueryChange = { viewModel.setSearch(it) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            CategoryChips(
                selected = selectedCategory,
                onSelected = { viewModel.setCategory(it) },
                modifier = Modifier.padding(vertical = 4.dp)
            )

            StatsRow(clips = clips, total = totalCount, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            AnimatedContent(targetState = clips.isEmpty(), label = "empty") { isEmpty ->
                if (isEmpty) {
                    EmptyState(query = searchQuery, category = selectedCategory)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(clips, key = { it.id }) { item ->
                            val dismissState = remember { mutableStateOf(false) }
                            AnimatedVisibility(
                                visible = !dismissState.value,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically() + slideOutHorizontally(targetOffsetX = { it })
                            ) {
                                ClipCard(
                                    item = item,
                                    onCopy = {
                                        onCopy(item.content)
                                        scope.launch { snackbarHostState.showSnackbar("Copied") }
                                    },
                                    onShare = { onShare(item.content) },
                                    onPin = { viewModel.togglePin(item) },
                                    onEdit = { viewModel.setEditing(item) },
                                    onDelete = { showDeleteConfirm = item },
                                    modifier = Modifier.animateItemPlacement()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingItem != null) {
        EditDialog(
            item = editingItem!!,
            onDismiss = { viewModel.setEditing(null) },
            onSave = { newText ->
                viewModel.updateContent(editingItem!!, newText)
                viewModel.setEditing(null)
            }
        )
    }

    if (showDeleteConfirm != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            title = { Text("Delete clip?") },
            text = { Text("This will permanently delete this clip.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteClip(showDeleteConfirm!!)
                    showDeleteConfirm = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = null }) { Text("Cancel") } }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all unpinned?") },
            text = { Text("Pinned items will be kept. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAllUnpinned()
                    showClearConfirm = false
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            SettingsSheet(
                autoDelete = autoDelete,
                isAccessibilityEnabled = accessibilityEnabled,
                onRequestAccessibility = onRequestAccessibility,
                onAutoDeleteChange = { viewModel.setAutoDelete(it) },
                onClearUnpinned = {
                    showSettings = false
                    showClearConfirm = true
                },
                onClearAll = {
                    viewModel.clearAll()
                    showSettings = false
                },
                totalCount = totalCount
            )
        }
    }
}

@Composable
fun SearchBar(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("Search clips…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Filled.Clear, contentDescription = "Clear") }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        )
    )
}

@Composable
fun CategoryChips(selected: ClipCategory, onSelected: (ClipCategory) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ClipCategory.values()) { cat ->
            val isSelected = selected == cat
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(cat) },
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(imageVector = categoryIcon(cat), contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(cat.name.lowercase().replaceFirstChar { it.uppercase() })
                    }
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
fun StatsRow(clips: List<ClipItem>, total: Int, modifier: Modifier = Modifier) {
    val pinned = clips.count { it.isPinned }
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatChip(icon = Icons.Filled.Inventory2, label = "$total total", color = MaterialTheme.colorScheme.primaryContainer)
        StatChip(icon = Icons.Filled.PushPin, label = "$pinned pinned", color = MaterialTheme.colorScheme.tertiaryContainer)
        val links = clips.count { it.category == "LINK" }
        if (links > 0) StatChip(icon = Icons.Filled.Link, label = "$links links", color = MaterialTheme.colorScheme.secondaryContainer)
    }
}

@Composable
fun StatChip(icon: ImageVector, label: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(20.dp), color = color) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClipCard(item: ClipItem, onCopy: () -> Unit, onShare: () -> Unit, onPin: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(initialValue = 1f, targetValue = if (item.isPinned) 1.05f else 1f, animationSpec = infiniteRepeatable(animation = tween(800), repeatMode = RepeatMode.Reverse), label = "pin")

    Card(
        modifier = modifier.fillMaxWidth().combinedClickable(onClick = { expanded = !expanded }, onLongClick = onCopy),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = if (item.isPinned) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(categoryColor(item.category).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(categoryIcon(ClipCategory.valueOf(item.category)), contentDescription = null, modifier = Modifier.size(16.dp), tint = categoryColor(item.category))
                    }
                    Text(item.category, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = categoryColor(item.category)))
                    Text("• ${item.charCount} chars", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.isPinned) {
                        Icon(Icons.Filled.PushPin, contentDescription = "Pinned", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(relativeTime(item.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                text = item.content,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${item.wordCount} words • Copied ${DateUtils.getRelativeTimeSpanString(item.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Share, contentDescription = "Share", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = onPin, modifier = Modifier.size(36.dp), colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = if (item.isPinned) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                        Icon(if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, contentDescription = "Pin", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)) }
                }
            }
        }
    }
}

@Composable
fun EmptyState(query: String, category: ClipCategory) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ContentPasteSearch, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(16.dp))
        Text(if (query.isNotEmpty()) "No matches" else "No clips yet", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(8.dp))
        Text(
            if (query.isNotEmpty()) "Try a different search term" else if (category != ClipCategory.ALL) "No ${category.name.lowercase()} clips found" else "Copy something and it will appear here automatically. Enable background service for full history.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EditDialog(item: ClipItem, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(item.content) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit clip") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 300.dp),
                shape = RoundedCornerShape(12.dp)
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onSave(text) }, enabled = text.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    autoDelete: AutoDeleteOption,
    isAccessibilityEnabled: Boolean,
    onRequestAccessibility: () -> Unit,
    onAutoDeleteChange: (AutoDeleteOption) -> Unit,
    onClearUnpinned: () -> Unit,
    onClearAll: () -> Unit,
    totalCount: Int
) {
    Column(modifier = Modifier.fillMaxWidth().padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))

        Card(colors = CardDefaults.cardColors(containerColor = if (isAccessibilityEnabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)), shape = RoundedCornerShape(16.dp)) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (isAccessibilityEnabled) Icons.Filled.CheckCircle else Icons.Filled.Error, contentDescription = null)
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (isAccessibilityEnabled) "Background capture enabled" else "Background capture disabled", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(if (isAccessibilityEnabled) "ClipVault saves every copy even when closed" else "Enable accessibility to capture every copy in background", style = MaterialTheme.typography.bodySmall)
                }
                if (!isAccessibilityEnabled) {
                    Button(onClick = onRequestAccessibility) { Text("Enable") }
                }
            }
        }

        Divider()
        Text("Auto-delete", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AutoDeleteOption.values().forEach { option ->
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onAutoDeleteChange(option) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(option.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                        Text(
                            when (option) {
                                AutoDeleteOption.NEVER -> "Keep everything until manually deleted"
                                else -> "Delete unpinned clips after ${option.label}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RadioButton(selected = autoDelete == option, onClick = { onAutoDeleteChange(option) })
                }
            }
        }
        Divider()
        Text("Storage", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onClearUnpinned, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear unpinned")
            }
            OutlinedButton(onClick = onClearAll, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear all ($totalCount)")
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("How background capture works: Android 10+ blocks background clipboard access. ClipVault uses a foreground service (shows notification) + Accessibility Service (captures every copy event) + boot receiver (restarts after reboot). Pinned items are never auto-deleted. For best results, enable accessibility and disable battery optimization for ClipVault.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun relativeTime(ts: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - ts
    return when {
        diff < 60_000 -> "now"
        diff < 3600_000 -> "${diff / 60000}m"
        diff < 86400_000 -> "${diff / 3600000}h"
        diff < 604800_000 -> "${diff / 86400000}d"
        else -> "${diff / 604800000}w"
    }
}

fun categoryIcon(cat: ClipCategory): ImageVector {
    return when (cat) {
        ClipCategory.LINK -> Icons.Filled.Link
        ClipCategory.CODE -> Icons.Filled.Code
        ClipCategory.TEXT -> Icons.Filled.TextFields
        ClipCategory.EMAIL -> Icons.Filled.Email
        ClipCategory.PHONE -> Icons.Filled.Phone
        ClipCategory.PINNED -> Icons.Filled.PushPin
        ClipCategory.ALL -> Icons.Filled.Category
    }
}
