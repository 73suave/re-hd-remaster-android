# PROMPT ASTRA VC13 — resolução, sem mais logs/instrumentação

Astra, vc12 aplicada exatamente como mandou sobre vc11b, auditada, sem desvio. Repo privado https://github.com/netherfiles/re-hd-remaster-android (vc11b commit a828372b; vc12 aplicada localmente).

## Resultado vc12 no aparelho (logs + print anexados)
- Marcador engajou: `vc12: trace=off driver=system requested keep_norm=0 vrs=0 texture_quality=0 skip_dump=1 skip_mirror_notex=1 clear_page_state=0`
- Driver Samsung/system, igual vc11b, RADV selecionável preservado.
- `vc12: stale_write exact=1` disparou: count 1-5 em pa 1D328000/1D2E0000/1D298000 e count=1000 em pa=1D614000 guest FD613900 — exatamente a página da textura slot 16 que você apontou. Correção de coerência entrou em campo na página suspeita.
- FPS preservado: 30,3-30,8, ft 33,2-33,5 ms até t=180s. Print: 30 FPS, 33,3 ms, 36,2°.
- Zero Unsupported.
- **Chris continua igual: luminoso estourado, faixas, colete/cenário corretos.** Coerência de memória não resolveu o Chris (ou não era a causa visual).

## Eliminado com prova, não repetir
norm16 drop (vc5), classe skips resolve/mirror/dump (vc8 FPS caiu Chris igual), mip texture_quality + VRS (vc9), norm16 nearest->float linear (vc10/vc11), coerência stale_write página slot16 (vc12 disparou exact=1 e Chris igual).

## Pedido
**Não queremos mais logs nem instrumentação nova — queremos resolução logo.**
Entrega patch vc13 corrigindo causa provada com evidência já coletada (17.564 linhas vc11, logs vc7-vc12, prints), aplicável sobre vc12, marcadores engajamento, critério julgamento print/FPS. Se hipótese principal falhar, já inclui fallback cirúrgico no mesmo patch atrás de opção, sem nova rodada de log.
Considera e elimina/confirma: gamma RT unorm16, rt_blend, specular/lightmap dobrado, vertex color, swizzle, alpha/blend material, descriptor_reuse, unclipped_cpu, formato slot16/49/59, driver Samsung vs RADV (teste comparativo já é opção do launcher).
Preservar skips vc9, cap30, RADV, pré-compilação 2.938, launcher Mansion/foco JOGAR/HUD/FPS. Sem exe/assets/chave.
