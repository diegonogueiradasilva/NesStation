package com.nesstation.app.core.storage

import android.content.Context
import android.net.Uri
import com.nesstation.app.core.model.GamePlatform
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * ★★ v7: Gerenciador de BIOS — catálogo + verificação + importação ★★
 *
 * O que este arquivo faz (e o que NÃO faz):
 *  - Lista, para cada sistema, quais arquivos de BIOS o núcleo espera, em
 *    qual pasta do app eles devem ficar e se já estão presentes e válidos.
 *  - Verifica por existência e, quando o hash MD5 canônico do arquivo é
 *    conhecido (fontes públicas: wiki Batocera / libretro Lakka — os
 *    hashes foram conferidos em 2026-12-09), por hash; quando só o tamanho
 *    é conhecido, verifica por tamanho. Sem hash nem tamanho conhecido, a
 *    verificação é só por existência.
 *  - Importa um arquivo que o usuário já tem (seletor de arquivos do
 *    sistema) para a pasta correta, com o nome exato que o núcleo espera.
 *  - NENHUMA BIOS vem embutida no app e NADA é baixado da internet: só
 *    verificação local e cópia de arquivo do usuário.
 *
 * Pastas (todas dentro de Context.filesDir — os mesmos caminhos que
 * EmulatorScreen usa como systemDir de cada núcleo):
 *  - PSX   → <filesDir>/psx/            (PCSX-ReARMed; HLE BIOS embutido
 *                                          dispensa BIOS real)
 *  - PS2   → <filesDir>/ps2/pcsx2/bios/ (PCEE2/PCSX2 — SEM BIOS real o
 *                                          núcleo não inicia)
 *  - DC    → <filesDir>/dc/             (Flycast; HLE BIOS existe, mas
 *                                          jogos de disco/NAOMI pedem BIOS)
 *  - NDS   → <filesDir>/nds/            (melonDS; FreeBIOS embutido)
 *  - NDS/DraStic → <filesDir>/drastic/system/ (BIOS alternativa incluída
 *                                          no app via assets — só status)
 *  - MD    → <filesDir>/genesis/        (Genesis-Plus-GX; só Mega-CD)
 *  - PCE   → <filesDir>/pce/            (Geargrafx; só PCE-CD)
 *  - ARCADE→ <filesDir>/fbneo/          (FBNeo; zips de BIOS por placa)
 *  - GB/GBA→ <filesDir>/                (mGBA; gba_bios.bin na raiz)
 *  - NGC/Wii → <filesDir>/ishiiruka/sys/ (Ishiiruka; IPL/DSP opcionais)
 *
 * Sistemas sem BIOS (NES, SFC, DOS, PSP, Java, 3DS, Wii U, Switch) não
 * aparecem no catálogo — ver [NO_BIOS_PLATFORMS].
 */

/** Resultado da verificação de um arquivo de BIOS. */
enum class BiosCheck {
    /** Arquivo não existe na pasta esperada. */
    MISSING,
    /** Existe; sem hash conhecido para validar (ou tamanho confere). */
    PRESENT,
    /** Existe e o MD5 confere com o hash canônico conhecido. */
    VALID,
    /** Existe, mas o MD5 ou o tamanho difere do esperado. */
    MISMATCH
}

/** Status agregado de um sistema (grupo de arquivos). */
enum class BiosGroupStatus {
    /** Tudo que é obrigatório está presente e nada diverge. */
    OK,
    /** Falta pelo menos um arquivo obrigatório (ou o mínimo do grupo). */
    INCOMPLETE,
    /** Pelo menos um arquivo presente diverge (hash/tamanho). */
    MISMATCH
}

/**
 * Um arquivo de BIOS esperado.
 *
 * @param fileName nome exato que o núcleo procura (case-sensitive).
 * @param label rótulo curto e técnico (ex.: "PS1 · EUA · v3.0") — não é
 *   frase traduzível, por isso fica aqui e não em strings.xml.
 * @param required true = o sistema precisa DESTE arquivo (ex.: dc_boot.bin).
 * @param expectedMd5 MD5 canônico (minúsculo) quando conhecido e conferido.
 * @param alternativeMd5s outros MD5 aceitos (ex.: revisões do mesmo BIOS).
 * @param expectedSize tamanho exato em bytes quando conhecido e conferido.
 */
data class BiosFileSpec(
    val fileName: String,
    val label: String,
    val required: Boolean = false,
    val expectedMd5: String? = null,
    val alternativeMd5s: List<String> = emptyList(),
    val expectedSize: Long? = null
)

