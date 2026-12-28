# PROMPT ASTRA VC19 — estabilizar render, sem regredir vc18

Astra, vc18 resolveu metade: Chris inteiro. Restante relatado: personagens bugam às vezes e demoram pra renderizar.

Provado log único vc18: `requested=half`, `odepth=D24FS8 route=half z_write=1 captured_pass=1`, iluminação vc15 preservada, FPS 30,4–30,6 ft 33,3ms, zero Unsupported. Pré-tradução 2.938 pulada por marcador persistente; pipeline cache seed 10,6 MB mas 0 stored pipelines/descriptions pra pré-compilar — pipelines novas nascem durante gameplay. Upload textura 11–37 MB/s contínuo, draws saltam 2,1k→12,2k/s em transições, ft_max pontual 207ms.

Não queremos logs novos nem regredir profundidade/iluminação. Cadeia estabilização inteira: persistir descrições pipelines pra pré-compilar abertura seguinte, aquecer pipelines personagens/cutscene, async shader sem pop-in, cache textura/upload, evitar recriação. Patch vc19 sobre vc18 principal+fallback, marcadores, critério Chris inteiro sem demora renderizar + 30 FPS. Preservar skips, Samsung/RADV, cap30, Mansion V3, HUD, foco, log único. Sem exe/assets/chave.
