package com.nesstation.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R

/**
 * Pergunta do estilo do controle — v8.
 *
 * Mostrada na primeira vez que um controle físico conecta (o estilo ainda
 * não foi escolhido) e em Configurações → Entrada → "Estilo do controle".
 * Escolher já aplica na hora: a tradução A/B/X/Y (estilos Nintendo) passa
 * a valer no próximo botão apertado e os botões virtuais J2ME passam a
 * usar o rótulo e as cores do estilo. "Depois" fecha sem escolher — o
 * app pergunta de novo na próxima sessão com controle conectado.
 */
@Composable
fun GamepadStyleDialog(
    onStyleChosen: (GamepadStyle) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf<GamepadStyle?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.v8_gamepad_style_ask),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.v8_gamepad_style_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                for (style in GamepadStyle.entries) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = style }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(
                            selected = selected == style,
                            onClick = { selected = style }
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = stringResource(GamepadStyleStore.nameRes(style)),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(GamepadStyleStore.descriptionRes(style)),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null,
                onClick = {
                    val style = selected ?: return@TextButton
                    onStyleChosen(style)
                }
            ) { Text(stringResource(R.string.v8_gamepad_style_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.v8_gamepad_style_later))
            }
        }
    )
}
