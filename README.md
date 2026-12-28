# Resident Evil HD Remaster — Android (recompilação estática)

Recompilação estática da versão de Xbox 360 de Resident Evil HD Remaster para Android arm64, sobre ReXGlue. Repositório privado de desenvolvimento.

Créditos: **73suave** (GitHub @73suave, Instagram @73suave_, YouTube @73suave).

Estado: **Beta 1.0 vc27 Mali**. No Galaxy S24 FE (Xclipse 940/RADV), gameplay a 30,4–30,6 FPS, cap nativo do jogo, iluminação e geometria dos personagens corrigidas. No Xiaomi MT6897 (Mali-G615 MC6/MaliSX2), a vc26 entrava e o título cravava 30 FPS, mas cenas pesadas/gameplay caíam para 8–10 FPS e 3,9 FPS no pior trecho; a vc27 ataca resolve/EDRAM/barriers/submit/memória/cache só na Mali/ARM e aguarda teste físico no mesmo aparelho e regressão na Xclipse.

Este repositório contém somente código-fonte textual e configuração. Não contém executável/XEX, assets do jogo, APK, drivers binários, arte binária do launcher/ícones nem chave de assinatura. O código gerado da recompilação (`generated/`) é regenerado localmente a partir da cópia do jogo do desenvolvedor com `rehd_config.toml`/`rehd_manifest.toml`; o SDK ReXGlue é externo e recebe os patches de `tools/patch_rexglue.py` (ver `android/patches/README.md`).
