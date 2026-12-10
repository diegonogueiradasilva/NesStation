package com.nesstation.app.ui.emulator

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.engine.AltCoreSpec
import com.nesstation.app.core.engine.CoreRegistry
import com.nesstation.app.core.jni.AltCoreNative
import com.nesstation.app.core.jni.PsxNative
import com.nesstation.app.core.model.GamePlatform

/**
 * v8 — dual-core picker: shown the first time a game is launched on a
 * platform that offers an alternative core (same pattern as
 * NdsCorePickerDialog / N3dsCorePickerDialog).
 *
 *   - **Primary core (default)**: the v7 core, unchanged — games that
 *     already work keep working exactly as before.
 *   - **Alternative core**: a second, updated core for the same system
 *     (see [CoreRegistry]). Every app feature works on both cores
 *     (mapping, Octopus overlay, save states, cheats, rewind, FPS,
 *     filters, recording, macros, per-game profiles...); the only
 *     differences are the core's own limitations, flagged in
 *     [AltCoreSpec] and shown as warnings on the alternative card
 *     (e.g. DOSBox-SVN has no save states / rewind).
 *
 * The choice applies to this game (stored per game by the caller, same
 * session-only pattern as the NDS/3DS pickers). Netplay entry keeps the
 * primary core and never shows this dialog.
 *
 * @param onSelect "primary" for the default core, or the alt spec id.
 */
@Composable
fun V8CorePickerDialog(
    platform: GamePlatform,
    gameTitle: String,
    altSpec: AltCoreSpec,
    onSelect: (coreId: String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val primaryName = remember(platform) { CoreRegistry.primaryName(platform) }

    // The alt .so ships in jniLibs/<abi>/ for all 3 ABIs; probe defensively
    // (same pattern as the DraStic availability probe in NdsCorePickerDialog).
    val altAvailable = remember(altSpec.libFileName) {
        try {
            val ctx = AltCoreNative.appContext ?: PsxNative.appContext ?: context
            val nativeDir = ctx.applicationInfo.nativeLibraryDir
            java.io.File(nativeDir, altSpec.libFileName).exists()
        } catch (_: Throwable) {
            false
        }
    }

    // Feature warnings for the alternative card, from the spec flags.
    val altWarnings = remember(altSpec) {
        buildList {
            if (!altSpec.supportsSaveStates) add(R.string.v8_feature_save_states_no)
            if (!altSpec.supportsRamCheats) add(R.string.v8_feature_cheats_no)
            if (!altSpec.supportsNetplay) add(R.string.v8_feature_netplay_no)
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Column {
                Text(stringResource(R.string.v8_core_picker_title))
                Text(
                    text = gameTitle,
                    fontSize = 12.sp,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    stringResource(R.string.v8_core_picker_subtitle),
                    fontSize = 12.sp,
                    color = Color.Gray
                )

                V8CoreOptionCard(
                    title = primaryName,
                    subtitle = stringResource(R.string.v8_core_primary_badge),
                    description = stringResource(R.string.v8_core_primary_desc),
                    enabled = true,
                    onClick = { onSelect("primary") }
                )

                val altDescription = buildString {
                    append(altSpec.coreName)
                    append(" · ")
                    append(altSpec.source)
                    altSpec.caveatResId?.let { resId ->
                        append("\n")
                        append(context.getString(resId))
                    }
                    for (warningRes in altWarnings) {
                        append("\n⚠ ")
                        append(context.getString(warningRes))
                    }
                }
                V8CoreOptionCard(
                    title = altSpec.displayName,
                    subtitle = stringResource(R.string.v8_core_alt_badge),
                    description = if (altAvailable) {
                        altDescription
                    } else {
                        stringResource(R.string.v8_core_unavailable) +
                            "\n(" + stringResource(R.string.v8_core_primary_hint) + ")"
                    },
                    enabled = altAvailable,
                    onClick = { if (altAvailable) onSelect(altSpec.id) }
                )

                Text(
                    text = stringResource(R.string.v8_core_choose_hint),
                    fontSize = 11.sp,
                    color = Color(0xFF9AA4B2),
                    lineHeight = 15.sp
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.v8_core_cancel)) }
        }
    )
}

/** Single core option card (glass-border style, same visual language as
 *  NdsCorePickerDialog.CoreOptionCard). */
@Composable
private fun V8CoreOptionCard(
    title: String,
    subtitle: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cardBorder = if (enabled) Color(0x667FC3FF) else Color(0x33404A5A)
    val titleColor = if (enabled) Color(0xFFEAF4FF) else Color(0xFF6B7787)
    val subtitleColor = if (enabled) Color(0xFF7FC3FF) else Color(0xFF556070)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x141E2E42), Color(0x0A0E1626))
                ),
                RoundedCornerShape(14.dp)
            )
            .border(0.8.dp, cardBorder, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Core badge dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(subtitleColor, CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(title, color = titleColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(subtitle, color = subtitleColor, fontSize = 11.sp, textAlign = TextAlign.End)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            description,
            fontSize = 11.sp,
            color = if (enabled) Color(0xFFB9C4D3) else Color(0xFF59627A),
            lineHeight = 16.sp
        )
    }
}
