# Resident Evil HD Remaster — Android (recompilação estática)

Recompilação estática da versão de Xbox 360 de Resident Evil HD Remaster para Android arm64, sobre ReXGlue. Repositório privado de desenvolvimento.

Créditos: **73suave** (GitHub @netherfiles, Instagram @73suave_, YouTube @73suave).

Estado: alfa em desenvolvimento (vc9/vc10). Gameplay provado no Galaxy S24 FE (Xclipse 940/RADV) a 30 FPS, cap nativo do jogo. Problema aberto: personagem com pele/specular estourados.

Este repositório contém somente código-fonte e configuração. Não contém executável/XEX, assets do jogo, APK nem chave de assinatura. O código gerado da recompilação (generated/) é regenerado localmente a partir da cópia do jogo do desenvolvedor com `rehd_config.toml`/`rehd_manifest.toml`; o SDK ReXGlue é externo e recebe os patches de `tools/patch_rexglue.py` (ver `android/patches/README.md`). Arte binária do launcher/ícones não está incluída neste snapshot.
