# Resident Evil HD Remaster (Xbox 360) -> Android arm64
Aberto 2026-12-27 noite, so professor+Manaus (Hiago avisado da alfa).
- XEX: Default_0_oi1i.xex, 16 MB, Title 43430841, Media 2DE68953,
  versao 0.0.0.5, filetime 2014-10-08. SHA256 7be89534...
- Codegen ReXGlue v0.10.0: 61.403 funcoes, 239 .cpp, 481 arquivos.
  2 alvos declarados no config (0x824B47E8, 0x825A4F68) apos 205
  chamadas nao resolvidas na primeira passada.
- Casca: copia da provada do Revelations 2 360 (launcher/HUD/RADV),
  pacote com.netherfiles.rehd, pasta /sdcard/REHDRemaster, cap 30
  (nativo do jogo), driver RADV embutido (Mali/novo fora da alfa
  pra caber no limite de link).
- Alfa 0.1 vc1: final/re-hd-remaster-alfa0_1.apk, 96 MB, assinada
  debug, sem assets (ficam no celular). Boot local sem assets nao
  provado alem do link/empacote; primeiro log do aparelho julga.
- Sobrou da copia: textos Episode/DLC/Raid no launcher, icone/HUD
  do Revelations 2. Limpar na rodada visual.
- Alfa 0.2 vc2 (2026-12-27 noite): log do professor provou pasta
  adotada (Download/ADM/.../RESIDENT EVIL HD REMASTER PT-BR RGH)
  mas startGame blocked: gate herdado exigia XEX 28.364.800 +
  nativeXenon/arc/X360/Title.arc do Revelations 2. Corrigido:
  XEX 16.297.984, Title ID 43430841, deteccao por default.xex
  (qualquer caixa, symlink p/ minuscula), subpastas ate depth 5,
  arte Chris/Jill mansao + icone, textos sem Episode/Raid.
- Alfa 0.3 vc3 (2026-12-27 noite): log vc2 provou pre-traducao real
  2938/2938 shaders (2933 traducoes, 5 falhas, 11,4s; seed 3020
  entries/2938 unicos; pipelines 0). 2988 nao existe no log/codigo
  (total real 2938). Crash apos pre-traduzir: funcao 0x824F9AD0 fora
  da tabela -> chamada 0 fatal. Bytes do XEX: thunk vtable+24.
  Varredura de thunks achou so mais 0x824F9B00 (vtable+36); os dois
  declarados no config e registrados. Launcher HTML do professor
  integrado (CSS puro offline, ponte real JOGAR/pasta/opcoes/log,
  sem simulacao), icone foto da mansao, barrinha "Pre-traduzindo".
- Alfa 0.4 vc4 (2026-12-27 noite): log vc3 provou launcher/pasta/
  cache shaders (skip marcador 2938) e boot ate abrir BHDShader
  Package/root.arc/texturas; crash novo em 3 alvos indiretos fora
  da tabela (824B7978, 82577780=blr com 3087 refs, 827F8558).
  Varredura completa: ponteiros rdata/data (335) + padrao thunk
  vtable (237) = 568; declarar todos gerou 164 unresolved, filtro
  inicio real (prev blr/bctr/b) = 177, iteracao labels ate 0
  unresolved; removidos 5 labels internos (switch/D108/D128).
  Registradas 61852 (+172 vs vc3), simbolos conferidos no APK.
  HUD do professor: telemetria glass dourada topo direito (FPS/
  FT/VULKAN/temp/batt reais), touch HUD paleta dourada; ECG/arma
  escondidos sem fonte real. APK 99.871.570 bytes (fundo/icones
  recomprimidos pra caber no limite de link), vc4 0.4-alfa.
- Alfa 0.5 vc5 (2026-12-27 noite): zip Mansion do GPT (launcher+HUD
  WebView) integrado design identico, HUD herdado apagado
  (TouchHudView/assets hud/launcher.html fora), ponte real
  (ready/cache/path/device/version, settings/play nos spinners,
  folder/verify/clear/log reais), HUD input XInput real via
  nativeTouchState, stats FPS/ms/temp reais 4x/s, olho esconde/
  edita, auto-hide com controle fisico (olho fica, toque restaura).
  Artes PNG->WebP q82 mesma resolucao + icones quantizados pra
  caber no limite de link (99.871.392 bytes). Chris branco: causa
  provada no log vc4 = defaults diagnosticos herdados do Rev2
  (sys_norm16_drop=1 dropava familia norm16, k_16_16 958x);
  defaults nativos corrigidos (dxn/dxt5a=1, norm16_drop=0) e
  saveOptions escreve valores bons explicitos. Teste local:
  node test.cjs do zip + auto-hide OK; boot no aparelho pendente.
- Alfa 0.6 vc6 (2026-12-27 noite): log vc5 provou k_16_16 zerado
  (correcao vc5 engajou) mas Chris branco gigante/some: 331 falhas
  vertex_shader_translation_missing no mesmo ms, 0/331 pipelines
  guardadas precompiladas -- skip do marcador pulava traducao das
  mods necessarias. vc6 traduz so as necessarias no skip (log
  "vc6: traducoes das pipelines guardadas ok/fail/missing").
  Flash launcher Rev2: root nativo nao anexado, fundo preto ate
  Mansion (root so fallback se WebView falhar). Olho: FPS sempre
  visivel (hidden/auto-hide nao escondem contador). Launcher
  obedece GameSir: padNav JS (foco espacial, A confirma, B volta,
  L1/L2/R1/R2 aba, analogico/hat navega, gatilhos aba), log
  "mansion pad". APK 99.871.392 bytes vc6 0.6-alfa sha256
  00859727..., mesma assinatura, instala por cima.
