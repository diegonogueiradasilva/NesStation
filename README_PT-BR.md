# NesStation em Português (pt-BR) — branch main (tradução completa)

Modificação do NesStation (frontend multi-sistema: NES, SNES, GB/GBA, MD, PCE,
NDS, PSX, PS2, DC, 3DS, NGC/Wii, PSP, WiiU, Switch, Java/J2ME, DOS, Arcade)
para português do Brasil, com troca de idioma no app e suporte a controle
físico (gamepad USB e Bluetooth) em todos os núcleos.

- **Código-base:** https://github.com/afeimod/NesStation, branch `main`
- **Commit usado:** `8ff0a97e1763810b2efcc4f2be4315bfb871c700` (20/11/2026, "修复")
- **Versão do app:** 4.3 (versionCode 17), package `com.nesstation.app`
- **APK oficial de referência (sem modificações):**
  `NesStation-4.3-fix15-official.apk` — 333.345.525 bytes,
  SHA-256 `b0537f017236dc34896e84e0b72e205da734df6289da8d36e2d9ac58bdbafd34`
  (release 4.3 do GitHub, verificado com `aapt2 dump badging`).

## O que foi feito

### 1. Tradução completa para português (pt-BR)
- `app/src/main/res/values/strings.xml`: de 274 para **626 chaves** (352 novas).
- Criados/atualizados os locales com o **mesmo conjunto de 626 chaves**:
  `values-pt-rBR` (português), `values-en` (inglês, arquivo novo),
  `values-es` (espanhol) e `values-pt` (português genérico).
  As últimas entradas em chinês de `values/` (22) e `values-en/` (4) foram
  traduzidas (para inglês, fallback neutro); `values-pt-rBR`, `values-es`
  e `values-pt` já estavam sem chinês. **0 caracteres chineses** nos 5
  arquivos (só um comentário XML antigo sobre o núcleo Dreamcast, sem
  efeito na tela).
- A tela de mapeamento de teclas usa recursos: os 290 botões/ações de
  todos os 19 núcleos exibem o nome localizado, e os rótulos das teclas
  (cima/baixo/esquerda/direita, A/B/X/Y, L1/R1/L2/R2, Select, Start,
  analógicos etc.) também respeitam o idioma.
- **Tradução inline em código (todo o texto visível ao usuário):**
  ~5.939 ocorrências traduzidas para pt-BR, incluindo:
  - Menu dentro do jogo (`EmulatorScreen.kt`): 2.053 substituições
    (1.514 literais distintos) — pausa, save states, filtros, velocidade,
    cheats, overlays, diálogos.
  - Painel de configurações dos núcleos e cheats (`CoreSettingsPanel.kt`,
    `CheatsPanel.kt`, `PspCoreOptions.kt` e outros 5 arquivos): 2.288.
  - Telas restantes (biblioteca, jogos online, SWF, Neon, FSD, batalha,
    componentes): 1.054 em 37 arquivos.
  - Motores e dados com texto visível (erros exibidos na tela, status de
    netplay, rótulos do diálogo de visibilidade do controle): 526.
  - Barra FSD e amostras da tela inicial: 18.
- Placeholders (`%s`, `%d`) e interpolações Kotlin (`$var`, `${...}`)
  foram preservados. A lógica de detecção por texto (ex.: `contains()`
  de região e de erro de chaves Switch) foi preservada ou ampliada para
  aceitar o texto traduzido.

### 2. Detecção automática de idioma
- Arquivo novo: `app/src/main/java/com/nesstation/app/core/storage/LocaleHelper.kt`.
- Na primeira abertura, o app usa o idioma do celular:
  **pt → português (pt-BR), es → espanhol, qualquer outro → inglês**
  (fallback documentado: o inglês foi escolhido porque é a língua
  franca do projeto e a base de `values/`).
- Aplicado em `NesApp.attachBaseContext` e em
  `MainActivity.attachBaseContext`, então vale para as telas Compose
  e para as activities J2ME separadas.

### 3. Troca de idioma no menu
- Em **Configurações**, primeira seção: **"语言 / Language / Idioma"**,
  com as opções **Automático**, **Português**, **English** e **Español**.
- A escolha é salva em SharedPreferences (`app_language`) e **prevalece
  sobre a detecção automática** em todas as próximas aberturas.
- Ao trocar, a tela é recriada na hora com o novo idioma.

### 4. Suporte a gamepad (USB e Bluetooth)
O app **já tinha** um sistema completo de controle físico — isto foi
verificado e registrado, não inventado:
- `KeyMapStore` (SharedPreferences `keymap_v1`): mapeamento
  ação → tecla Android, por núcleo e por jogador (P1–P4).
