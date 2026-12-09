package com.nesstation.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.storage.GameProfile
import com.nesstation.app.core.storage.GameProfileStore
import com.nesstation.app.core.storage.JavaGameStore
import com.nesstation.app.core.storage.PadLayoutStore
import com.nesstation.app.core.storage.RomStore
import com.nesstation.app.core.storage.overlayThemeGet

/**
 * ★★ v7: Perfis de configuração por jogo ★★
 *
 * Editor ([GameProfileScreen]) e lista ([GameProfilesScreen]) dos perfis.
 * Cada perfil guarda overrides de vídeo/velocidade/overlay para UM jogo
 * (ver [GameProfile]): campo null = "usar o padrão global". Toda mudança
 * salva na hora; zerar todos os campos (ou o botão "Voltar ao padrão
 * global") apaga o perfil.
 *
 * A aplicação automática na abertura do jogo é feita em EmulatorScreen
 * (não editada aqui) — ver o relatório v7 para os pontos exatos de
 * integração. Rotas sugeridas (a ligar no NesApp):
 *  - "game_profiles" → [GameProfilesScreen]
 *  - "game_profile/{gameId}" → [GameProfileScreen]
 */

object GameProfileRoutes {
    const val LIST = "game_profiles"
    const val EDIT = "game_profile/{gameId}"
    fun edit(gameId: String): String = "game_profile/$gameId"
}

private fun loadGameById(ctx: android.content.Context, gameId: String): GameEntry? {
    val all = try {
        RomStore.loadAll(ctx) + JavaGameStore.loadAll(ctx)
    } catch (_: Exception) {
        emptyList()
    }
    return all.firstOrNull { it.id == gameId }
}

