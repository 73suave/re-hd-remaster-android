# PROMPT PRO GPT ASTRA — HD Remaster vc9 (Chris + performance) — copiar inteiro

Astra, varredura completa numa rodada só, sem pedir probleminha por vez. Quero causa real provada por evidência, diff aplicável e critério de julgamento no log. Nada de chute vestido de certeza: separa o que o log prova, o que ele não prova e o que é inferência. Se a evidência não fechar a causa, entrega instrumentação cirúrgica que feche na próxima rodada em vez de outra classe inteira desligada.

## Projeto e aparelho

- Resident Evil HD Remaster, versão **Xbox 360**, recompilação estática para Android arm64 sobre **ReXGlue** (casca herdada do nosso Revelations 2 de 360, com muitos knobs `nacho_*` herdados — desconfia de todo default herdado).
- 61.852 funções registradas, zero unresolved. Cap nativo do jogo: **30 FPS** (360/PS4/Xbox One são 30; 60 só PC). Meta: 30 cravado sem despencar, frio.
- Aparelho: Galaxy S24 FE SM-S721B, Exynos 2400e, GPU **Xclipse 940 (RDNA3) — não é Mali**, driver **RADV** (fork Xclipse, `RADV_XCLIPSE_UF=1`, present device separado). Android 16, controle GameSir X5 Lite USB-C.
- Cenário pré-renderizado, câmera fixa, salas r105/r106 já jogáveis. Otimização aqui é quase toda CPU/submissão, GPU folga.
- **Não vou mandar exe, assets nem chave.** Trabalha com este prompt + logs anexados. Diff tem que ser aplicável nos arquivos nomeados abaixo, sem depender de asset.

## Arquivos que você pode assumir que existem (nomes reais)

- `android/app/src/main/cpp/main.cpp` — opções `Rev2Options`, leitura de `rehd-options.txt`, `rex::cvar::SetFlagByName(...)` de todos os knobs, marcador de engajamento no stderr.
- `android/app/src/main/java/com/netherfiles/rehd/MainActivity.java` — launcher WebView Mansion, writer de opções, padNav do controle.
- SDK ReXGlue vendorizado em `rexglue-sdk/` (flags em `src/graphics/flags.cpp`, render target cache Vulkan em `src/graphics/vulkan/render_target_cache.cpp`, tradutor de shader em `src/graphics/pipeline/shader/dxbc_translator.cpp`). Se a correção for no SDK, nomeia arquivo/função exatos e entrega diff unificado contra esses caminhos.

## Sintoma 1 — Chris estourado (o problema principal)

No gameplay, o Chris aparece com **pele, braço e cabeça estourados de branco** (superexposto, sem detalhe), mas o **colete verde aparece correto**, cenário pré-renderizado correto, HUD correto. Não é tela branca global, não é gamma global. Print da vc7: colete verde normal, braço/cabeça brancos. Na vc4 ele era branco gigante/sumindo; melhorou parcialmente, nunca normalizou.

Histórico provado, não repete o que já foi eliminado:

