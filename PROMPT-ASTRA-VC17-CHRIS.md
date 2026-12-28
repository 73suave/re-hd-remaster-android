# PROMPT ASTRA VC17 — geometria restante, resolução sem logs novos

Astra, vc16 principal SSBO e fallback image testados, Chris metade igual nos dois. Não queremos um por um nem logs novos — resolução logo, cadeia geometria restante inteira numa rodada.

Provado vc16 fallback: `vc16: requested=image`, `vs_emit=image`, `vs_table slot=16 fmt=38 pitch=768 rows=64 route=image`, `vc15: exp_fix=1 edge_requested=0`, `vc13: rebind=1 fresh=0 driver=system`. FPS 30,4–30,5, ft 33,2–33,4 ms, zero Unsupported. Iluminação vc15 preservada. Chris deformado/metade invisível por posição; cutscene Barry/Wesker/Jill metade de baixo, Chris metade de cima pra baixo.

Eliminados, não repetir: norm16, skips, mip/VRS, coerência memória, descriptors/fallback fresh, cache antigo, expoente (resolvido), tabela bones slot16 via SSBO e via OpImageFetch, escalar SPIR-V.

Varredura cadeia restante completa: vertex fetch posição/formato/stride, index, skinning além da tabela (índices/pesos bones, constantes matrizes), clipping frustum/near-far/w, viewport/scissor/Y-flip, depth test/write/bias/range, culling winding/front-face, primitive restart, tessellation/geometry, unclipped, occlusion. Patch vc17 sobre vc16 principal+fallback mesmo patch, marcadores engajamento, critério todos inteiros todas posições/cutscenes + 30 FPS.

Preservar expoente vc15, skips vc9, Samsung/RADV, cap30, pré-compilação 2938, Mansion V3 HUD/launcher/foco JOGAR/FPS. Sem exe/assets/chave, sem captura nova.