@Composable
fun GameProfileScreen(gameId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val game = remember(gameId) { loadGameById(context, gameId) }

    if (game == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    context.getString(R.string.v7_profile_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                context.getString(R.string.v7_profile_not_found),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        return
    }

    val globalLayout = remember(game) { PadLayoutStore.load(context, game.platform) }
    var profile by remember(gameId) {
        mutableStateOf(GameProfileStore.load(context, gameId) ?: GameProfile())
    }

    fun update(next: GameProfile) {
        profile = next
        GameProfileStore.save(context, gameId, next)
    }

    fun globalLabel(globalValue: String): String =
        context.getString(R.string.v7_profile_global_value, globalValue)

    fun globalFirst(globalValue: String, values: List<String>): List<Pair<String?, String>> =
        listOf<Pair<String?, String>>(null to globalLabel(globalValue)) +
            values.map { it to it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.size(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    game.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    game.platform.displayName + " · " +
                        if (profile.isEmpty()) context.getString(R.string.v7_profile_using_global)
                        else context.getString(R.string.v7_profile_using_custom),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text(
                    context.getString(R.string.v7_profile_note),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_scale),
                    selectedLabel = profile.videoScale ?: globalLabel(globalLayout.videoScale),
                    options = globalFirst(
                        globalLayout.videoScale,
                        listOf("stretch", "4:3", "8:7", "16:9", "custom")
                    ),
                    onSelect = { update(profile.copy(videoScale = it)) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_aspect),
                    selectedLabel = profile.aspectRatio ?: globalLabel(globalLayout.aspectRatio),
                    options = globalFirst(
                        globalLayout.aspectRatio,
                        listOf("4:3", "16:9", "8:7", "2:3", "3:2", "auto", "uncorrected", "ntsc", "pal")
                    ),
                    onSelect = { update(profile.copy(aspectRatio = it)) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_fit),
                    selectedLabel = profile.screenFitMode ?: globalLabel(globalLayout.screenFitMode),
                    options = globalFirst(
                        globalLayout.screenFitMode,
                        listOf("fit", "fill", "stretch", "original", "4:3", "16:9", "full_cut")
                    ),
                    onSelect = { update(profile.copy(screenFitMode = it)) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_filter),
                    selectedLabel = profile.videoFilter ?: globalLabel(globalLayout.videoFilter),
                    options = globalFirst(
                        globalLayout.videoFilter,
                        listOf("none", "scanline", "crt", "dot", "xbr", "hq2x", "hq4x", "xbr_dot", "4xbr", "4xbr_dot")
                    ),
                    onSelect = { update(profile.copy(videoFilter = it)) }
                )
            }
            item {
                val ffOptions = listOf<Pair<String?, String>>(
                    null to context.getString(
                        R.string.v7_profile_global_value,
                        context.getString(R.string.v7_profile_ff_off)
                    )
                ) + listOf("2", "4", "6", "8", "16").map { it to "$it×" }
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_ff),
                    selectedLabel = profile.fastForwardSpeed?.let { "${it}×" }
                        ?: context.getString(
                            R.string.v7_profile_global_value,
                            context.getString(R.string.v7_profile_ff_off)
                        ),
                    options = ffOptions,
                    onSelect = { update(profile.copy(fastForwardSpeed = it?.toIntOrNull())) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_region),
                    selectedLabel = profile.region ?: globalLabel(globalLayout.region),
                    options = globalFirst(
                        globalLayout.region,
                        listOf("Auto", "NTSC", "PAL", "Dendy")
                    ),
                    onSelect = { update(profile.copy(region = it)) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_overclock),
                    selectedLabel = profile.overclocking ?: globalLabel(globalLayout.overclocking),
                    options = globalFirst(
                        globalLayout.overclocking,
                        listOf("disabled", "2x-Postrender", "2x-VBlank")
                    ),
                    onSelect = { update(profile.copy(overclocking = it)) }
                )
            }
            item {
                ProfileDropdown(
                    label = context.getString(R.string.v7_profile_field_orientation),
                    selectedLabel = profile.screenOrientation ?: globalLabel(globalLayout.screenOrientation),
                    options = globalFirst(
                        globalLayout.screenOrientation,
                        listOf("sensor", "landscape", "portrait")
                    ),
                    onSelect = { update(profile.copy(screenOrientation = it)) }
                )
            }
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(
                        context.getString(R.string.v7_profile_field_overlay),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (profile.overlayThemeJson != null) context.getString(R.string.v7_profile_overlay_custom)
                        else context.getString(R.string.v7_profile_overlay_global),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val theme = overlayThemeGet(globalLayout.overlayThemeJson, game.platform)
                            update(profile.withOverlayTheme(theme))
                            Toast.makeText(
                                context,
                                context.getString(R.string.v7_profile_saved),
                                Toast.LENGTH_SHORT
                            ).show()
                        }) {
                            Text(context.getString(R.string.v7_profile_overlay_copy))
                        }
                        if (profile.overlayThemeJson != null) {
                            OutlinedButton(onClick = {
                                update(profile.copy(overlayThemeJson = null))
                            }) {
                                Text(context.getString(R.string.v7_profile_overlay_clear))
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        update(GameProfile())
                        Toast.makeText(
                            context,
                            context.getString(R.string.v7_profile_reset_done),
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    Text(context.getString(R.string.v7_profile_reset))
                }
            }
        }
    }
}

@Composable
private fun ProfileDropdown(
    label: String,
    selectedLabel: String,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.size(4.dp))
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(selectedLabel, modifier = Modifier.weight(1f))
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { (value, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        onClick = {
                            expanded = false
                            onSelect(value)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Lista de jogos que já têm perfil personalizado (gerenciar/excluir).
 * Tocar num jogo abre o editor ([GameProfileScreen]).
 */
@Composable
fun GameProfilesScreen(onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    val context = LocalContext.current
    var ids by remember { mutableStateOf(GameProfileStore.allGameIds(context)) }
    val gamesById = remember {
        try {
            (RomStore.loadAll(context) + JavaGameStore.loadAll(context))
                .associateBy { it.id }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                context.getString(R.string.v7_profile_list_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (ids.isEmpty()) {
            Text(
                context.getString(R.string.v7_profile_list_empty),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ids.sorted()) { id ->
                    val game = gamesById[id]
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenProfile(id) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    game?.title ?: id,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    game?.platform?.displayName ?: "",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                            OutlinedButton(onClick = {
                                GameProfileStore.remove(context, id)
                                ids = ids - id
                            }) {
                                Text(context.getString(R.string.v7_profile_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}
