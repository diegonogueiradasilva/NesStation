package com.nesstation.app.ui.battle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.battle.BattleApi
import com.nesstation.app.battle.NetplayInvite

private val InvitePrimaryText = Color(0xFF1E2A3A)
private val InviteSecondaryText = Color(0xFF4A5568)
private val InviteAccent = Color(0xFF8A7BFF)
private val InviteCardBg = Color.White.copy(alpha = 0.9f)
private val InviteDelete = Color(0xFFE74C3C)

/**
 * ★★ v7 — Tela de convite netplay + entrar com código.
 *
 * NÃO é chamada por nenhuma rota ainda: o integrador liga esta tela nas
 * rotas (ver relatório da v7 — pontos exatos em NesApp.kt e BattleScreen.kt).
 * Recebe a sala atual quando aberta de dentro de uma partida (para mostrar
 * o código e compartilhar); sem sala, mostra só "Entrar com código".
 *
 * @param room sala atual, ou null quando aberta só para entrar com código.
 * @param onOpenMatch chamado quando entrar por código dá certo — mesmo
 *   [BattleMatchArgs] que a BattleScreen passa ao abrir uma mesa.
 */
@Composable
fun NetplayInviteScreen(
    room: BattleApi.Room?,
    onBack: () -> Unit,
    onOpenMatch: (BattleMatchArgs) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var codeText: String by remember { mutableStateOf("") }
    var joining: Boolean by remember { mutableStateOf(false) }
    var joinProgress: Float? by remember { mutableStateOf<Float?>(null) }
    var joinError: String? by remember { mutableStateOf<String?>(null) }

    fun doJoin() {
        if (joining) return
        val code = NetplayInvite.normalizeCode(codeText)
        if (code.isEmpty()) {
            joinError = context.getString(R.string.v7_netplay_join_empty)
            return
        }
        joining = true
        joinError = null
        joinProgress = null
        NetplayInvite.joinByCode(
            context = context,
            rawCode = code,
            onProgress = { p -> joinProgress = p },
            onResult = { result ->
                joining = false
                joinProgress = null
                when (result) {
                    is NetplayInvite.JoinResult.Success -> {
                        onOpenMatch(
                            BattleMatchArgs(
                                roomId = result.room.id,
                                gameId = result.game.id,
                                isHost = false,
                                tcpAddr = result.tcpAddr,
                                platform = com.nesstation.app.core.model.GamePlatform.fromString(result.game.platform),
                                fileName = result.game.fileName,
                                spectate = false,
                                wantSlot = 0
                            )
                        )
                    }
                    is NetplayInvite.JoinResult.Error -> joinError = result.message
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF2F4F8))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Top
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = InvitePrimaryText)
                }
                Text(
                    stringResource(R.string.v7_netplay_invite_title),
                    color = InvitePrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
            }

            // ---- Sala atual: código + convidar ----
            if (room != null) {
                InviteCard {
                    Text(
                        stringResource(R.string.v7_netplay_invite_code),
                        color = InviteSecondaryText,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        NetplayInvite.displayCode(room.id),
                        color = InvitePrimaryText,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        room.gameTitle.ifBlank { room.gameId },
                        color = InviteSecondaryText,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { NetplayInvite.copyCode(context, room.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = InviteAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.v7_netplay_invite_copy), fontSize = 13.sp)
                        }
                        Button(
                            onClick = { NetplayInvite.shareInvite(context, room.id, room.gameTitle, room.gameId) },
                            colors = ButtonDefaults.buttonColors(containerColor = InviteAccent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.v7_netplay_invite_share), fontSize = 13.sp)
                        }
                    }
                }
            }

            // ---- Entrar com código ----
            InviteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GroupAdd, contentDescription = null, tint = InviteAccent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.v7_netplay_join_title),
                        color = InvitePrimaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { value: String -> codeText = value.uppercase().filter { ch: Char -> ch.isLetterOrDigit() } },
                    placeholder = { Text(stringResource(R.string.v7_netplay_join_hint), fontSize = 13.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = InvitePrimaryText,
                        unfocusedTextColor = InvitePrimaryText,
                        focusedBorderColor = InviteAccent,
                        unfocusedBorderColor = Color(0xFF8899AA)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { doJoin() },
                    enabled = !joining,
                    colors = ButtonDefaults.buttonColors(containerColor = InviteAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (joining) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.v7_netplay_join_button), fontSize = 14.sp)
                }
                joinProgress?.let { p ->
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { p },
                        color = InviteAccent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                joinError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(err, color = InviteDelete, fontSize = 12.sp)
                }
            }

            // ---- Rede local ----
            InviteCard {
                Text(
                    stringResource(R.string.v7_netplay_lan_title),
                    color = InvitePrimaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.v7_netplay_lan_text),
                    color = InviteSecondaryText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
private fun InviteCard(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(InviteCardBg)
            .padding(16.dp)
    ) {
        Column { content() }
    }
}

/**
 * ★★ v7 — Diálogo de convite para usar dentro da BattleMatchScreen
 * (sala de espera do anfitrião). O integrador mostra este diálogo quando o
 * usuário toca em "Convidar" na tela da partida; o código e o
 * compartilhamento usam [NetplayInvite].
 */
@Composable
fun InviteRoomDialog(
    roomId: String,
    gameTitle: String,
    gameId: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.v7_netplay_invite_title), color = InvitePrimaryText) },
        text = {
            Column {
                Text(
                    stringResource(R.string.v7_netplay_invite_code),
                    color = InviteSecondaryText,
                    fontSize = 12.sp
                )
                Text(
                    NetplayInvite.displayCode(roomId),
                    color = InvitePrimaryText,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(gameTitle, color = InviteSecondaryText, fontSize = 13.sp)
            }
        },
        containerColor = Color.White,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                NetplayInvite.shareInvite(context, roomId, gameTitle, gameId)
            }) {
                Text(stringResource(R.string.v7_netplay_invite_share), color = InviteAccent)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = {
                NetplayInvite.copyCode(context, roomId)
                onDismiss()
            }) {
                Text(stringResource(R.string.v7_netplay_invite_copy), color = InviteSecondaryText)
            }
        }
    )
}
