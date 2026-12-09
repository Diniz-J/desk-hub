package com.deskhub.app.core.design

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Dialogo de confirmacao reutilizavel, no visual do app (mesmo AlertDialog dos
 * demais dialogos). Usado antes de acoes destrutivas (excluir) e de descartar
 * edicoes nao salvas. [destructive] pinta o botao de confirmacao de vermelho.
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = "Cancel",
    destructive: Boolean = true,
) {
    val colors = DeskHubTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(title, color = colors.textPrimary) },
        text = { Text(message, color = colors.textSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) DANGER else colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(cancelLabel, color = colors.textMuted) }
        },
    )
}

// Vermelho suave para a acao destrutiva: le bem no escuro, sem neon.
private val DANGER = Color(0xFFE5737B)
