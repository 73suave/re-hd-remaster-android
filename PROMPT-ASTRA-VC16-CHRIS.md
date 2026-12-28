# PROMPT ASTRA VC16 — geometria Chris, resolução sem logs novos

Astra, vc15 resolveu iluminação (expoente dword3, Chris natural sem faixas, edge_requested=0). Restante: Chris deformado, metade do corpo não aparece, às vezes invisível por posição.

Provado logs vc15 sem fallback vc13: `vc13: rebind=1 fresh=0 driver=system`, `vc15: exp_fix=1 cube_mask=1 edge_requested=0`, `cube_spirv exp=dword3`. FPS 30,4–30,7 ft 33,3ms, zero Unsupported. Fallback vc13 removido, não é ele.

Não queremos um por um nem logs novos — cadeia geometria inteira: vertex fetch/formato posição, skinning/bones constantes, clipping frustum/near-far, viewport/scissor, depth test/write/bias, culling winding, index buffer, unclipped_cpu, occlusion_query=0, descriptor_reuse. Varredura completa, patch vc16 sobre vc15 principal+fallback mesmo patch, marcadores, critério print Chris inteiro todas posições + 30 FPS.

Preservar expoente vc15, skips vc9, Samsung/RADV, cap30, pré-compilação 2938, Mansion V3 HUD/launcher/foco/FPS. Sem exe/assets/chave.

Atualização professor: gameplay Chris deformado/metade invisível; cutscene Barry, Wesker e Jill metade de baixo invisível também.