/**
 * Um sistema (núcleo) e seus arquivos de BIOS.
 *
 * @param platform plataforma (GamePlatform) do núcleo.
 * @param dirRelative pasta dentro de Context.filesDir ("" = raiz).
 * @param files arquivos esperados nesse sistema.
 * @param minRequired mínimo de arquivos do grupo que precisam estar
 *   presentes (1 = "qualquer um basta", ex.: PSX/PS2; 0 = todos opcionais).
 * @param bundled true = o app já inclui esses arquivos via assets
 *   (DraStic) — a tela mostra só o status, sem botão de importar.
 */
data class BiosSystem(
    val platform: GamePlatform,
    val dirRelative: String,
    val files: List<BiosFileSpec>,
    val minRequired: Int = 0,
    val bundled: Boolean = false
)

/** Estado verificado de um arquivo de BIOS. */
data class BiosFileState(
    val spec: BiosFileSpec,
    val file: File,
    val exists: Boolean,
    val sizeBytes: Long,
    val md5: String?,
    val md5Matches: Boolean?,
    val sizeMatches: Boolean?
) {
    val check: BiosCheck
        get() = when {
            !exists -> BiosCheck.MISSING
            md5Matches == false || sizeMatches == false -> BiosCheck.MISMATCH
            md5Matches == true -> BiosCheck.VALID
            else -> BiosCheck.PRESENT
        }
}

object BiosManager {

    /**
     * Plataformas que não precisam de BIOS (não entram no catálogo).
     * A tela mostra essa lista no rodapé para não deixar dúvida.
     */
    val NO_BIOS_PLATFORMS: List<GamePlatform> = listOf(
        GamePlatform.NES,
        GamePlatform.SFC,
        GamePlatform.DOS,
        GamePlatform.PSP,
        GamePlatform.JAVA,
        GamePlatform.N3DS,
        GamePlatform.WIIU,
        GamePlatform.NSWITCH
    )

