package com.example.chatlocal.reto12.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.chatlocal.reto12.auth.GitHubUser
import java.util.Locale

private val SUGGESTIONS = listOf(
    "Explícame qué es un modelo de lenguaje en 3 frases",
    "Dame 3 ideas de apps móviles para estudiantes",
    "Escribe un poema corto sobre Bogotá",
    "¿Qué diferencia hay entre Kotlin y Java?",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel, snackbar: SnackbarHostState, user: GitHubUser, onSignOut: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val last = vm.messages.lastOrNull()

    // Mantiene a la vista el final del chat mientras llega la respuesta
    LaunchedEffect(vm.messages.size, last?.text?.length, last?.thought?.length, last?.streaming) {
        if (vm.messages.isNotEmpty()) listState.scrollToItem(vm.messages.lastIndex, Int.MAX_VALUE)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Chat Local", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${vm.modelName} · ${if (vm.useGpu) "GPU" else "CPU"} · sin internet",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = vm::newChat, enabled = vm.messages.isNotEmpty()) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = "Nueva conversación")
                    }
                    OptionsMenu(vm)
                    AccountMenu(user, onSignOut)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            InputBar(
                value = input,
                onValueChange = { input = it },
                generating = vm.generating,
                onSend = { vm.send(input); input = "" },
                onStop = vm::stop,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        if (vm.messages.isEmpty()) {
            EmptyChat(
                firstName = user.displayName.substringBefore(' '),
                thinking = vm.thinkingActive,
                onPick = { vm.send(it) },
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(vm.messages, key = { it.id }) { msg ->
                    if (msg.fromUser) UserBubble(msg.text) else AssistantMessage(msg)
                }
            }
        }
    }
}

@Composable
private fun OptionsMenu(vm: ChatViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (vm.thinkingSupported) DropdownMenuItem(
                text = {
                    Column {
                        Text("Razonar antes de responder")
                        Text(
                            "Más lento, a veces mejor. Reinicia el chat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingIcon = { Checkbox(checked = vm.thinking, onCheckedChange = null) },
                onClick = { open = false; vm.toggleThinking() },
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Usar la GPU (experimental)")
                        Text(
                            "Solo por esta vez: recarga el modelo y al abrir la app vuelve a la CPU.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingIcon = { Checkbox(checked = vm.useGpu, onCheckedChange = null) },
                onClick = { open = false; vm.toggleGpu() },
            )
        }
    }
}

/** Foto de perfil en la barra superior; al tocarla muestra la cuenta y "Cerrar sesión". */
@Composable
private fun AccountMenu(user: GitHubUser, onSignOut: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(end = 8.dp)) {
        IconButton(onClick = { open = true }) {
            Avatar(user, 32.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(user, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(user.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "@${user.login} · GitHub",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Cerrar sesión") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Logout, null) },
                onClick = { open = false; onSignOut() },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChat(firstName: String, thinking: Boolean, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AutoAwesome, null, Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("¿En qué te ayudo, ${firstName}?", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Todo se procesa en este teléfono. Puedes activar el modo avión y seguirá respondiendo." +
                if (thinking) "\nRazonamiento activado." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SUGGESTIONS.forEach { s ->
                SuggestionChip(onClick = { onPick(s) }, label = { Text(s) })
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            SelectionContainer {
                Text(
                    text,
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun AssistantMessage(msg: ChatMessage) {
    val (parsedThought, answer) = remember(msg.text) { splitThought(msg.text) }
    val thought = (msg.thought + parsedThought).trim()
    val colors = MaterialTheme.colorScheme

    Row(Modifier.fillMaxWidth()) {
        Box(
            Modifier.padding(top = 2.dp).size(28.dp).background(colors.tertiaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp), tint = colors.onTertiaryContainer)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).animateContentSize()) {
            if (thought.isNotEmpty()) {
                ThoughtBlock(thought, stillThinking = msg.streaming && answer.isEmpty())
                Spacer(Modifier.height(6.dp))
            }
            when {
                answer.isNotEmpty() -> SelectionContainer {
                    MarkdownText(answer)
                }
                msg.streaming && thought.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Procesando tu mensaje…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            msg.error?.let {
                Text("Error: $it", color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            val footer = buildList {
                if (msg.stopped) add("Detenido")
                msg.stats?.let { s ->
                    add("${s.tokens} tokens")
                    add(String.format(Locale.US, "%.1f tok/s", s.tokensPerSecond))
                    add(String.format(Locale.US, "1.ª palabra en %.1f s", s.firstTokenSeconds))
                }
            }
            if (footer.isNotEmpty() && !msg.streaming) {
                Spacer(Modifier.height(4.dp))
                Text(
                    footer.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThoughtBlock(thought: String, stillThinking: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(12.dp)) {
        Column {
            Row(
                Modifier
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Psychology, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (stillThinking) "Razonando…" else "Razonamiento",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Ocultar razonamiento" else "Ver razonamiento",
                    Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(expanded) {
                Column {
                    HorizontalDivider(color = colors.outlineVariant)
                    Text(
                        thought,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    generating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Escribe un mensaje") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
            Spacer(Modifier.width(8.dp))
            if (generating) {
                FilledIconButton(
                    onClick = onStop,
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) { Icon(Icons.Filled.Stop, contentDescription = "Detener") }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    enabled = value.isNotBlank(),
                    modifier = Modifier.size(52.dp),
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar") }
            }
        }
    }
}

/**
 * Qwen3 puede escribir su razonamiento entre etiquetas <think>…</think>.
 * Devuelve (razonamiento, respuesta) para mostrarlos por separado.
 */
internal fun splitThought(raw: String): Pair<String, String> {
    val open = raw.indexOf("<think>")
    val close = raw.indexOf("</think>")
    return when {
        close >= 0 -> {
            val start = if (open in 0 until close) open + "<think>".length else 0
            raw.substring(start, close).trim() to raw.substring(close + "</think>".length).trim()
        }
        open >= 0 -> raw.substring(open + "<think>".length).trim() to raw.substring(0, open).trim()
        else -> "" to raw.trim()
    }
}
