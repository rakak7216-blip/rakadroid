package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.TerminalEntry
import com.example.ui.theme.LocalStatusColors
import com.example.ui.theme.MonoCodeTextStyle

@Composable
fun MiniTerminalScreen(
    isRooted: Boolean,
    commandInput: String,
    useRootShell: Boolean,
    workingPath: String,
    isRunning: Boolean,
    entries: List<TerminalEntry>,
    onCommandInputChange: (String) -> Unit,
    onToggleRootShell: (Boolean) -> Unit,
    onRunCommand: (String) -> Unit,
    onClearOutput: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val statusColors = LocalStatusColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 900.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassSurfaceCard(
            shape = RoundedCornerShape(20.dp),
            accentBorder = if (useRootShell) statusColors.rooted else MaterialTheme.colorScheme.primary,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = (if (useRootShell) statusColors.rooted else MaterialTheme.colorScheme.primary)
                            .copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = if (useRootShell) statusColors.rooted else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (useRootShell) "Root Shell (# su)" else "User Shell ($ sh)",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (useRootShell) statusColors.rooted else MaterialTheme.colorScheme.onSurface,
                            )
                            if (useRootShell && !isRooted) {
                                RootRequiredBadge(isRooted = false)
                            }
                        }
                        Text(
                            text = "pwd: $workingPath",
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "SU",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (useRootShell) statusColors.rooted else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = useRootShell,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleRootShell(it)
                        },
                        modifier = Modifier.testTag("terminal_su_switch"),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "help",
                "ip a",
                "sysinfo",
                "battery",
                "clear",
                "id",
                "uname -a",
                "getenforce",
                "df -h",
            ).forEach { preset ->
                AssistChip(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (preset == "clear") {
                            onClearOutput()
                        } else {
                            onRunCommand(preset)
                        }
                    },
                    label = {
                        Text(
                            text = preset,
                            style = MonoCodeTextStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = statusColors.codeBackground,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        }

        Surface(
            color = statusColors.codeBackground,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Mini Termux Interactive Shell",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row {
                        IconButton(
                            onClick = {
                                val text = entries.joinToString("\n\n") {
                                    "${if (it.isRoot) "#" else "$"} ${it.command}\n${it.output}"
                                }
                                if (text.isNotBlank()) {
                                    clipboardManager.setText(AnnotatedString(text))
                                    onShowMessage("Terminal log copied")
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy terminal output",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = onClearOutput) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Clear terminal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (entries.isEmpty()) {
                        item(key = "term_welcome") {
                            Text(
                                text = "RakaDroid Mini Termux ready.\nTap 'help', 'sysinfo', 'battery', or 'ip a' above, or enter any shell command.",
                                style = MonoCodeTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        items(items = entries, key = { it.id }) { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${if (item.isRoot) "#" else "$"} ${item.command}",
                                    style = MonoCodeTextStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.isRoot) statusColors.rooted else MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = item.output,
                                    style = MonoCodeTextStyle,
                                    color = if (item.exitCode == 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        statusColors.unrooted
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = onCommandInputChange,
                placeholder = {
                    Text(
                        text = if (useRootShell) "# Enter root command or 'help'…" else "$ Enter shell command or 'help'…",
                        style = MonoCodeTextStyle,
                    )
                },
                singleLine = true,
                textStyle = MonoCodeTextStyle,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (!isRunning && commandInput.isNotBlank()) {
                            if (commandInput.trim().equals("clear", ignoreCase = true)) {
                                onCommandInputChange("")
                                onClearOutput()
                            } else {
                                onRunCommand(commandInput)
                            }
                        }
                    },
                ),
                shape = RoundedCornerShape(16.dp),
                colors = highContrastTextFieldColors(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input"),
            )

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (commandInput.trim().equals("clear", ignoreCase = true)) {
                        onCommandInputChange("")
                        onClearOutput()
                    } else {
                        onRunCommand(commandInput)
                    }
                },
                enabled = !isRunning && commandInput.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                modifier = Modifier.testTag("terminal_run_button"),
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Run command",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
