# PROMPT ASTRA VC15 — resolução, sem logs novos

Astra, vc14 (vc13 + HUD Mansion V3) testada com fallback ativado. Não queremos mais logs/instrumentação — resolução logo.

Provado: `vc13: rebind=1 fresh=1 driver=system`, `descriptor_hit rebind=1`, `fresh slot=16 fmt=38 constants=1 textures=1`. FPS 30,4–30,6, ft 33,2–33,5ms. HUD V3 ok no print. Chris continua luminoso estourado com faixas.

Eliminados com prova, não repetir: norm16 drop, classe skips resolve/mirror/dump, mip/VRS, norm16 nearest, coerência memória página slot16, descriptors rebind, fallback fresh descriptors/constantes slot16, cache/perfil antigo renomeado.

Repo privado https://github.com/netherfiles/re-hd-remaster-android (vc11b commit a828372b; vc12/vc13 patches aplicados localmente).

Quero patch vc15 sobre vc14 corrigindo causa restante (shader/material/iluminação personagem: specular, vertex color, swizzle, gamma RT, blend, alpha), principal+fallback mesmo patch se necessário, marcadores engajamento, critério print/FPS. Preservar skips vc9, cap30, Samsung/RADV, pré-compilação 2938, Mansion V3 HUD/launcher/foco JOGAR/FPS. Sem exe/assets/chave, sem captura nova.