    /**
     * Catálogo de BIOS por sistema.
     *
     * Hashes MD5 conferidos em 2026-12-09 na wiki Batocera
     * (systems:psx, add_games_bios) e na wiki libretro/Lakka (BIOSes):
     *  - PSX: scph1001 v2.0 dc2b9bf8da62ec93e868cfd29f0d067d (alt. v2.2
     *    924e392ed05558ffdb115408c263dccf), scph5500 8dd7d5296a650fac7319bce665a6a53c,
     *    scph5501 490f666e1afb15b7362b406ed1cea246, scph5502
     *    32736f17079d0b2b7024407c39bd3050, scph101 6e3735ff4c7dc899ee98981385f6f3d0,
     *    psxonpsp660 c53ca5908936d412331790f4426c6c33.
     *  - DC: dc_boot.bin e10c53c2f8b90bab96ead2d368858623, dc_flash.bin
     *    0a93f7940c455905bea6e392dfde92a4.
     *  - GBA: gba_bios.bin a860e8c0b6d573d191e4ec7db1b1e4f6, gb_bios.bin
     *    32fbbd84168d3482956eb3c5051637f5, gbc_bios.bin
     *    dbfce9db9deaa2567f6a84fde55f9680.
     * Tamanhos conferidos pelo formato (BIOS PS2 = 4 MiB; NDS bios7 = 16 KiB,
     * bios9 = 4 KiB; System Card PCE = 256 KiB). Todo o resto é só existência.
     */
    fun systems(): List<BiosSystem> = listOf(
        BiosSystem(
            platform = GamePlatform.PSX,
            dirRelative = "psx",
            minRequired = 1,
            files = listOf(
                BiosFileSpec("scph1001.bin", "PS1 · v2.0", expectedMd5 = "dc2b9bf8da62ec93e868cfd29f0d067d", alternativeMd5s = listOf("924e392ed05558ffdb115408c263dccf")),
                BiosFileSpec("scph5501.bin", "PS1 · EUA · v3.0", expectedMd5 = "490f666e1afb15b7362b406ed1cea246"),
                BiosFileSpec("scph5502.bin", "PS1 · Europa · v3.0", expectedMd5 = "32736f17079d0b2b7024407c39bd3050"),
                BiosFileSpec("scph5500.bin", "PS1 · Japão · v3.0", expectedMd5 = "8dd7d5296a650fac7319bce665a6a53c"),
                BiosFileSpec("scph101.bin", "PS1 · v4.4", expectedMd5 = "6e3735ff4c7dc899ee98981385f6f3d0"),
                BiosFileSpec("scph1000.bin", "PS1 · Japão · v2.0"),
                BiosFileSpec("scph1002.bin", "PS1 · Europa · v2.0"),
                BiosFileSpec("psxonpsp660.bin", "PS1 · extraído do PSP", expectedMd5 = "c53ca5908936d412331790f4426c6c33")
            )
        ),
        BiosSystem(
            platform = GamePlatform.PS2,
            dirRelative = "ps2/pcsx2/bios",
            minRequired = 1,
            files = listOf(
                BiosFileSpec("scph10000.bin", "PS2 · Japão", expectedSize = 4194304L),
                BiosFileSpec("scph39001.bin", "PS2 · EUA", expectedSize = 4194304L),
                BiosFileSpec("scph70004.bin", "PS2 · Europa", expectedSize = 4194304L),
                BiosFileSpec("scph77008.bin", "PS2 · EUA (slim)", expectedSize = 4194304L),
                BiosFileSpec("scph90006.bin", "PS2 · Japão (slim)", expectedSize = 4194304L)
            )
        ),
        BiosSystem(
            platform = GamePlatform.DC,
            dirRelative = "dc",
            minRequired = 1,
            files = listOf(
                BiosFileSpec("dc_boot.bin", "Dreamcast BIOS", required = true, expectedMd5 = "e10c53c2f8b90bab96ead2d368858623"),
                BiosFileSpec("dc_flash.bin", "Dreamcast flash", expectedMd5 = "0a93f7940c455905bea6e392dfde92a4"),
                BiosFileSpec("naomi.zip", "NAOMI BIOS"),
                BiosFileSpec("naomi2.zip", "NAOMI 2 BIOS"),
                BiosFileSpec("awbios.zip", "AtomisWave BIOS"),
                BiosFileSpec("f355bios.zip", "F355 BIOS"),
                BiosFileSpec("hod2bios.zip", "House of the Dead 2 BIOS"),
                BiosFileSpec("airlbios.zip", "Airline Pilots BIOS")
            )
        ),
        BiosSystem(
            platform = GamePlatform.NDS,
            dirRelative = "nds",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("bios7.bin", "NDS · ARM7 BIOS", expectedSize = 16384L),
                BiosFileSpec("bios9.bin", "NDS · ARM9 BIOS", expectedSize = 4096L),
                BiosFileSpec("firmware.bin", "NDS · firmware"),
                BiosFileSpec("dsi_bios7.bin", "DSi · ARM7 BIOS"),
                BiosFileSpec("dsi_bios9.bin", "DSi · ARM9 BIOS"),
                BiosFileSpec("dsi_firmware.bin", "DSi · firmware"),
                BiosFileSpec("dsi_nand.bin", "DSi · NAND"),
                BiosFileSpec("dsi_arm7.bin", "DSi · ARM7 binário")
            )
        ),
        BiosSystem(
            platform = GamePlatform.NDS,
            dirRelative = "drastic/system",
            minRequired = 0,
            bundled = true,
            files = listOf(
                BiosFileSpec("drastic_bios_arm7.bin", "DraStic · ARM7 BIOS"),
                BiosFileSpec("drastic_bios_arm9.bin", "DraStic · ARM9 BIOS")
            )
        ),
        BiosSystem(
            platform = GamePlatform.MD,
            dirRelative = "genesis",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("bios_CD_E.zip", "Mega-CD · Europa"),
                BiosFileSpec("bios_CD_J.zip", "Mega-CD · Japão"),
                BiosFileSpec("bios_CD_U.zip", "Mega-CD · EUA")
            )
        ),
        BiosSystem(
            platform = GamePlatform.PCE,
            dirRelative = "pce",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("syscard3.pce", "PCE-CD · System Card 3.0", expectedSize = 262144L),
                BiosFileSpec("syscard2.pce", "PCE-CD · System Card 2.0", expectedSize = 262144L),
                BiosFileSpec("syscard1.pce", "PCE-CD · System Card 1.0", expectedSize = 262144L),
                BiosFileSpec("gexpress.pce", "PCE-CD · Game Express")
            )
        ),
        BiosSystem(
            platform = GamePlatform.ARCADE,
            dirRelative = "fbneo",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("neogeo.zip", "NeoGeo BIOS"),
                BiosFileSpec("pgm.zip", "PGM BIOS"),
                BiosFileSpec("naomi.zip", "NAOMI BIOS"),
                BiosFileSpec("awbios.zip", "AtomisWave BIOS"),
                BiosFileSpec("neocdz.zip", "NeoGeo CD BIOS"),
                BiosFileSpec("cps1.zip", "CPS1 BIOS"),
                BiosFileSpec("cps2.zip", "CPS2 BIOS"),
                BiosFileSpec("stvbios.zip", "ST-V BIOS")
            )
        ),
        BiosSystem(
            platform = GamePlatform.GBA,
            dirRelative = "",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("gba_bios.bin", "GBA BIOS", expectedMd5 = "a860e8c0b6d573d191e4ec7db1b1e4f6"),
                BiosFileSpec("gb_bios.bin", "GB BIOS", expectedMd5 = "32fbbd84168d3482956eb3c5051637f5"),
                BiosFileSpec("gbc_bios.bin", "GBC BIOS", expectedMd5 = "dbfce9db9deaa2567f6a84fde55f9680")
            )
        ),
        BiosSystem(
            platform = GamePlatform.NGCWII,
            dirRelative = "ishiiruka/sys",
            minRequired = 0,
            files = listOf(
                BiosFileSpec("ipl.bin", "GameCube IPL"),
                BiosFileSpec("dsp_coef.bin", "DSP coeficientes"),
                BiosFileSpec("dsp_rom.bin", "DSP ROM")
            )
        )
    )

    /** Pasta de BIOS de um sistema (cria se não existir). */
    fun dirFor(ctx: Context, system: BiosSystem): File {
        val root = ctx.filesDir
        val dir = if (system.dirRelative.isBlank()) root else File(root, system.dirRelative)
        try { dir.mkdirs() } catch (_: Exception) { }
        return dir
    }

    /** MD5 (hex minúsculo) de um arquivo, lido em blocos. Null se falhar. */
    fun md5Of(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            FileInputStream(file).use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val bytes = digest.digest()
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                if (v < 16) sb.append('0')
                sb.append(v.toString(16))
            }
            sb.toString()
        } catch (_: Exception) {
            null
        }
    }

    /** Verifica todos os arquivos de um sistema. Chamar fora da UI thread. */
    fun checkSystem(ctx: Context, system: BiosSystem): List<BiosFileState> {
        val dir = dirFor(ctx, system)
        return system.files.map { spec ->
            val file = File(dir, spec.fileName)
            val exists = try { file.isFile && file.length() > 0 } catch (_: Exception) { false }
            val size = try { if (file.isFile) file.length() else 0L } catch (_: Exception) { 0L }
            val md5 = if (exists && (spec.expectedMd5 != null || spec.alternativeMd5s.isNotEmpty())) md5Of(file) else null
            val md5Matches = when {
                spec.expectedMd5 == null && spec.alternativeMd5s.isEmpty() -> null
                md5 == null -> null
                else -> md5.equals(spec.expectedMd5, ignoreCase = true) ||
                    spec.alternativeMd5s.any { md5.equals(it, ignoreCase = true) }
            }
            val sizeMatches = spec.expectedSize?.let { it == size }
            BiosFileState(spec, file, exists, size, md5, md5Matches, sizeMatches)
        }
    }

    /** Status agregado de um sistema a partir dos estados dos arquivos. */
    fun groupStatus(system: BiosSystem, states: List<BiosFileState>): BiosGroupStatus {
        if (states.any { it.check == BiosCheck.MISMATCH }) return BiosGroupStatus.MISMATCH
        val present = states.count { it.exists }
        if (present < system.minRequired) return BiosGroupStatus.INCOMPLETE
        if (states.any { it.spec.required && !it.exists }) return BiosGroupStatus.INCOMPLETE
        return BiosGroupStatus.OK
    }

    /**
     * Importa um arquivo escolhido pelo usuário para a pasta de BIOS do
     * sistema, com o nome exato que o núcleo espera (o nome original do
     * arquivo escolhido é ignorado — o que vale é [spec.fileName]).
     * Devolve o arquivo de destino ou lança exceção.
     */
    fun importBios(ctx: Context, uri: Uri, system: BiosSystem, spec: BiosFileSpec): File {
        val dest = File(dirFor(ctx, system), spec.fileName)
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("openInputStream returned null")
        input.use { src ->
            dest.outputStream().use { out -> src.copyTo(out) }
        }
        return dest
    }
}
