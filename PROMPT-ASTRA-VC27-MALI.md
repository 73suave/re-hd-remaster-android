# REHD Beta 1.0 vc26 → vc27: Mali-G615 continua caindo para 8–10 FPS e 3,9 FPS no gameplay

Aja em cadeia completa numa rodada só. Não quero mais instrumentação nem logs novos: quero patch de resolução, auditável, sobre a vc26 atual. Não regredir Xclipse/S24 FE (30,4–30,6 FPS), vc15 (iluminação), vc18 (geometria/metade), vc21 (tela/barrinhas/Mali), vc22 (LZX), vc24 (lifecycle) e vc25 (Mali entra). Não mexer em desempenho fora do caminho Mali, salvo correção estrutural comprovadamente neutra/positiva também no Xclipse. Entregue patch aplicável + explicação do que muda, benefício esperado por mudança, riscos e marcador de engajamento no log único. Sem exe/assets/chave.

## Estado provado no log vc26 (Xiaomi 2311DRK48G MT6897, Mali-G615 MC6, MaliSX2)

- Sessão `Beta 1.0 vc26 single-log`; `driver=mali`; loader carregou `libvulkan_malisx2.so`; `custom driver OK via loader - device 'Mali-G615 MC6'`, swapchain 2712x1220, apresentação pelo driver custom.
- Preset vc26 engajou de verdade: `vc26: mali_preset=1 mali_device=1 fps_cap=30 downscale_3_4=1 gamma_fast=1 texture_quality=1 fifo=1`; opções nativas confirmam cap 30, FIFO, gamma rápido, textura baixa, downscale 3/4. `NACHO_DOWNSCALE34: host RT 3/4 (960x540 interno), guest 720p`.
- Pré-tradução completa: seed 2.945 shaders, 2.945/2.945, 0 falhas, ~20,1 s; pipelines conhecidas 41/41; índice fx 2.211/2.211, tex 13.084/13.084; tela fechou `vc21: close=joined stage=4`.
- Título/attract em vários trechos cravou ~30,7 FPS, GPU 20–28 ms/frame, fence_ms_s=0. Logo o preset ajudou nessas cenas.
- Mas outras cenas caem sustentado: t=100–110 s 18,6→21,9 FPS com GPU 41,6–46,5 ms e fence 279–373 ms/s; t=140 s 13,2 FPS GPU 63,3 ms; t=170–260 s 8,3–9,2 FPS, GPU 93–122 ms/frame, fence_ms_s ~675–727, draw_ms_s ~720–770, resolves ~443–480/s, barriers ~2.390/s, submits ~49–52/s.
- Gameplay r106 pior: t=430 s ainda 30,6 FPS em trecho leve, mas t=440 s 13,3 FPS e t=450 s 3,9 FPS, frame médio 264 ms, GPU 178 ms/frame, fence_ms_s=856, draw_ms_s=899, resolves 441/s, barriers 1.955/s, submits só 23/s. `NACHO_STALL fence_wait_ms` repetido 40–100 ms, inflight_fences=3, await_age ~75–210 ms.
- Upload de textura continua alto em trechos bons (~50 MB/s) e ~10–27 MB/s nos ruins; texloads ~170–220/s; vmswap sobe até ~670 MB, swap_pss até ~614 MB, RSS ~1,3–1,9 GB. Bateria 14–16%, 42,8→45,4 °C, thermal ok/headroom >1: não é throttle térmico provado.
- VRS não existe nesse MaliSX2 (`NACHO_VRS: cvar=0 ext=missing feature=missing -> off`). Vertex memexport também não (`vertexPipelineStoresAndAtomics` ausente, draws pulados).
- Fallbacks antigos não estão ativos: vc19 `route=sync` aparece por arquivo ainda presente? Conferir: log mostra `vc19: route=sync texture_soft_seconds=180`. Se isso estiver forçando caminho síncrono no Mali, trate como suspeito e neutralize no preset Mali sem quebrar rollback. vc13 fresh=0, vc15/vc16/vc17/vc18 rotas principais.
- Ao voltar ao launcher, opções salvas mostram `fps_cap=60 texture_quality=0 vrs=2 fifo=0 downscale_3_4=0` porque o preset vc26 é só nativo; não confundir com preset desligado durante o jogo.

## Diagnóstico a atacar em cadeia

O dono continua sendo custo GPU por frame + sincronização/fence em Mali tile-based: muitos resolves/pass breaks/barriers por frame, EDRAM/resolve em banda, upload/texture watch, e fila com 3 fences inflight segurando o command processor. Reduzir pixel/textura ajudou título, mas não resolveu cena pesada/gameplay. Não proponha só baixar mais resolução/textura como resposta principal; se usar, que seja degrau adicional justificado e sem destruir imagem.

Ataque obrigatoriamente, numa rodada, o que for aplicável com prova no código:
1. Reduzir resolves e quebras de passe no Mali: fundir passes, evitar resolve color/depth desnecessário, dontcare/store-op correto, manter RT em tile, evitar mirror/dump/skip que force flush, direct texture quando seguro, partial resolve real.
2. Barriers: reduzir/coalescer barriers e layout transitions no caminho Mali; provar contagem antes/depois esperada.
3. Fence/submit: rever inflight_fences=3, submit_each_buffer=2, present FIFO, espera síncrona e qualquer `route=sync` herdado; objetivo não travar CP esperando GPU antiga sem perder correção/present.
4. Upload/texture cache: cortar upload repetido (~50 MB/s), texture watch CPU/GPU, retenção e pressão vmswap; cache persistente/residente por sala quando seguro, sem recriar textura/pipeline a cada frame.
5. Shaders/pipelines: tudo pré-compilado/persistente; runtime pipeline novo no gameplay deve tender a zero nas salas já visitadas; journal/cache por GPU/driver sem invalidar à toa.
6. Preset Mali adaptativo por cena/GPU time se necessário, com histerese, sem oscilar; Xclipse fora.
7. Memória: reduzir vmswap/swap_pss e RSS sem causar reload; sparse/shared memory 512 MB e caches grandes entram na auditoria.

## Critério de aceite no mesmo Xiaomi/Mali-G615

- Log único vc27 com marcador claro de engajamento.
- Mesma rota título → introdução → gameplay r106: FPS sustentado rumo a 30, sem trecho sustentado 8–10 nem 3,9 FPS.
- `gpu_ms_frame` abaixo de ~30 ms nas cenas pesadas, `fence_ms_s` perto de zero/baixo, resolves/barriers por frame caindo de forma mensurável.
- Chris inteiro, iluminação natural, sem metade invisível, sem tela travada, sem crash Mali/Xclipse.
- Se 30 cravado for impossível nessa GPU, prove o teto com números e entregue o máximo estável sem engasgo sustentado; nada de promessa vazia.

Entregue patch vc27 completo e idempotente. Se alguma frente não for segura, diga por que com evidência do código/log e compense nas outras; não devolva só diagnóstico.