1. **vc4:** log tinha `k_16_16` não suportado **958x** no RADV. Causa provada: defaults diagnósticos herdados do Revelations 2 dropavam DXN/DXT5A e a família norm16 inteira (`sys_norm16_drop=1`).
2. **vc5:** corrigidos os defaults (`sys_dxn=1`, `sys_dxt5a=1`, `sys_norm16_drop=0`, `sys_norm16_keep=1`). Log vc5 provou `k_16_16` **zerado** — a correção engajou. Chris continuou branco/sumindo.
3. **vc6:** log vc5 tinha 331 falhas `vertex_shader_translation_missing` no mesmo ms e 0/331 pipelines guardadas pré-compiladas (skip do marcador pulava tradução). Vc6 passou a traduzir as necessárias no skip. Chris continuou.
4. **vc7:** entrou, traduções ok, pipelines **361/361** pré-compiladas (641 descrições lidas), zero `Unsupported`/falha de shader nos logs anexados, **31 FPS a 35,5 °C** no print, logs com fps ~30,2–30,7 e ms ~33,3. Chris: colete verde ok, pele/braço/cabeça estourados.
5. **vc8 (minha regressão, assumida):** desliguei a **classe inteira** de skips de resolve/mirror/dump herdados, forçado no nativo e no writer, vencendo linha antiga na pasta:
   - `skip_dump=0` → cvar `nacho_beta13_skip_dump_on_skip_mirror=false`
   - `skip_mirror_notex=0` → `nacho_alfa13_skip_mirror_notex=false`
   - `nacho_alfa13_skip_mirror_direct=false`
   - `nacho_beta1_skip_mirror_general=false`
   - `nacho_beta1_skip_noflush=false`
   - `nacho_alfa9_direct_tex_resolve=false`
   - `clear_page_state=1` (era 0 herdado)
   - Marcador no log vc8, engajou: `vc8: resolve skips off skip_dump=0 skip_mirror_notex=0 clear_page_state=1`
   - **Resultado no aparelho: Chris continuou bugado igual e o FPS despencando.** Ou seja: a classe de skips **não era a causa do Chris** (ou não era sozinha) e desligá-la custou performance. Não propõe de novo desligar classe inteira como diagnóstico.

Outros knobs ativos nas duas versões (iguais vc7/vc8, candidatos legítimos a suspeito): `gamma_fast=0` → `gamma_render_target_as_unorm16=true`; `sys_norm16_keep=1` → `nacho_norm16_keep_norm=true` (mantém norm16 com nearest); `sys_rt_blend=1` → `nacho_rt_blend_required=true`; `vrs=2` (2x2); `texture_quality=2`; `unclipped_cpu=1` → `execute_unclipped_draw_vs_on_cpu=true`; `descriptor_reuse=1`; `async_shaders=1`; `submit_each_buffer=2`; `fifo_present=0` no arquivo de opções do aparelho; `msaa2x=0`; `video_mode=720`; `resolution_scale=1`; `fps_cap=30`.

## Sintoma 2 — FPS despencando na vc8 (restaurar seletivamente)

Números dos logs anexados, confere você mesmo linha a linha:

- **vc7:** fps amostrado 29,3–32,6 (média ~30,2), ms ~33,3, bateria 34,9–35,5 °C, `gpu_busy` 45–100 oscilando, pipelines 361/361.
- **vc8:** pipelines **372/372** (652 descrições — cresceu porque mais caminhos de resolve geraram descrições novas), fps amostrado média ~30,0 mas **mínima 22,9** e o jogador relata despencando no gameplay — média esconde o tombo, olha distribuição/pior janela, não só média.
- Contadores vc8 vs vc7 (linhas `hot=[...]`): `b13_dump_skip_s` foi a **0** (era 59–413), `b0151_dump_kept_s` a **0** (era 11–30), `fb_notex_kpx_s` a **0** (era ~991–1.748), `texloads_s` subiu (118–600 contra 79–173), thread `GPU Commands` 50–52% e `Main XThread` até 22% (era 13–16%). `pair_float_s` ~0 nas duas — minha hipótese de "RT float de iluminação ~900/s" **não se sustenta nesses logs**, corrige se eu li errado.

Quero de volta a performance da vc7 **seletivamente**: religa skip a skip o que o log prova que custou, mantendo desligado só o que tiver evidência de relação com imagem — e se nenhum tiver, religa todos e diz isso com todas as letras. Nada de manter custo por superstição.

## O que NÃO pode regredir

- **Foco do controle no launcher já corrigido na vc8:** navegação ordenada cima/baixo por todos os botões visíveis, foco inicial já no botão **JOGAR**, limiar analógico 0,5/hat 0,3, log de direcional. Na vc7 o controle não alcançava o JOGAR; na vc8 alcança. Não toca nisso.
- Tela de carregamento Mansion com contagem real arquivos→shaders→pipelines X de Y (total 0 = "Contando…", sem simulação). Pré-compilação real: 2.938 shaders únicos traduzidos, marcador persistente, pipelines guardadas pré-compiladas no skip.
- Sem flash do launcher antigo, FPS sempre visível mesmo com HUD escondido/auto-hide com GameSir, HUD dourado do design dele sem inventar por cima.
- Cap 30, mesma assinatura instala por cima, APK comprimido ao máximo (limite de link ~100 MB; vc7/vc8 têm 99.969.836 bytes — qualquer crescimento tem que ser compensado).

