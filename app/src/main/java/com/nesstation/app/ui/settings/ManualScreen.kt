package com.nesstation.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R

/**
 * v7: manual do usuário em português, dentro do app.
 *
 * Tela própria com seções curtas explicando cada função: biblioteca,
 * importar ROMs, mapear controles, overlay, esconder/mostrar botões,
 * filtros, formatos de tela, temas, save states, cheats, batalha online
 * e as demais funções. Acessível em Configurações → "Ajuda" → "Manual
 * do usuário" (rota Routes.MANUAL).
 *
 * As cores vêm do MaterialTheme.colorScheme, então o manual acompanha
 * todos os temas (atual, Moderno e Moderno AMOLED) sem ramificação
 * própria: fundo, cartões e textos usam as cores do tema ativo.
 */
@Composable
fun ManualScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val sections = listOf(
        R.string.v7_manual_library_title to R.string.v7_manual_library_body,
        R.string.v7_manual_import_title to R.string.v7_manual_import_body,
        R.string.v7_manual_gamepad_title to R.string.v7_manual_gamepad_body,
        R.string.v7_manual_overlay_title to R.string.v7_manual_overlay_body,
        R.string.v7_manual_hide_title to R.string.v7_manual_hide_body,
        R.string.v7_manual_filters_title to R.string.v7_manual_filters_body,
        R.string.v7_manual_screen_title to R.string.v7_manual_screen_body,
        R.string.v7_manual_themes_title to R.string.v7_manual_themes_body,
        R.string.v7_manual_savestate_title to R.string.v7_manual_savestate_body,
        R.string.v7_manual_cheats_title to R.string.v7_manual_cheats_body,
        R.string.v7_manual_netplay_title to R.string.v7_manual_netplay_body,
        R.string.v7_manual_icons_title to R.string.v7_manual_icons_body,
        R.string.v7_manual_background_title to R.string.v7_manual_background_body,
        R.string.v7_manual_fg_title to R.string.v7_manual_fg_body,
        R.string.v7_manual_turnip_title to R.string.v7_manual_turnip_body,
        R.string.v7_manual_ach_title to R.string.v7_manual_ach_body,
        R.string.v7_manual_backup_title to R.string.v7_manual_backup_body,
        R.string.v7_manual_record_title to R.string.v7_manual_record_body,
        R.string.v7_manual_layout_title to R.string.v7_manual_layout_body,
        R.string.v7_manual_bios_title to R.string.v7_manual_bios_body,
        R.string.v7_manual_profiles_title to R.string.v7_manual_profiles_body,
        R.string.v7_manual_macros_title to R.string.v7_manual_macros_body,
        R.string.v7_manual_scope_title to R.string.v7_manual_scope_body,
        R.string.v7_manual_rewind_title to R.string.v7_manual_rewind_body,
        R.string.v7_manual_archive_title to R.string.v7_manual_archive_body,
        R.string.v7_manual_keyboard_title to R.string.v7_manual_keyboard_body,
        R.string.v7_manual_j2me_title to R.string.v7_manual_j2me_body,
        R.string.v8_manual_cores_title to R.string.v8_manual_cores_body,
        R.string.v7_manual_more_title to R.string.v7_manual_more_body
    )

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
                context.getString(R.string.v7_manual_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    context.getString(R.string.v7_manual_intro),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            items(sections) { section: Pair<Int, Int> ->
                val titleRes = section.first
                val bodyRes = section.second
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        context.getString(titleRes),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        context.getString(bodyRes),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
            item { Spacer(Modifier.size(16.dp)) }
        }
    }
}
