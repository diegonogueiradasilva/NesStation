package com.nesstation.app.core.storage

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup completo e exportação de configurações — v7.
 *
 * Tudo em um único arquivo `.zip` (via seletor de arquivos do sistema),
 * com um manifesto JSON (`nesstation-backup.json`) como primeira entrada:
 * `{"magic":"nesstation-backup","version":1,"kind":"FULL"|"SETTINGS",
 * "createdAt":<epoch ms>,"entries":[...]}`.
 *
 * - [BackupKind.FULL]: preferências + DataStore + banco da biblioteca +
 *   saves (`saves/`: states, miniaturas, `.srm`/`.sav`) + cheats +
 *   savestates do DraStic + SAVEDATA do PSP + saves de usuário do
 *   Switch (`eden/nand/user/save/` — o mesmo diretório que o painel de
 *   configurações do núcleo Eden já exporta sozinho).
 * - [BackupKind.SETTINGS]: só preferências + DataStore — é o "exportar
 *   todas as configurações de uma vez" (mapeamentos de gamepad, modos de
 *   ícone e nomes editados, temas, filtros e o resto das preferências,
 *   que vivem em SharedPreferences/DataStore).
 *
 * Os arquivos de preferência/DataStore são copiados como bytes opacos
 * (o DataStore é protobuf binário) — o restore só é válido para este
 * mesmo app. Como o DataStore e o SharedPreferences mantêm cache em
 * memória, **todo restore exige reiniciar o app** ([restartApp]) antes
 * de qualquer nova leitura/escrita; a UI mostra o diálogo de reinício.
 *
 * O restore é feito em duas fases: tudo é extraído para um diretório de
 * staging e validado (manifesto + magic + versão), e só então aplicado.
 * Antes de aplicar, o estado atual é salvo num zip de rollback no cache;
 * se a aplicação falhar no meio, o rollback é reaplicado (best effort).
 *
 * FORA do backup (de propósito, com o motivo):
 *   - `covers/`, `icons/`, `romcache/`, `cover_index/`: cache
 *     re-baixável/regenerável (capas e ícones).
 *   - `azahar/` (3DS: sdmc/NAND), `ishiiruka/user` (GC/Wii),
 *     `eden/` (exceto `nand/user/save/`, que entra), `cemu/` (NAND/mlc),
 *     `PSP/` (exceto SAVEDATA): dados internos dos núcleos, com arquivos
 *     de sistema e caches que podem passar de centenas de MB — incluir
 *     tudo estouraria o backup e poderia restaurar estado inconsistente
 *     entre versões de núcleo. Para o Switch, o painel de configurações
 *     do núcleo Eden já tem export/import próprio do mesmo diretório
 *     (`eden/nand/user/save/`), que também entra no backup completo.
 *   - `roms/`, `battle_roms/`, `dc_cd/`, `dc_cd_file/`: ROMs e arquivos
 *     de jogo (não são saves nem configurações).
 *   - `PSP/` (memstick): só `PSP/SAVEDATA` entra (saves do PSP).
 */
object BackupManager {

    const val BACKUP_MAGIC = "nesstation-backup"
    const val BACKUP_VERSION = 1
    const val MANIFEST_NAME = "nesstation-backup.json"

    /** Arquivos individuais maiores que isso são pulados no backup. */
    private const val MAX_SINGLE_FILE_BYTES = 512L * 1024 * 1024

    enum class BackupKind { FULL, SETTINGS }

    data class BackupInfo(
        val kind: BackupKind,
        val createdAt: Long,
        val entries: Int,
        val bytes: Long,
        val skippedFiles: Int = 0
    )

    data class RestoreResult(
        val ok: Boolean,
        val kind: BackupKind?,
        val entriesRestored: Int,
        val error: String?
    )