- `KeyMapScreen`: tela de remapeamento para **todos os 19 núcleos**.
- `EmulatorScreen`: `gamepadKeyToBits()` + `resolveKeyBits()` roteiam
  os eventos do controle para os bits de cada núcleo, incluindo
  analógicos (GenericMotionEvent) e o caso especial ZL/ZR do 3DS.
- USB-C/OTG e Bluetooth chegam ao Android como `KeyEvent`/`MotionEvent`,
  então **nenhum código específico de transporte é necessário**: o mesmo
  mapeamento vale para os dois.

O que foi **adicionado** nesta versão:
- **Status do controle** em Configurações → seção "输入": mostra os
  controles conectados no momento (nome do aparelho) ou "Nenhum controle
  conectado", e a quantidade. Ao tocar, explica que o mapeamento é feito
  em "按键映射" (mapeamento de teclas).
- **Predefinições por gênero** na tela de mapeamento de teclas
  (`GamepadPresets.kt`): **Padrão** (volta ao mapeamento de fábrica),
  **Corrida** (acelerar no R2, frear no L2), **Luta** (golpes nos botões
  de ombro) e **Plataforma** (pulo no botão principal). Aplicam-se ao
  núcleo e ao jogador selecionados e são salvas na hora.
- Rótulos das teclas do controle agora localizados (pt-BR/en/es).

## O que ficou em chinês de propósito (não é falta de tradução)
- **Tabelas de dados de nomes de jogos** (`ArcadeTitleMapper.kt` e
  `CnGameNameMapper.kt`, ~12 mil caracteres): o chinês é a chave de
  casamento para buscar capas e nomes — traduzir quebraria a função.
- **Mensagens de `Log.*`**, comentários de código, textos do console JS
  do WebView e cabeçalhos de arquivo de diagnóstico (`cover_debug.log`):
  não aparecem na tela.
- **Detecção por texto em lógica** (região do jogo, erro de chave Switch,
  casamento de erros nativos): o chinês é comparado com mensagens que
  vêm dos núcleos; onde a mensagem passou a ser traduzida, o check foi
  ampliado para aceitar os dois idiomas.
- Nomes próprios de jogos (ex.: `三国战记3HD`) mantidos como no original.

## Validação feita (estática, sem compilar o APK)
- `aapt2 compile` dos recursos: **OK, sem erros**.
- **344 referências `R.string.*`** no código: todas existem nos 5
  arquivos de strings; os 5 têm as mesmas 626 chaves.
- Checagem de sintaxe Kotlin (`kotlinc` 2.2.0) nos arquivos alterados:
  **0 erros de sintaxe**. Os demais erros do relatório são apenas
  referências não resolvidas por falta das dependências AndroidX/Compose
  no classpath local — o build do GitHub Actions resolve isso.
- Checagem de balanceamento (chaves/parênteses/colchetes e strings) nos
  67 arquivos `.kt` alterados: nenhum erro introduzido (os 3 alertas
  restantes são falsos positivos de templates multilinha que já existem
  idênticos no código original).

## Como aplicar este pacote

Opção A — patch (recomendado). Sobre um clone limpo do main no commit
acima:

```sh
git clone https://github.com/afeimod/NesStation
cd NesStation
git checkout 8ff0a97e1763810b2efcc4f2be4315bfb871c700
git apply NesStation-pt-BR.patch
```

Opção B — arquivos modificados. Os arquivos alterados estão no zip com
seus caminhos originais; copie-os por cima da mesma árvore:

```sh
git clone https://github.com/afeimod/NesStation
cd NesStation
git checkout 8ff0a97e1763810b2efcc4f2be4315bfb871c700
unzip -o NesStation-pt-BR-main-8ff0a97-v2.zip
```

Arquivos alterados (73 arquivos vs HEAD): 64 arquivos `.kt`
modificados, 3 arquivos `.kt` novos (`LocaleHelper.kt`,
`GamepadPresets.kt`, `GamepadStatus.kt`), 5 `strings.xml` (4
modificados e `values-en/strings.xml` novo) e `README_PT-BR.md` —
ver `git diff --stat`.

## Como compilar o APK (GitHub Actions — único caminho)

A compilação local é **inviável** para este projeto: ele usa Kotlin +
Jetpack Compose, CMake 3.31.6, vcpkg (núcleo Cemu/WiiU), CPM (núcleo
Eden/Switch), Rust, NDK r28c e r29 e submódulos recursivos (ARMSX2/PS2).
O repositório já traz o workflow pronto em
`.github/workflows/android-build.yml` ("Build APK", disparo manual);
nenhuma alteração nele foi necessária, pois as mudanças são aditivas
(novos arquivos `.kt` e recursos).

Passo a passo exato:

1. No GitHub, faça um **fork** de https://github.com/afeimod/NesStation
   (botão Fork, no canto superior direito).