## O que eu quero de volta, nesta ordem

1. **Veredito do Chris com cadeia de evidência:** hipótese principal e alternativas ranqueadas, cada uma amarrada a linha de log/contador/knob concreto. Considera pelo menos, e elimina ou confirma cada um com argumento: formato/conversão da textura de pele (norm16 mantido com nearest vs conversão sRGB/unorm), gamma do render target (`gamma_render_target_as_unorm16`), blend de RT (`nacho_rt_blend_required`), specular/lightmap somando dobrado, vertex color, swizzle de canais, alpha test/blend do material do personagem, VRS 2x2 sobre o modelo, `texture_quality=2` escolhendo mip/formato errado só pro personagem. Colete verde correto + pele estourada é a pista central: o que difere entre os dois materiais/caminhos?
2. **Diff aplicável completo** (unificado, caminhos reais acima) corrigindo o Chris pela causa, não por compensação visual (nada de baixar brilho global pra disfarçar).
3. **Diff de restauração seletiva de performance** vc8→vc9, skip a skip, com o custo esperado de cada um e qual contador no log julga.
4. **Marcadores de engajamento novos** no log (padrão `vc9: ...`) pra provar no aparelho que a correção entrou em campo — já pagamos caro por correção que não engajou.
5. **Critério de julgamento:** exatamente quais linhas/contadores/print provam sucesso ou refutam cada hipótese, e o que mandar de volta se falhar.
6. Se a causa não fechar com os logs: **instrumentação mínima e cirúrgica** (contadores por formato de textura do personagem, dump de estado do draw do Chris, etc.) que feche na próxima rodada — sem build de log puro, o jogo tem que continuar jogável.

## Logs anexados (lê inteiros antes do veredito)

- vc7: `file_33_gfgb.txt` (stderr/driver, opções com `skip_dump=1 skip_mirror_notex=1`), `file_34_boot.txt` (opções, `clear_page_state=0`), `file_35_r11v.txt` (launcher/thermal, fps ~30), `file_36_pteg.txt` (pré-compilação 361), `file_37_j3xo.txt` (nativo, contadores, `hot=[GPU Commands 42–49%...]`).
- vc8: `file_43_xami.txt` (stderr com marcador `vc8: resolve skips off...`), `file_41_frsn.txt` (opções, `clear_page_state=1`, skips 0), `file_40_kd1m.txt` (launcher/thermal, mínima 22,9), `file_39_euo4.txt` e `file_42_hdjf.txt` (nativo, 372/372, contadores com dump_skip=0 e texloads altos).
- Atenção: os arquivos de launcher acumulam sessões de versões anteriores (0.2–0.8 no mesmo arquivo); separa por timestamp/versão antes de concluir. Print do Chris vc7 e relato vc8 vão junto.

Responde direto, sem enfeite: causa, diff, marcadores, critério. Se algo que eu afirmei acima estiver errado nos logs, corrige com a linha.

## Atualização vc9/vc10 (2026-12-27 23:30)
Vc9 engajou: marcador `vc9: skips vc7 on ... texture_quality=0 vrs=0`, FPS voltou 30/30,4, 33,3 ms, 35,8°, texlow_total=0, zero Unsupported/k_16_16. Chris pior/diferente: fantasma luminoso listrado. Logo mip/VRS eliminados como causa; classe skips já eliminada vc8. Vc10 Manaus: só `sys_norm16_keep=0` (norm16 nearest -> conversão SFLOAT linear), mantendo skips vc7, texture_quality=0, vrs=0, foco JOGAR. Marcador `vc10: ... sys_norm16_keep=0 norm16_float_linear=1`; log deve mostrar keep_norm=false. Julgar print + FPS. Se falhar, próximos suspeitos ranqueados: gamma RT unorm16, rt_blend, descriptor_reuse, unclipped_cpu — um por vez, sem classe inteira.