    /** Nome sugerido para o arquivo no seletor do sistema. */
    fun suggestedFileName(kind: BackupKind): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return if (kind == BackupKind.FULL) {
            "nesstation-backup-$stamp.zip"
        } else {
            "nesstation-settings-$stamp.zip"
        }
    }

    // -- Criação ------------------------------------------------------------

    /**
     * Escreve o backup em [out] e devolve o resumo. Não fecha [out]
     * (quem abriu o stream pelo seletor é responsável por ele).
     */
    fun createBackup(context: Context, kind: BackupKind, out: OutputStream): BackupInfo {
        val groups = collectGroups(context, kind)
        val entries = ArrayList<String>()
        var skipped = 0
        // Duas passagens: primeiro lista as entradas (para o manifesto),
        // depois escreve os arquivos.
        for ((name, dir) in groups) {
            val prefix = "$name/"
            dir.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    if (file.length() > MAX_SINGLE_FILE_BYTES) {
                        skipped++
                    } else {
                        entries.add(prefix + file.relativeTo(dir).path.replace(File.separatorChar, '/'))
                    }
                }
        }
        var totalBytes = 0L
        ZipOutputStream(out).use { zip ->
            val manifest = JSONObject().apply {
                put("magic", BACKUP_MAGIC)
                put("version", BACKUP_VERSION)
                put("kind", kind.name)
                put("createdAt", System.currentTimeMillis())
                put("entries", JSONArray(entries))
            }
            zip.putNextEntry(ZipEntry(MANIFEST_NAME))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for ((groupName, dir) in groups) {
                val prefix = "$groupName/"
                dir.walkTopDown()
                    .filter { it.isFile && it.length() <= MAX_SINGLE_FILE_BYTES }
                    .forEach { file ->
                        val name = prefix + file.relativeTo(dir).path.replace(File.separatorChar, '/')
                        zip.putNextEntry(ZipEntry(name))
                        FileInputStream(file).use { input -> totalBytes += input.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
        }
        return BackupInfo(kind, System.currentTimeMillis(), entries.size, totalBytes, skipped)
    }

    // -- Leitura do manifesto (para o diálogo de confirmação) ---------------

    /** Lê só o manifesto de um backup, sem extrair nada. Null se inválido. */
    fun peekBackup(input: InputStream): BackupInfo? {
        return try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == MANIFEST_NAME) {
                        val text = zip.readBytes().toString(Charsets.UTF_8)
                        val obj = JSONObject(text)
                        if (obj.optString("magic") != BACKUP_MAGIC) return null
                        if (obj.optInt("version", 0) > BACKUP_VERSION) return null
                        val kind = try {
                            BackupKind.valueOf(obj.optString("kind", ""))
                        } catch (_: IllegalArgumentException) {
                            return null
                        }
                        val count = obj.optJSONArray("entries")?.length() ?: 0
                        return BackupInfo(kind, obj.optLong("createdAt", 0L), count, 0L)
                    }
                    entry = zip.nextEntry
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    // -- Restauração ----------------------------------------------------------

    /**
     * Restaura um backup: valida o manifesto, extrai para staging,
     * salva um rollback do estado atual e aplica. Devolve o resultado;
     * em caso de sucesso o chamador deve mostrar o diálogo de reinício
     * e chamar [restartApp] — nunca continue usando o app sem reiniciar.
     */
    fun restoreBackup(context: Context, input: InputStream): RestoreResult {
        val stageDir = File(context.cacheDir, "v7_restore_stage")
        val rollbackFile = File(context.cacheDir, "v7_rollback_${System.currentTimeMillis()}.zip")
        try {
            stageDir.deleteRecursively()
            stageDir.mkdirs()
            var manifest: JSONObject? = null
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    // Proteção contra zip-slip.
                    if (!name.contains("..") && !name.startsWith("/")) {
                        if (name == MANIFEST_NAME) {
                            manifest = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        } else {
                            val dest = File(stageDir, name)
                            dest.parentFile?.mkdirs()
                            FileOutputStream(dest).use { out -> zip.copyTo(out) }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            val info = manifest ?: return RestoreResult(false, null, 0, "invalid")
            if (info.optString("magic") != BACKUP_MAGIC) {
                return RestoreResult(false, null, 0, "invalid")
            }
            if (info.optInt("version", 0) > BACKUP_VERSION) {
                return RestoreResult(false, null, 0, "invalid")
            }
            val kind = try {
                BackupKind.valueOf(info.optString("kind", ""))
            } catch (_: IllegalArgumentException) {
                return RestoreResult(false, null, 0, "invalid")
            }
            // Snapshot de rollback do estado atual (mesmos grupos do backup).
            try {
                FileOutputStream(rollbackFile).use { out ->
                    createBackup(context, kind, out)
                }
            } catch (_: Throwable) {
                // Rollback é best effort; a restauração continua.
                rollbackFile.delete()
            }
            var restored = 0
            try {
                restored = applyStaged(context, stageDir, kind)
            } catch (t: Throwable) {
                // Tenta desfazer com o rollback; mesmo que falhe, reporta.
                try {
                    if (rollbackFile.exists()) {
                        FileInputStream(rollbackFile).use { rollbackIn ->
                            restoreBackupInternal(context, rollbackIn)
                        }
                    }
                } catch (_: Throwable) {
                }
                return RestoreResult(false, kind, restored, t.message ?: "apply_failed")
            }
            return RestoreResult(true, kind, restored, null)
        } catch (t: Throwable) {
            return RestoreResult(false, null, 0, t.message ?: "restore_failed")
        } finally {
            try {
                stageDir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    /** Reaplica um zip de backup/rollback já validado (uso interno). */
    private fun restoreBackupInternal(context: Context, input: InputStream): Int {
        val stageDir = File(context.cacheDir, "v7_restore_stage2")
        try {
            stageDir.deleteRecursively()
            stageDir.mkdirs()
            var kind = BackupKind.FULL
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!name.contains("..") && !name.startsWith("/")) {
                        if (name == MANIFEST_NAME) {
                            val obj = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                            kind = BackupKind.valueOf(obj.optString("kind", "FULL"))
                        } else {
                            val dest = File(stageDir, name)
                            dest.parentFile?.mkdirs()
                            FileOutputStream(dest).use { out -> zip.copyTo(out) }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            return applyStaged(context, stageDir, kind)
        } finally {
            try {
                stageDir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Aplica os arquivos do staging nos destinos reais. Semântica de
     * substituição total por grupo: o conteúdo atual do grupo é apagado
     * antes de copiar o do backup (para não sobrar chave/arquivo velho).
     */
    private fun applyStaged(context: Context, stageDir: File, kind: BackupKind): Int {
        // No restore, os diretórios de destino podem não existir ainda
        // (ex.: sem cheats salvos) — eles são criados ao aplicar.
        val groups = collectGroups(context, kind, requireExisting = false)
        var restored = 0
        for ((groupName, targetDir) in groups) {
            val staged = File(stageDir, groupName)
            if (!staged.isDirectory) continue
            // Apaga o conteúdo atual do grupo (não o diretório em si).
            targetDir.mkdirs()
            targetDir.listFiles()?.forEach { child ->
                try {
                    child.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
            staged.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    val rel = file.relativeTo(staged)
                    val dest = File(targetDir, rel.path)
                    dest.parentFile?.mkdirs()
                    file.copyTo(dest, overwrite = true)
                    restored++
                }
        }
        return restored
    }

    // -- Grupos de arquivos ---------------------------------------------------

    /**
     * Cada grupo: (nome dentro do staging e prefixo no zip, diretório real).
     * O nome do grupo no zip é o mesmo do staging, para o restore saber
     * para onde vai cada arquivo.
     */
    private fun collectGroups(
        context: Context,
        kind: BackupKind,
        requireExisting: Boolean = true
    ): List<Pair<String, File>> {
        val sharedPrefs = File(context.applicationInfo.dataDir, "shared_prefs")
        val datastore = File(context.filesDir, "datastore")
        val groups = ArrayList<Pair<String, File>>()
        groups.add("prefs" to sharedPrefs)
        groups.add("datastore" to datastore)
        if (kind == BackupKind.FULL) {
            groups.add("databases" to File(context.applicationInfo.dataDir, "databases"))
            groups.add("saves" to File(context.filesDir, "saves"))
            groups.add("cheats" to File(context.filesDir, "cheats"))
            groups.add("drastic-states" to File(context.filesDir, "drastic/user/savestates"))
            groups.add("eden-saves" to File(context.filesDir, "eden/nand/user/save"))
            val pspSavedata = context.getExternalFilesDir(null)
                ?.let { File(it, "PSP/SAVEDATA") }
            if (pspSavedata != null) {
                groups.add("psp-savedata" to pspSavedata)
            }
        }
        return if (requireExisting) {
            groups.filter { (_, dir) -> dir.isDirectory }
        } else {
            groups
        }
    }

    // -- Reinício ---------------------------------------------------------------

    /**
     * Reinicia o app (mesmo padrão do EmulatorScreen.restartAppToOpenGame).
     * Chamar logo após um restore bem-sucedido: o DataStore e o
     * SharedPreferences em memória ficariam obsoletos sem o reinício.
     */
    fun restartApp(context: Context) {
        try {
            val intent = context.packageManager
                .getLaunchIntentForPackage(context.packageName)
            if (intent != null) {
                intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                )
                context.startActivity(intent)
            }
        } catch (_: Throwable) {
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}