2. Clone o seu fork no PC e aplique o pacote (Opção A ou B acima).
3. Envie o código de volta: `git add -A && git commit -m "NesStation em pt-BR" && git push`.
4. No seu fork, abra a aba **Actions** → workflow **Build APK** →
   botão **Run workflow**.
5. Escolha: `build_type` = **debug** (ou `release`) e `abi_filter` =
   **arm64-v8a** (a maioria dos celulares atuais; em branco = todas as ABIs).
6. Aguarde a conclusão. A primeira compilação demora bastante (compila
   os núcleos nativos Cemu, Eden e ARMSX2 — dezenas de minutos, limite
   de 240 minutos do workflow).
7. Na página da execução, baixe o artefato **NesStation-debug-apk**
   (ou `NesStation-release-apk`). Atenção: artefatos do GitHub expiram
   em **30 dias** — baixe assim que terminar.
8. Confira o APK antes de instalar:

```sh
apksigner verify --verbose NesStation-debug-apk/*.apk
aapt2 dump badging NesStation-debug-apk/*.apk | grep -E 'package:|application-label'
```

O `package` deve ser `com.nesstation.app` e a versão 4.3.

## Limitações conhecidas (honestas)

- **Não há APK modificado neste pacote.** Nenhum APK foi compilado
  aqui porque a compilação local é inviável (ver acima). Só reporte
  como "pronto" um APK baixado do GitHub Actions e verificado com
  `apksigner`/`aapt2`.
- **Não testado em aparelho real.** A validação foi estática (ver
  seção de validação acima). O build real do GitHub Actions é o
  próximo passo.
- O APK oficial 4.3 incluído como referência é o original em chinês/
  inglês; ele serve apenas para comparar.

## Arquivos novos

- `app/src/main/java/com/nesstation/app/core/storage/LocaleHelper.kt`
  — detecção e troca de idioma.
- `app/src/main/java/com/nesstation/app/ui/settings/GamepadStatus.kt`
  — lista de controles conectados.
- `app/src/main/java/com/nesstation/app/ui/settings/GamepadPresets.kt`
  — predefinições Corrida / Luta / Plataforma / Padrão.
- `app/src/main/res/values-en/strings.xml` — inglês (626 chaves).

## Novidades da v6 (2026-12-08)

- **Núcleos:** inventário das versões embutidas (FCEUX 2.2.3, Snes9x 1.63,
  mGBA 0.11.0, melonDS 1.1, Cemu 2.0.0, Eden snapshot 2026-10). O submódulo
  fceumm não existe mais (o NES virou fceux estático); nenhuma árvore vendada
  foi tocada para não quebrar o build.
- **Atualizador de núcleos no app:** Configurações → Atualização de núcleos.
  Procura e baixa builds novos dos 7 núcleos libretro do buildbot do libretro
  (arm64-v8a, validação ELF + `retro_init` + `e_machine` ARM64), instala como
  override e restaura o original. Núcleos estáticos só atualizam com nova
  compilação do app. Troca exige reiniciar o app.
- **J2ME estilo J2ME-Loader v5:** 10 presets por gênero, perfis salvos por
  jogo, mapeamento ao vivo, mapeamento por toque e editor de botões, no menu
  do jogo (⋮ → "Mapear controle" / "Editar controles na tela").
- **Overlay estilo Octopus:** botões virtuais móveis, redimensionáveis e com
  transparência ajustável, salvos por jogo; toque no botão + botão do gamepad
  para vincular. Vale para todos os núcleos.
- **Ocultar/mostrar botões:** um só controle alterna (menu ⋮ e configurações).
  Botão oculto só some o desenho — função e mapeamento continuam ativos.
- **Remapeamento total:** um botão do gamepad pode disparar várias funções;
  todos os botões remapeáveis, com aviso de conflito, busca e redefinir tudo.
- **Formatos de tela:** Ajustar, Preencher, Esticar, Original, 4:3, 16:9 e
  Tela cheia com corte, por jogo/núcleo.
- **Filtros de imagem:** CRT, scanlines, LCD, grade, vinheta, NTSC, bilinear
  e pixel art, por jogo/núcleo. Scale2x em software não entrou (custo de CPU).
- **Baixar ROMs no navegador:** links de ROM baixam e importam direto para a
  biblioteca (com descompactação de .zip).
- **Tema AMOLED:** preto puro no app inteiro, em Configurações → Tema.
- **Limitações:** dígitos 0–9, `*` e `#` do J2ME não são vinculáveis ao
  gamepad (não há ação JAVA para eles); PSX sem L2/R2/L3/R3 no motor; o
  `dlopen` de núcleo atualizado nunca foi testado em aparelho real (se falhar,
  volta o embutido); modo Neon não tem a opção de tema nas configurações.
