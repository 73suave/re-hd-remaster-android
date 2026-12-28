# PROMPT ASTRA VC18 — geometria restante, resolução sem logs novos

Astra, vc17 fallback testado. Não queremos mais logs/instrumentação — resolução logo, cadeia inteira numa rodada.

Provado log único vc17 fallback: `vc17: requested=raster std140=1 index24=1 vs_bounds=1`, `vc17: pipeline route=raster cull_back=0 depth_clamp=1 z=ge_write`, `vc16: requested=ssbo` (fallback vc16 removido), `vc15: exp_fix=1 edge_requested=0`, `vc13: rebind=1 fresh=0 driver=system`. FPS 30,4–30,7 ft 33,3ms, zero Unsupported. Chris metade e some em alguns lugares igual; cutscene Barry/Wesker/Jill metade de baixo, Chris metade de cima pra baixo.

Eliminados com prova, não repetir: iluminação/expoente vc15 resolvido; vc16 principal SSBO e fallback OpImageFetch (tabela bones slot16); vc17 principal guest (índice24/std140/bounds, cull_back/depth_clamp guest) e fallback raster (cull_back=0 depth_clamp=1); norm16, skips, mip/VRS, coerência memória, descriptors/fallback fresh, cache antigo.

Quero patch vc18 sobre vc17 corrigindo causa restante da geometria em cadeia: vertex fetch/formato posição restantes, skinning/bones constantes além tabela, clipping frustum/near-far, viewport/scissor, depth test/write/bias, culling winding, index buffer, primitive restart, tessellation, unclipped_cpu, occlusion. Principal+fallback mesmo patch, marcadores engajamento, critério todos inteiros todas posições/cutscenes + 30 FPS.

Preservar expoente vc15, skips vc9, Samsung/RADV, cap30, pré-compilação 2938, Mansion V3 HUD/launcher/foco JOGAR/FPS, log único rehd-log.txt. Sem exe/assets/chave, sem captura nova.
