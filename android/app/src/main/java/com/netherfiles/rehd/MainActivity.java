package com.netherfiles.rehd;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import org.json.JSONObject;

import ui.mansion.MansionView;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Launcher with swipeable tabs. No game artwork is bundled in the APK
 * or the repository: the background is read at runtime from the user's
 * own game folder (/sdcard/REHDRemaster/launcher_bg.jpg|png, or the
 * TitleImage.png/DashboardIconImage.png from their extracted copy),
 * falling back to
 * a plain dark gradient with the title text. The tab panel sits as a
 * translucent bar along the bottom. Landscape fullscreen; on the
 * S24 FE that is 2340x1080 (19.5:9).
 *
 * Tabs (swipe sideways with page snap, or tap the tab titles):
 *   Jogar       - game-file status, storage permission, big play button
 *   Graficos    - internal resolution, frame generation
 *   Desempenho  - FPS cap, performance toggles, Vulkan driver
 *                 (sistema / RADV Xclipse / MaliSX2 pra GPU Mali)
 *   Relatorios  - tail of rehd-log.txt (rehd perf lines + errors)
 *
 * Options are persisted in SharedPreferences and mirrored to
 * /sdcard/REHDRemaster/rehd-options.txt, which main.cpp reads at startup.
 */
public final class MainActivity extends Activity {
    /** Default game folder; first run can pick another (saved). */
    static final String DEFAULT_GAME_DIR = "/sdcard/REHDRemaster";
    static String GAME_DIR = DEFAULT_GAME_DIR;
    /** Carimbo visivel da build (launcher, overlay, LEIA-ME, log). */
    static final String APP_VERSION = "Beta 1.0";
    // beta0.15.6: idioma automatico pelo locale do telefone
    // (pt/en/es; outro idioma cai pra en), mesma fonte de sempre.
    // 1.0: seletor manual (aba Sistema) vence o automatico --
    // qualquer pais usa qualquer um dos tres. LANG e resolvido
    // no onCreate a partir da pref "launcher_lang"
    // (auto/pt/en/es) antes de montar a UI; trocar recria a tela.
    static String LANG = detectLang();
    private static String detectLang() {
        String l = java.util.Locale.getDefault().getLanguage();
        if ("pt".equals(l)) return "pt";
        if ("es".equals(l)) return "es";
        return "en";
    }
    private static final String[] LANG_VALUES = {"auto", "pt", "en", "es"};
    private static String resolveLang(String pref) {
        if ("pt".equals(pref) || "en".equals(pref) || "es".equals(pref)) {
            return pref;
        }
        return detectLang();
    }
    private static final java.util.Map<String, String[]> TR =
            new java.util.HashMap<>();
    static {
        // pt -> {en, es}
        String[][] rows = {
        {"Jogo","Game","Juego"},{"Ajustes","Settings","Ajustes"},
        {"Imagem","Graphics","Imagen"},{"Desempenho","Performance","Rendimiento"},
        {"Sistema","System","Sistema"},{"Driver GPU","GPU Driver","Driver GPU"},
        {"Pasta do jogo","Game folder","Carpeta del juego"},
        {"Logs","Logs","Registros"},{"Créditos","Credits","Créditos"},
        {"Conquistas","Achievements","Logros"},
        {"Compartilhar logs","Share logs","Compartir registros"},
        {"Abrir no GitHub","Open on GitHub","Abrir en GitHub"},
        {"▶  Jogar","▶  Play","▶  Jugar"},
        {"Modo eco","Eco mode","Modo eco"},
        {"Modo eco: LIGADO","Eco mode: ON","Modo eco: ACTIVADO"},
        {"Modo eco: desligado","Eco mode: off","Modo eco: desactivado"},
        {"Configurações recomendadas","Recommended settings","Ajustes recomendados"},
        {"Dados do jogo","Game data","Datos del juego"},
        {"Dar acesso aos arquivos","Grant file access","Dar acceso a los archivos"},
        {"Resolução","Resolution","Resolución"},
        {"Sombreamento VRS","VRS shading","Sombreado VRS"},
        {"Qualidade de textura","Texture quality","Calidad de textura"},
        {"Modo leve (capar)","Light mode (cut down)","Modo ligero (recortar)"},
        {"Resolução interna 540p (3/4)","Internal resolution 540p (3/4)","Resolución interna 540p (3/4)"},
        {"Frame gen","Frame gen","Frame gen"},
        {"Modo economia","Eco mode","Modo economía"},
        {"Submit Vulkan","Vulkan submit","Submit Vulkan"},
        {"Shader","Shader","Shader"},
        {"Modo sustentado","Sustained mode","Modo sostenido"},
        {"Esperar Vsync","Wait for Vsync","Esperar Vsync"},
        {"Frames incompletos","Incomplete frames","Frames incompletos"},
        {"Threads de shader","Shader threads","Hilos de shader"},
        {"Controles touch (HUD)","Touch controls (HUD)","Controles táctiles (HUD)"},
        {"Opacidade do HUD","HUD opacity","Opacidad del HUD"},
        {"Tamanho do HUD","HUD size","Tamaño del HUD"},
        {"Readback memexport","Memexport readback","Readback memexport"},
        {"Occlusion query","Occlusion query","Occlusion query"},
        {"Filtro anisotrópico","Anisotropic filter","Filtro anisotrópico"},
        {"Limpeza de páginas GPU","GPU page clearing","Limpieza de páginas GPU"},
        {"Cores grandes (afinidade)","Big cores (affinity)","Núcleos grandes (afinidad)"},
        {"MSAA 2x nativo","Native 2x MSAA","MSAA 2x nativo"},
        {"ADPF (dica térmica)","ADPF (thermal hint)","ADPF (pista térmica)"},
        {"Gamma RT","Gamma RT","Gamma RT"},
        {"Extent CPU (unclipped)","CPU extent (unclipped)","Extent CPU (unclipped)"},
        {"Teste 1: pular dump","Test 1: skip dump","Prueba 1: saltar dump"},
        {"Teste 2: pular espelho s/ textura","Test 2: skip no-texture mirror","Prueba 2: saltar espejo sin textura"},
        {"Driver da GPU","GPU driver","Driver de la GPU"},
        {"Driver em uso","Driver in use","Driver en uso"},
        {"Relatórios","Reports","Informes"},
        {"Atualizar","Refresh","Actualizar"},
        {"Selecionar pasta do jogo","Select game folder","Seleccionar carpeta del juego"},
        {"Apagar save","Delete save","Borrar partida"},
        {"Save completo (desbloquear tudo)","Complete save (unlock everything)","Partida completa (desbloquear todo)"},
        {"Selecionar save pra importar","Select save to import","Seleccionar partida para importar"},
        {"Exportar save pra análise","Export save for analysis","Exportar partida para análisis"},
        {"Restaurar backup do save","Restore save backup","Restaurar copia de la partida"},
        {"Desl.","Off","Desact."},{"Ligado","On","Activado"},
        {"Desligado","Off","Desactivado"},
        {"Desligado (padrão)","Off (default)","Desactivado (predeterminado)"},
        {"Ligado (padrão)","On (default)","Activado (predeterminado)"},
        {"Alta","High","Alta"},{"Baixa","Low","Baja"},{"Mínima","Minimum","Mínima"},
        {"Sistema","System","Sistema"},
        {"MaliSX2 (GPU Mali)","MaliSX2 (Mali GPU)","MaliSX2 (GPU Mali)"},
        {"RADV novo","New RADV","RADV nuevo"},
        {"Apresentar (suave)","Present (smooth)","Presentar (suave)"},
        {"Pular frame incompleto","Skip incomplete frame","Saltar frame incompleto"},
        {"Agrupado","Grouped","Agrupado"},{"A cada buffer","Per buffer","Por buffer"},
        {"Coalescido 8ms","Coalesced 8ms","Coalescido 8ms"},
        {"Síncrono","Synchronous","Síncrono"},
        {"Assíncrono + pré-compilar","Async + precompile","Asíncrono + precompilar"},
        {"Desl. (menos calor)","Off (less heat)","Desact. (menos calor)"},
        {"Ligado (clock travado)","On (locked clock)","Activado (reloj fijo)"},
        {"Desl. (Mailbox)","Off (Mailbox)","Desact. (Mailbox)"},
        {"Ligado (FIFO)","On (FIFO)","Activado (FIFO)"},
        {"Desl. (rápido)","Off (fast)","Desact. (rápido)"},
        {"Ligado (preciso)","On (accurate)","Activado (preciso)"},
        {"Contagem falsa (rápido)","Fake count (fast)","Conteo falso (rápido)"},
        {"Real (preciso)","Real (accurate)","Real (preciso)"},
        {"8x (nítido)","8x (sharp)","8x (nítido)"},
        {"Ligado (padrão SDK)","On (SDK default)","Activado (predeterminado SDK)"},
        {"Ligado (nativo 2x)","On (native 2x)","Activado (nativo 2x)"},
        {"Preciso (UNORM16)","Accurate (UNORM16)","Preciso (UNORM16)"},
        {"Rápido (sRGB)","Fast (sRGB)","Rápido (sRGB)"},
        {"Desl. (padrão SDK)","Off (SDK default)","Desact. (predeterminado SDK)"},
        {"Ligado (CPU)","On (CPU)","Activado (CPU)"},
        {"Desl. (dump volta, teste 1)","Off (dump back, test 1)","Desact. (dump vuelve, prueba 1)"},
        {"Desl. (espelho volta, teste 2)","Off (mirror back, test 2)","Desact. (espejo vuelve, prueba 2)"},
        {"30 FPS (original do 360)","30 FPS (360 original)","30 FPS (original de 360)"},
        {"60 FPS (experimental)","60 FPS (experimental)","60 FPS (experimental)"},
        {"Ilimitado","Unlimited","Ilimitado"},
        {"854x480 (só modo reportado)","854x480 (reported mode only)","854x480 (solo modo reportado)"},
        {"960x540 (só modo reportado)","960x540 (reported mode only)","960x540 (solo modo reportado)"},
        {"1280x720 (padrão)","1280x720 (default)","1280x720 (predeterminado)"},
        {"2560x1440 (pesado)","2560x1440 (heavy)","2560x1440 (pesado)"},
        {"3840x2160 (muito pesado)","3840x2160 (very heavy)","3840x2160 (muy pesado)"},
        {"2x (experimental)","2x (experimental)","2x (experimental)"},
        {"Desligado (rápido)","Off (fast)","Desactivado (rápido)"},
        {"Ligado (preciso)","On (accurate)","Activado (preciso)"},
        {"1 (leve)","1 (light)","1 (ligero)"},
        {"2 (recomendado)","2 (recommended)","2 (recomendado)"},
        {"4 (compila rápido)","4 (compiles fast)","4 (compila rápido)"},
        {"Desligado (720p cheio)","Off (full 720p)","Desactivado (720p completo)"},
        {"2x1 (leve)","2x1 (light)","2x1 (ligero)"},
        {"2x2 (tipo 480p, recomendado)","2x2 (480p-like, recommended)","2x2 (tipo 480p, recomendado)"},
        {"4x2 (extremo)","4x2 (extreme)","4x2 (extremo)"},
        {"4x4 (capado, modo leve)","4x4 (cut down, light mode)","4x4 (recortado, modo ligero)"},
        {"Alta (padrão)","High (default)","Alta (predeterminado)"},
        {"Baixa (leve, borra)","Low (light, blurry)","Baja (ligera, borrosa)"},
        {"Mínima (capada, trecho pesado)","Minimum (cut down, trecho pesado)","Mínima (recortada, trecho pesado)"},
        {"Ligado (capar textura/pixel)","On (cut texture/pixel)","Activado (recortar textura/píxel)"},
        {"Desligado (padrão, 720p interno)","Off (default, internal 720p)","Desactivado (predeterminado, 720p interno)"},
        {"Ligado (540p interno, 3/4)","On (internal 540p, 3/4)","Activado (540p interno, 3/4)"},
        {"Ligado (bateria/calor)","On (battery/heat)","Activado (batería/calor)"},
        {"Ligado (recomendado)","On (recommended)","Activado (recomendado)"},
        {"Ligado (recomendado sem controle)","On (recommended without controller)","Activado (recomendado sin mando)"},
        {"Desligado (menos calor, recomendado)","Off (less heat, recommended)","Desactivado (menos calor, recomendado)"},
        {"Ligado (clock travado)","On (locked clock)","Activado (reloj fijo)"},
        {"Coalescido 8ms (recomendado)","Coalesced 8ms (recommended)","Coalescido 8ms (recomendado)"},
        {"Síncrono (trava na 1ª vez)","Synchronous (stalls first time)","Síncrono (se traba la 1ª vez)"},
        {"Assíncrono + pré-compilar (recomendado)","Async + precompile (recommended)","Asíncrono + precompilar (recomendado)"},
        {"Mailbox","Mailbox","Mailbox"},{"FIFO (padrão)","FIFO (default)","FIFO (predeterminado)"},
        {"Preciso (UNORM16)","Accurate (UNORM16)","Preciso (UNORM16)"},
        {"Rápido (sRGB)","Fast (sRGB)","Rápido (sRGB)"},
        {"Recomendado atual: 720p, 30 FPS, VRS 2x2, textura Alta, submit coalescido, FIFO, threads de shader 2. modo leve e 540p interno ficam desligados (ligue na aba Imagem pro trecho pesado); driver e eco não são trocados.","Current recommended: 720p, 30 FPS, VRS 2x2, High textures, coalesced submit, FIFO, 2 shader threads. light mode and internal 540p stay off (turn them on in Graphics for heavy sections); driver and eco are not changed.","Recomendado actual: 720p, 30 FPS, VRS 2x2, textura Alta, submit coalescido, FIFO, 2 hilos de shader. modo ligero y 540p interno quedan desactivados (actívalos en Imagen para trecho pesado); driver y eco no se cambian."},
        {"Toque nos ícones acima para ajustar. 30 FPS é o alvo original do Xbox 360; trecho pesado pede modo leve + 540p interno (aba Imagem).","Tap the icons above to adjust. 30 FPS is the Xbox 360 original target; heavy sections calls for light mode + internal 540p (Graphics tab).","Toca los iconos de arriba para ajustar. 30 FPS es el objetivo original de Xbox 360; trecho pesado pide modo ligero + 540p interno (pestaña Imagen)."},
        {"Acima de 720p a escala interna sobe de verdade e pesa muito na GPU. Abaixo de 720p só muda o modo reportado: este título renderiza em 720p fixo e ignora o modo menor, então 480p/540p NÃO aliviam sozinhas — use a Resolução interna 540p (3/4) abaixo; VRS corta só o sombreamento.","Above 720p the internal scale really rises and weighs heavily on the GPU. Below 720p only the reported mode changes: this title renders at fixed 720p and ignores the smaller mode, so 480p/540p do NOT help by themselves — use Internal resolution 540p (3/4) below; VRS only cuts shading.","Por encima de 720p la escala interna sube de verdad y pesa mucho en la GPU. Por debajo de 720p solo cambia el modo reportado: este título renderiza en 720p fijo e ignora el modo menor, así que 480p/540p NO alivian solos — usa la Resolución interna 540p (3/4) de abajo; VRS solo recorta el sombreado."},
        {"Corta o custo de sombreamento por pixel (2x2 ≈ 640x360) mantendo geometria, HUD e pós em 720p. É o alívio tipo 480p deste renderer. 4x4 capa de verdade (borra o sombreamento); se o aparelho anunciar no máximo 2x2 (S24 FE), ele cai pra 2x2 — nunca desliga. Se o driver não suportar VRS, ignora.","Cuts per-pixel shading cost (2x2 ≈ 640x360) keeping geometry, HUD and post at 720p. It is this renderer's 480p-like relief. 4x4 really cuts down (blurs shading); if the device advertises at most 2x2 (S24 FE), it falls back to 2x2 — never off. If the driver lacks VRS, it is ignored.","Recorta el coste de sombreado por píxel (2x2 ≈ 640x360) manteniendo geometría, HUD y post en 720p. Es el alivio tipo 480p de este renderer. 4x4 recorta de verdad (borra el sombreado); si el equipo anuncia como máximo 2x2 (S24 FE), cae a 2x2 — nunca se desactiva. Si el driver no soporta VRS, se ignora."},
        {"Baixa pula o maior mip das texturas do jogo com mipmaps (DXT); Mínima pula dois nas grandes (cenário/personagem bem mais macios de perto, menos memória, upload e banda). Interface, fontes, vídeo e tabelas de cor não mudam. Precisa reiniciar o jogo pra valer.","Low skips the largest mip of game textures with mipmaps (DXT); Minimum skips two on large ones (scenery/characters much softer up close, less memory, upload and bandwidth). UI, fonts, video and color tables are unchanged. Restart the game to apply.","Baja salta el mip mayor de las texturas del juego con mipmaps (DXT); Mínima salta dos en las grandes (escenario/personaje mucho más suaves de cerca, menos memoria, subida y ancho de banda). Interfaz, fuentes, vídeo y tablas de color no cambian. Reinicia el juego para aplicar."},
        {"Preset do trecho pesado: textura Mínima + VRS 4x4 (clampado pro máximo do aparelho, 2x2 no S24 FE) + gamma rápido, sem anisotrópico/MSAA, 1 thread de shader, cap 30. Borra textura e sombreamento de propósito pra segurar o FPS e esquentar menos. Desligado = opções escolhidas, sem corte. Reiniciar pra valer.","Dense trecho pesado preset: Minimum textures + VRS 4x4 (clamped to the device maximum, 2x2 on S24 FE) + fast gamma, no anisotropic/MSAA, 1 shader thread, 30 cap. Blurs textures and shading on purpose to hold FPS and heat less. Off = chosen options, no cut. Restart to apply.","Preset de trecho pesado: textura Mínima + VRS 4x4 (limitado al máximo del equipo, 2x2 en S24 FE) + gamma rápido, sin anisotrópico/MSAA, 1 hilo de shader, cap 30. Borra textura y sombreado a propósito para sostener los FPS y calentar menos. Desactivado = opciones elegidas, sin recorte. Reinicia para aplicar."},
        {"Downscale interno DE VERDADE: renderiza em 960x540 (3/4 do 720p) e amplia pro destino, cortando pixel/transfer do EDRAM. Diferente do 540p da Resolução acima, que só muda o modo reportado e o jogo ignora. Experimental (A/B): pode borrar e linhas finas podem sumir. Com 1440p/2160p ele é ignorado. Reiniciar pra valer.","REAL internal downscale: renders at 960x540 (3/4 of 720p) and upscales to the target, cutting EDRAM pixel/transfer. Unlike the 540p in Resolution above, which only changes the reported mode and the game ignores. Experimental (A/B): may blur and thin lines may vanish. With 1440p/2160p it is ignored. Restart to apply.","Downscale interno DE VERDAD: renderiza en 960x540 (3/4 de 720p) y amplía al destino, recortando píxel/transfer del EDRAM. Distinto del 540p de Resolución arriba, que solo cambia el modo reportado y el juego ignora. Experimental (A/B): puede borrar y líneas finas pueden desaparecer. Con 1440p/2160p se ignora. Reinicia para aplicar."},
        {"Com cap 30, apresenta um quadro duplicado no meio do intervalo (cadência 60). É duplicação, não interpolação: não cria movimento novo nem salva FPS real baixo.","With a 30 cap, presents a duplicated frame mid-interval (60 cadence). It is duplication, not interpolation: it creates no new motion and does not save low real FPS.","Con cap 30, presenta un frame duplicado a mitad del intervalo (cadencia 60). Es duplicación, no interpolación: no crea movimiento nuevo ni salva FPS reales bajos."},
        {"Bateria e calor: trava 30 FPS, desliga frame gen, VRS 4x2 (sombreamento bem mais leve), sem anisotrópico/MSAA e 1 thread de shader. Sombras e efeitos do jogo não têm corte seguro aqui; o alívio é shading e trabalho extra. Desligar volta às opções escolhidas.","Battery and heat: locks 30 FPS, turns frame gen off, VRS 4x2 (much lighter shading), no anisotropic/MSAA and 1 shader thread. Game shadows/effects have no safe cut here; relief is shading and extra work. Turning it off returns to chosen options.","Batería y calor: bloquea 30 FPS, desactiva frame gen, VRS 4x2 (sombreado mucho más ligero), sin anisotrópico/MSAA y 1 hilo de shader. Sombras y efectos del juego no tienen recorte seguro aquí; el alivio es sombreado y trabajo extra. Desactivar vuelve a las opciones elegidas."},
        {"30 FPS travados é o alvo original do Xbox 360 e evita o aquecimento que derruba o FPS. 60 só crava em menu/trecho leve; no trecho pesado o trabalho por segundo é o mesmo e despenca. Acima é experimental.","Locked 30 FPS is the Xbox 360 original target and avoids the heating that drops FPS. 60 only holds in menus/light sections; in heavy sections the work per second is the same and it collapses. Above is experimental.","30 FPS bloqueados es el objetivo original de Xbox 360 y evita el calentamiento que derrumba los FPS. 60 solo se sostiene en menú/tramo ligero; en trecho pesado el trabajo por segundo es el mismo y se desploma. Por encima es experimental."},
        {"Coalescido alimenta a GPU cedo sem quebrar o render pass a cada buffer.","Coalesced feeds the GPU early without breaking the render pass at every buffer.","Coalescido alimenta la GPU temprano sin romper el render pass en cada buffer."},
        {"Compila fora do caminho do frame e pré-compila na abertura com o cache quente.","Compiles off the frame path and precompiles at startup with a warm cache.","Compila fuera del camino del frame y precompila al abrir con la caché caliente."},
        {"Desligado deixa o aparelho respirar; ligado segura o clock e esquenta mais.","Off lets the device breathe; on holds the clock and heats more.","Desactivado deja respirar al equipo; activado sostiene el reloj y calienta más."},
        {"O vsync já fica ligado sempre (sem tearing); esta opção só troca a fila de apresentação. A 30 FPS o FIFO segura cada quadro o mesmo tempo na tela e absorve o jitter de produção — é o padrão da beta. Mailbox responde um pouco mais rápido, mas a cadência oscila. Teste A/B no mesmo trecho.","Vsync is always on (no tearing); this option only switches the present queue. At 30 FPS FIFO holds each frame the same time on screen and absorbs production jitter — the beta default. Mailbox responds a bit faster, but cadence wobbles. A/B test on the same section.","El vsync ya está siempre activado (sin tearing); esta opción solo cambia la cola de presentación. A 30 FPS FIFO sostiene cada frame el mismo tiempo en pantalla y absorbe el jitter de producción — es el predeterminado de la beta. Mailbox responde un poco más rápido, pero la cadencia oscila. Prueba A/B en el mismo tramo."},
        {"Isto NÃO é o 'saltar frames' do launcher de referência: pular o render mantendo a lógica não é seguro aqui, porque o MT Framework mistura lógica e desenho no mesmo ciclo e espera o resultado do quadro. Esta opção só pula a apresentação de quadro incompleto (shader compilando).","This is NOT the reference launcher's 'skip frames': skipping rendering while keeping logic is not safe here, because MT Framework mixes logic and drawing in the same cycle and waits for the frame result. This option only skips presenting an incomplete frame (shader compiling).","Esto NO es el 'saltar frames' del launcher de referencia: saltar el render manteniendo la lógica no es seguro aquí, porque MT Framework mezcla lógica y dibujo en el mismo ciclo y espera el resultado del frame. Esta opción solo salta la presentación de un frame incompleto (shader compilando)."},
        {"2 é o recomendado. 1 compete menos com o jogo em transição (modo leve/eco forçam 1); 4 compila rápido mas esquenta e disputa CPU.","2 is recommended. 1 competes less with the game in transitions (light mode/eco force 1); 4 compiles fast but heats and fights for CPU.","2 es el recomendado. 1 compite menos con el juego en transición (modo ligero/eco fuerzan 1); 4 compila rápido pero calienta y disputa CPU."},
        {"Botões na tela com ícone de cada ação (mirar, atirar, correr, esquiva...), analógico virtual e câmera arrastando na área livre. Dentro do jogo, o botão Editar no topo deixa arrastar cada botão pra onde quiser — o layout salva sozinho e o Padrão volta ao original. Soma com controle físico se houver.","On-screen buttons with an icon per action (aim, shoot, run, dodge...), virtual stick and camera by dragging the free area. In game, the Edit button at the top lets you drag each button anywhere — layout saves itself and Default restores the original. Works alongside a physical controller.","Botones en pantalla con icono de cada acción (apuntar, disparar, correr, esquiva...), analógico virtual y cámara arrastrando en el área libre. En el juego, el botón Editar arriba deja arrastrar cada botón donde quieras — el diseño se guarda solo y Predeterminado vuelve al original. Se suma al mando físico si hay."},
        {"Desligado é o caminho rápido provado; ligado força sincronização GPU→CPU no meio do frame e engasga.","Off is the proven fast path; on forces GPU→CPU sync mid-frame and stutters.","Desactivado es el camino rápido probado; activado fuerza sincronización GPU→CPU a mitad del frame y se traba."},
        {"Contagem falsa evita espera de GPU e é o padrão; real só pra depurar objeto sumindo.","Fake count avoids GPU waits and is the default; real only to debug vanishing objects.","Conteo falso evita esperas de GPU y es el predeterminado; real solo para depurar objetos que desaparecen."},
        {"8x deixa chão/parede em ângulo mais nítidos e custa banda de textura. modo leve/eco forçam desligado.","8x makes angled floor/walls sharper and costs texture bandwidth. light mode/eco force it off.","8x deja suelo/pared en ángulo más nítidos y cuesta ancho de banda de textura. modo ligero/eco lo fuerzan desactivado."},
        {"Desligado é mais rápido e é o padrão provado; ligado só se aparecer textura velha/errada.","Off is faster and the proven default; on only if stale/wrong textures appear.","Desactivado es más rápido y el predeterminado probado; activado solo si aparece textura vieja/errada."},
        {"Mantém as threads quentes nos cores grandes. Recomendado ligado.","Keeps hot threads on the big cores. Recommended on.","Mantiene los hilos calientes en los núcleos grandes. Recomendado activado."},
        {"Suaviza borda e custa banda do EDRAM. Desligado é o recomendado; modo leve/eco forçam desligado.","Smooths edges and costs EDRAM bandwidth. Off is recommended; light mode/eco force it off.","Suaviza bordes y cuesta ancho de banda del EDRAM. Desactivado es el recomendado; modo ligero/eco lo fuerzan desactivado."},
        {"Avisa o Android do orçamento de frame (33 ms a 30 FPS) pra ele dosar clock/calor. Recomendado ligado.","Tells Android the frame budget (33 ms at 30 FPS) so it can dose clock/heat. Recommended on.","Avisa a Android del presupuesto de frame (33 ms a 30 FPS) para dosificar reloj/calor. Recomendado activado."},
        {"Preciso é o padrão. Rápido entra no modo leve; neste jogo o ganho medido é pequeno.","Accurate is the default. Fast comes with light mode; in this game the measured gain is small.","Preciso es el predeterminado. Rápido entra en modo ligero; en este juego la ganancia medida es pequeña."},
        {"Desligado é o padrão. Ligado joga conta pra CPU e só serve pra depurar geometria cortada.","Off is the default. On pushes work to the CPU and only helps debug clipped geometry.","Desactivado es el predeterminado. Activado pasa la cuenta a la CPU y solo sirve para depurar geometría cortada."},
        {"A/B do bug gráfico do trecho pesado. Ligado é o padrão; desligue só pra testar, um de cada vez.","A/B for the trecho pesado graphics bug. On is the default; turn off only to test, one at a time.","A/B del bug gráfico de trecho pesado. Activado es el predeterminado; desactiva solo para probar, uno por vez."},
        {"Opções experimentais: o caminho rápido desliga sincronizações GPU/CPU caras. Se algo quebrar, volte uma de cada vez pro modo preciso e teste de novo.","Experimental options: the fast path disables expensive GPU/CPU syncs. If something breaks, go back one at a time to accurate mode and test again.","Opciones experimentales: el camino rápido desactiva sincronizaciones GPU/CPU caras. Si algo se rompe, vuelve una por vez al modo preciso y prueba de nuevo."},
        {"Apaga só o save e o perfil do jogo. Os arquivos do jogo, o driver e o cache de shaders ficam. Antes de apagar, o save atual ganha um backup datado (dá pra voltar em Restaurar backup).","Deletes only the save and game profile. Game files, driver and shader cache stay. Before deleting, the current save gets a dated backup (restore it in Restore backup).","Borra solo la partida y el perfil del juego. Los archivos del juego, el driver y la caché de shaders quedan. Antes de borrar, la partida actual gana una copia fechada (puedes volver en Restaurar copia)."},
        {"Instala o save completo da pasta save-completo/ (container do Xbox 360 ou savedata.dat solto). O save atual é copiado antes pra um backup datado e dá pra restaurar nesta mesma aba. Feche o jogo antes.","Installs the complete save from the save-completo/ folder (Xbox 360 container or loose savedata.dat). The current save is copied first to a dated backup and can be restored in this tab. Close the game first.","Instala la partida completa de la carpeta save-completo/ (contenedor de Xbox 360 o savedata.dat suelto). La partida actual se copia antes a una copia fechada y se puede restaurar en esta pestaña. Cierra el juego antes."},
        {"Volta pro backup datado mais recente. O estado atual também ganha backup antes, então dá pra desfazer. Feche o jogo antes.","Returns to the most recent dated backup. The current state also gets a backup first, so it can be undone. Close the game first.","Vuelve a la copia fechada más reciente. El estado actual también gana copia antes, así se puede deshacer. Cierra el juego antes."},
        {"Agora não","Not now","Ahora no"},
        {"Selecionar","Select","Seleccionar"},
        {"Driver do sistema selecionado: nenhum driver customizado será carregado.","System driver selected: no custom driver will be loaded.","Driver del sistema seleccionado: no se cargará ningún driver personalizado."},
        {"config recomendada: padrão (720p, 30 FPS, VRS 2x2); trecho pesado: modo leve + 540p interno.","recommended config: default (720p, 30 FPS, VRS 2x2); heavy sections: light mode + internal 540p.","config recomendada: predeterminada (720p, 30 FPS, VRS 2x2); trecho pesado: modo ligero + 540p interno."},
        {"config recomendada: 720p, 30 FPS, VRS 2x2, textura Baixa; trecho pesado: modo leve + 540p interno.","recommended config: 720p, 30 FPS, VRS 2x2, Low textures; trecho pesado: light mode + internal 540p.","config recomendada: 720p, 30 FPS, VRS 2x2, textura Baja; trecho pesado: modo ligero + 540p interno."},
        {"config recomendada: modo leve + 540p interno + eco ligado, textura Mínima, 30 FPS.","recommended config: light mode + internal 540p + eco on, Minimum textures, 30 FPS.","config recomendada: modo ligero + 540p interno + eco activado, textura Mínima, 30 FPS."},
        {"Pra achar o jogo e os DLCs na pasta que voce escolher, o app precisa de acesso a todos os arquivos. Toque em Permitir e ative a opcao na tela seguinte.","To find the game and DLCs in the folder you choose, the app needs access to all files. Tap Allow and enable it on the next screen.","Para encontrar el juego y los DLC en la carpeta que elijas, la app necesita acceso a todos los archivos. Toca Permitir y actívalo en la siguiente pantalla."},
        {"Selecione a pasta onde esta (ou vai ficar) o pacote do HD Remaster e os DLCs. Ela fica salva; nao precisa criar nem mover nada na mao.","Select the folder where the game (extracted folder with default.xex) and DLCs are (or will be). It is saved; no need to create or move anything by hand.","Selecciona la carpeta donde está (o quedará) el juego (carpeta extraída con default.xex) y los DLC. Queda guardada; no hace falta crear ni mover nada a mano."},
        {"RADV carrega via loader · MaliSX2 p/ Mali","RADV loads via loader · MaliSX2 for Mali","RADV carga vía loader · MaliSX2 para Mali"},
        {"Idioma do launcher","Launcher language","Idioma del launcher"},
        {"Automático (telefone)","Automatic (phone)","Automático (teléfono)"},
        {"Português","Portuguese","Portugués"},
        {"Automático segue o idioma do telefone. Português, English e Español valem em qualquer país: escolha aqui e o launcher inteiro troca na hora, sem reiniciar o jogo.","Automatic follows the phone language. Portuguese, English and Spanish work in any country: pick here and the whole launcher switches at once, without restarting the game.","Automático sigue el idioma del teléfono. Portugués, English y Español valen en cualquier país: elige aquí y todo el launcher cambia al instante, sin reiniciar el juego."},
        {"Deixe em 720p, que é o tamanho original do jogo. 1440p/2160p deixam a imagem maior, mas pesam muito e derrubam o FPS. 480p/540p aqui NÃO deixam o jogo mais leve (o jogo ignora); pra aliviar de verdade use o 540p interno aqui embaixo.","Leave it at 720p, the game's original size. 1440p/2160p make the image bigger but weigh a lot and drop FPS. 480p/540p here do NOT make the game lighter (the game ignores them); for real relief use internal 540p below.","Déjalo en 720p, el tamaño original del juego. 1440p/2160p agrandan la imagen pero pesan mucho y derrumban los FPS. 480p/540p aquí NO alivian el juego (el juego los ignora); para alivio real usa el 540p interno de abajo."},
        {"Deixa o jogo mais leve borrando só o sombreamento, sem mexer no tamanho da tela. 2x2 é o equilíbrio recomendado. Desligado fica mais bonito e mais pesado; 4x4 é o mais leve e o mais borrado.","Makes the game lighter by blurring only the shading, without changing screen size. 2x2 is the recommended balance. Off looks better and weighs more; 4x4 is the lightest and blurriest.","Alivia el juego borrando solo el sombreado, sin cambiar el tamaño de pantalla. 2x2 es el equilibrio recomendado. Desactivado se ve mejor y pesa más; 4x4 es lo más ligero y borroso."},
        {"Alta é a imagem original. Baixa e Mínima deixam parede e personagem mais borrados de perto, mas usam menos memória. Só vale depois de fechar e abrir o jogo de novo.","High is the original image. Low and Minimum blur walls and characters up close but use less memory. Only applies after closing and reopening the game.","Alta es la imagen original. Baja y Mínima borran pared y personaje de cerca pero usan menos memoria. Solo vale tras cerrar y abrir el juego de nuevo."},
        {"Botão de emergência pro trecho pesado pesado: capa textura e sombreamento de uma vez pra segurar os 30 FPS e esquentar menos. A imagem fica mais borrada de propósito. Desligado volta ao normal. Só vale depois de fechar e abrir o jogo de novo.","Emergency button for heavy sections: cuts textures and shading at once to hold 30 FPS and heat less. The image gets blurrier on purpose. Off returns to normal. Only applies after closing and reopening the game.","Botón de emergencia para trecho pesado: recorta textura y sombreado de una vez para sostener 30 FPS y calentar menos. La imagen se borra a propósito. Desactivado vuelve a lo normal. Solo vale tras cerrar y abrir el juego de nuevo."},
        {"Deixa o jogo mais leve de verdade: ele desenha em 540p por dentro e estica pra tela. Fica um pouco borrado, mas o FPS segura bem melhor no trecho pesado. Só vale depois de fechar e abrir o jogo de novo.","Really makes the game lighter: it draws at 540p inside and stretches to the screen. A bit blurry, but FPS holds much better in heavy sections. Only applies after closing and reopening the game.","Alivia el juego de verdad: dibuja en 540p por dentro y estira a la pantalla. Un poco borroso, pero los FPS se sostienen mucho mejor en trecho pesado. Solo vale tras cerrar y abrir el juego de nuevo."},
        {"Ajustes que só atrapalham (frame gen e afins) foram escondidos: eles ficam no padrão provado e não precisam da sua atenção.","Settings that only get in the way (frame gen and similar) were hidden: they stay at the proven default and need no attention.","Los ajustes que solo estorban (frame gen y similares) fueron escondidos: quedan en el predeterminado probado y no necesitan tu atención."},
        {"Ligado gasta menos bateria e esquenta menos, cravando o jogo em 30 FPS com imagem mais leve. Desligado é o desempenho cheio, do jeito que o jogo foi testado. Se esquentar muito, ligue.","On uses less battery and heats less, locking the game at 30 FPS with a lighter image. Off is full performance, as the game was tested. If it heats too much, turn it on.","Activado gasta menos batería y calienta menos, bloqueando el juego en 30 FPS con imagen más ligera. Desactivado es el rendimiento completo, como se probó el juego. Si calienta mucho, actívalo."},
        {"30 é o original do Xbox 360 e o que segura sem esquentar. 60 só aguenta em menu e trecho leve; no trecho pesado pesado ele despenca. Acima de 60 é só pra testar.","30 is the Xbox 360 original and what holds without heating. 60 only holds in menus and light sections; in heavy sections it collapses. Above 60 is just for testing.","30 es el original de Xbox 360 y lo que se sostiene sin calentar. 60 solo aguanta en menú y tramo ligero; en trecho pesado se desploma. Por encima de 60 es solo para probar."},
        {"Os ajustes finos de bastidor (submit, shader, vsync e threads) foram escondidos: mexer neles só piorava o FPS. Eles ficam travados no padrão que foi provado no aparelho.","Fine backstage settings (submit, shader, vsync and threads) were hidden: touching them only made FPS worse. They stay locked at the default proven on the device.","Los ajustes finos de bastidor (submit, shader, vsync e hilos) fueron escondidos: tocarlos solo empeoraba los FPS. Quedan bloqueados en el predeterminado probado en el equipo."},
        {"Botões na tela pra jogar sem controle: mirar, atirar, correr, esquiva e o analógico. Dentro do jogo, o botão Editar deixa arrastar cada botão pra onde você quiser. Se usa controle físico, pode desligar.","On-screen buttons to play without a controller: aim, shoot, run, dodge and the stick. In game, the Edit button lets you drag each button anywhere. If you use a physical controller, you can turn it off.","Botones en pantalla para jugar sin mando: apuntar, disparar, correr, esquiva y el analógico. En el juego, el botón Editar deja arrastrar cada botón donde quieras. Si usas mando físico, puedes desactivarlo."},
        {"O quanto os botões da tela aparecem. Número maior = botão mais visível; menor = mais transparente.","How visible the on-screen buttons are. Bigger number = more visible; smaller = more transparent.","Cuánto se ven los botones en pantalla. Número mayor = más visible; menor = más transparente."},
        {"Tamanho dos botões da tela. A posição você arrasta no botão Editar, dentro do jogo.","Size of the on-screen buttons. Drag their position with the Edit button, in game.","Tamaño de los botones en pantalla. La posición se arrastra en el botón Editar, dentro del juego."},
        {"Os ajustes técnicos de bastidor foram escondidos: eles ficam no padrão provado, que é o mais rápido e o que não quebra o gráfico.","Technical backstage settings were hidden: they stay at the proven default, the fastest and the one that does not break graphics.","Los ajustes técnicos de bastidor fueron escondidos: quedan en el predeterminado probado, el más rápido y el que no rompe el gráfico."},
        {"Apagar","Delete","Borrar"},{"Cancelar","Cancel","Cancelar"},
        {"Desbloquear","Unlock","Desbloquear"},{"Restaurar","Restore","Restaurar"},
        {"Importar","Import","Importar"},{"Permitir","Allow","Permitir"},
        {"Agora nao","Not now","Ahora no"},{"Selecionar pasta","Select folder","Seleccionar carpeta"},
        {"Acesso aos arquivos","File access","Acceso a los archivos"},
        {"Apagar save?","Delete save?","¿Borrar partida?"},
        {"Desbloquear tudo?","Unlock everything?","¿Desbloquear todo?"},
        {"Restaurar backup do save?","Restore save backup?","¿Restaurar copia de la partida?"},
        {"Importar este save?","Import this save?","¿Importar esta partida?"},
        {"Nenhum save encontrado","No save found","Ninguna partida encontrada"},
        {"Não consegui abrir o seletor de arquivos","Could not open the file picker","No pude abrir el selector de archivos"},
        {"Configurações recomendadas aplicadas (driver e eco mantidos)","Recommended settings applied (driver and eco kept)","Ajustes recomendados aplicados (driver y eco mantenidos)"},
        {"Extraindo o pacote do jogo, aguenta aí…","Extracting the game package, hang on…","Extrayendo el paquete del juego, espera…"},
        {"sem limite","no limit","sin límite"},{"desl.","off","desact."},
        {"Personalizado","Custom","Personalizado"},
        {"Personalizado (seu driver)","Custom (your driver)","Personalizado (tu driver)"},
        {"Turnip (Adreno)","Turnip (Adreno)","Turnip (Adreno)"},
        {"PowerVR (IMG)","PowerVR (IMG)","PowerVR (IMG)"},
        {"Driver","Driver","Driver"},
        {"Xbox 360 · HD Remaster completo","Xbox 360 · complete HD Remaster","Xbox 360 · HD Remaster completo"},
        };
        for (String[] r : rows) TR.put(r[0], new String[]{r[1], r[2]});
    }
    static String tr(String text) {
        if (text == null || "pt".equals(LANG)) return text;
        String[] v = TR.get(text);
        if (v != null) return "es".equals(LANG) ? v[1] : v[0];
        // Card titles arrive as "/  Title".
        if (text.startsWith("/  ")) {
            String[] w = TR.get(text.substring(3));
            if (w != null) return "/  " + ("es".equals(LANG) ? w[1] : w[0]);
        }
        return text;
    }
    static String[] trAll(String[] labels) {
        if ("pt".equals(LANG)) return labels;
        String[] out = new String[labels.length];
        for (int i = 0; i < labels.length; i++) out[i] = tr(labels[i]);
        return out;
    }
    /** 1.0 i18n completo: texto dinamico (status/toast/erro) nos
     *  tres idiomas. tr() so casa texto identico ao dicionario;
     *  frase montada com nome/tamanho/pasta tem que passar aqui,
     *  senao fica em portugues com o launcher em en/es. */
    static String t(String pt, String en, String es) {
        return "es".equals(LANG) ? es : "en".equals(LANG) ? en : pt;
    }
    // Defaults provados no aparelho (beta1). DEVEM bater com os
    // defaults nativos: se o rehd-options.txt faltar/estiver velho,
    // o nativo cai nos mesmos valores -- nada de VRS desligado,
    // driver do sistema ou submit agrupado por divergencia.
    private static final int DEFAULT_FPS_CAP = 30;
    private static final int DEFAULT_RES_HEIGHT = 720;
    private static final int DEFAULT_FRAME_GEN = 1;
    private static final int DEFAULT_VRS = 2;          // 2x2
    private static final int DEFAULT_SUBMIT = 2;       // coalescido 8ms
    private static final int DEFAULT_ASYNC_SHADERS = 1;
    private static final String DEFAULT_DRIVER = "radv";
    private static final int DEFAULT_SUSTAINED = 0;
    private static final int DEFAULT_FIFO = 0;  // NACHO_FENCE: mailbox padrao (FIFO bloqueava a fila, fence ~500ms)
    /** HD Remaster 360 release 0.0.0.5 (Title ID 43430841). */
    static final long EXPECTED_XEX_SIZE = 16297984L;
    /** Kept only for legacy status text; not a detection gate. */
    static final String TITLE_ARC = "default.xex";
    static final long EXPECTED_TITLE_ARC_SIZE = EXPECTED_XEX_SIZE;

    /** default.xex em qualquer caixa (RGH costuma vir Default.xex). */
    static File findXex(File dir) {
        if (dir == null || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase("default.xex")
                    && f.length() > 1024 * 1024) return f;
        }
        return null;
    }

    /**
     * Pasta do HD Remaster extraido: default.xex do tamanho certo,
     * ou xex grande com dados do jogo ao lado (subpasta/arquivo
     * grande) -- a copia PT-BR RGH do professor nao tem o
     * Title.arc do Revelations 2 que a alfa 0.1 exigia.
     */
    static boolean isGameDir(File dir) {
        File xex = findXex(dir);
        if (xex == null) return false;
        // vc38: qualquer default.xex grande vale (versoes/regioes
        // mudam tamanho; amigo nao reconhecia e pedia pasta de novo)
        if (xex.length() > 1024 * 1024) return true;
        if (xex.length() == EXPECTED_XEX_SIZE) return true;
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            String n = f.getName();
            if (n.equals("rehd-data") || n.equals("driver")) continue;
            if (f.isDirectory()) return true;
            if (f.isFile() && !f.equals(xex)
                    && f.length() > 10L * 1024 * 1024) return true;
        }
        return false;
    }

    /** Acha a pasta do jogo dentro de subpastas (ate depth). */
    static File resolveGameDir(File dir, int depth) {
        if (dir == null || depth < 0 || !dir.isDirectory()) return null;
        if (isGameDir(dir)) return dir;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory() && !f.getName().startsWith(".")
                    && !f.getName().equals("rehd-data")
                    && !f.getName().equals("driver")) {
                File found = resolveGameDir(f, depth - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    // Palette (alfa6 premium): blood red + near-black glass, to
    // match the Claire/Moira key art the professor sent.
    private static final int BG_DEEP = 0xFF12030A;   // near-black red
    private static final int BG_PANEL = 0xD92A0A14;  // translucent glass
    private static final int NEON_CYAN = 0xFFFF4D5E;    // blood-red trim
    private static final int REHD_RED = 0xFFE11D2E;  // play-button accent
    private static final int REHD_RED_DARK = 0xFF7F1D1D;
    private static final int TEXT_MAIN = 0xFFFFF5F5;
    private static final int TEXT_DIM = 0xFFFFD9DE;

    private static final String PREFS = "rehd_options";
    private static final String[] TAB_TITLES =
            {"Jogo", "Imagem", "Desempenho", "Sistema", "Driver GPU", "Pasta do jogo", "Conquistas", "Logs", "Créditos"};
    private static final String[] SECTION_ICONS =
            {"\u25B6", "\u25A6", "\u25D0", "\u2699", "\u25A4", "\u25A1", "\u2605", "\u2630", "\u2605"};
    private static final int[] FPS_CAPS = {30, 60, 90, 120, 0};
    private static final String[] FPS_LABELS =
            {"30 FPS (original do 360)", "60 FPS (experimental)", "90 FPS",
            "120 FPS", "Ilimitado"};
    // Unified internal resolution (Graficos tab): heights below 720 use
    // the guest video mode (kernel clamps to >=640x480, so 854x480 is
    // the floor), above 720 use the SDK integer draw scale.
    private static final int[] RES_HEIGHTS = {480, 540, 720, 1440, 2160};
    private static final String[] RES_LABELS = {
            "854x480 (só modo reportado)", "960x540 (só modo reportado)",
            "1280x720 (padrão)",
            "2560x1440 (pesado)", "3840x2160 (muito pesado)"};
    private static final int[] FRAME_GENS = {1, 2};
    private static final String[] FRAME_GEN_LABELS =
            {"Desligado", "2x (experimental)"};
    // Performance A/B toggles: 0 = fast path (default), 1 = accurate.
    private static final int[] TOGGLES = {0, 1};
    private static final String[] MEMEXPORT_LABELS =
            {"Desligado (rápido)", "Ligado (preciso)"};
    private static final String[] OCCLUSION_LABELS =
            {"Contagem falsa (rápido)", "Real (preciso)"};
    private static final String[] ANISO_LABELS =
            {"Desligado (rápido)", "8x (nítido)"};
    // Custom Vulkan driver: 0 = system, 1 = RADV Xclipse (default,
    // embedded in the APK), 2 = MaliSX2 (embedded, GPU Mali only).
    // A newer .so dropped in /sdcard/REHDRemaster/driver/ wins.
    private static final String[] SKIP_INCOMPLETE_LABELS =
            {"Apresentar (suave)", "Pular frame (padrão SDK)"};
    private static final int[] PIPELINE_THREADS = {1, 2, 4};
    private static final String[] PIPELINE_THREADS_LABELS =
            {"1 (leve)", "2 (recomendado)", "4 (compila rápido)"};
    // 1.0: turnip (Adreno/Snapdragon), powervr (IMG) e custom
    // (driver do usuario) usam o mesmo loader+hook do RADV/MaliSX2;
    // o .so vem da pasta driver/ (zip AdrenoTools ou .so solto).
    private static final String[] DRIVER_VALUES = {"system", "radv", "mali",
            "radv_new", "turnip", "powervr", "custom", "import", "panvk_frist", "panvk_faux"};
    private static final String[] DRIVER_LABELS =
            {"Sistema", "RADV Xclipse", "MaliSX2 (GPU Mali)",
             "RADV novo 1fb017b", "Turnip (Adreno)",
             "PowerVR (IMG)", "Personalizado (seu driver)", "Importar", "PanVK-Frist", "PanVK-Faux1"};
    static String DRIVER_DIR = GAME_DIR + "/driver";
    // Alfa4 VRS: fragment shading rate cut (480p-class shading cost).
    private static final int[] VRS_VALUES = {0, 1, 2, 3, 4};
    private static final String[] VRS_LABELS = {
            "Desligado (720p cheio)", "2x1 (leve)",
            "2x2 (tipo 480p, recomendado)", "4x2 (extremo)",
            "4x4 (capado, modo leve)"};
    // beta0.15.3: textura 0=alta 1=baixa 2=minima (2 mips)
    private static final int[] TEXTURE_VALUES = {0, 1, 2};

    private MansionView mansionLauncher;
    private TextView status;
    private TextView reportText;
    private Spinner fpsSpinner;
    private Spinner resSpinner;
    private Spinner frameGenSpinner;
    private Spinner memexportSpinner;
    private Spinner occlusionSpinner;
    private Spinner anisoSpinner;
    private Spinner submitSpinner;
    private Spinner skipIncompleteSpinner;
    private Spinner pipelineThreadsSpinner;
    private Spinner clearPageSpinner;
    private Spinner affinitySpinner;
    private Spinner msaaSpinner;
    private Spinner asyncShaderSpinner;
    private Spinner adpfSpinner;
    private Spinner driverSpinner;
    private Spinner vrsSpinner;
    private Spinner fifoSpinner;
    private Spinner gammaSpinner;
    private Spinner unclippedSpinner;
    private Spinner sustainedSpinner;
    private Spinner touchHudSpinner;
    private Spinner touchOpacitySpinner;
    private Spinner touchSizeSpinner;
    private Spinner ecoSpinner;  // beta2 modo economia
    private Button ecoHomeButton;  // beta4: eco visivel na tela inicial
    private Spinner textureSpinner;  // beta3 texture_quality
    private boolean firstRunPromptShown;  // beta0.15.1 primeiro uso
    private Spinner skipDumpSpinner;  // beta0.15.0 A/B trecho pesado teste 1
    private Spinner skipMirrorNotexSpinner;  // beta0.15.0 A/B trecho pesado teste 2
    private Spinner raidLightSpinner;  // beta0.15.3 modo leve
    private Spinner downscaleSpinner;  // beta0.15.4 interno 540p (3/4)
    private Spinner langSpinner;  // 1.0 idioma manual auto/pt/en/es
    private String driverOrigin = "";
    private TextView driverStatus;
    private TextView driverChip;  // beta9: chip de estado do driver (C)
    private boolean driverExtracting;
    private boolean packageExtracting;
    private boolean packageScanning;
    private long lastAutoScanMs;
    private String detectionHint = "";
    private String packageStatus = "";
    private String packageTriedSignature = "";
    private final java.util.Set<String> dlcTriedSignatures =
            new java.util.HashSet<>();
    private int lastDlcCountLogged = -1;
    private PagerScrollView pager;
    private final List<View> pages = new ArrayList<>();
    private final List<TextView> topTabViews = new ArrayList<>();
    private TabBarPremium tabBar;  // beta9: barra de abas premium (B)
    private Button playButton;     // beta9: pulso de glow do JOGAR (A)
    private android.animation.ObjectAnimator playPulse;
    private View playCardRow;      // beta9: cascata de entrada (A)
    private final List<Runnable> pillRefreshers = new ArrayList<>();
    private TextView clockView;
    private TextView specView;
    private PremiumWidgets.PremiumGaugeView gaugeRes;
    private PremiumWidgets.PremiumGaugeView gaugeFps;
    private PremiumWidgets.PremiumGaugeView gaugeVrs;
    private int currentPage = 0;

    /**
     * Horizontal pager: one full-width page per tab, snaps to the nearest
     * page on release and to the next/previous page on a fling.
     */
    private final class PagerScrollView extends HorizontalScrollView {
        private boolean flingHandled;
        private boolean touchDown;
        // Rede de seguranca do snap (controle): qualquer rolagem
        // horizontal que pare fora de uma pagina inteira (analogico
        // do HorizontalScrollView, foco revelado no vizinho, etc.)
        // encaixa na pagina mais proxima 200 ms depois de parar.
        // Durante swipe/smoothScroll as mudancas de scroll reagendam
        // o cheque, entao ele nunca briga com a animacao nem com o
        // dedo (touchDown reagenda de novo).
        private final Runnable settleSnap = () -> {
            if (touchDown) {
                postDelayed(this.settleSnap, 200);
                return;
            }
            int width = getWidth();
            if (width <= 0) return;
            int x = getScrollX();
            if (x % width != 0) {
                int page = Math.round((float) x / width);
                Diag.log("NACHO_PAD_NAV snap-settle x=" + x
                        + " page=" + page);
                goToPage(page, true);
            }
        };

        PagerScrollView() {
            super(MainActivity.this);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(View.OVER_SCROLL_NEVER);
            setFillViewport(true);
        }

        @Override
        public void fling(int velocityX) {
            int page = currentPage;
            if (velocityX > 700) {
                page++;
            } else if (velocityX < -700) {
                page--;
            }
            flingHandled = true;
            goToPage(page, true);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                flingHandled = false;
            }
            boolean handled = super.onTouchEvent(event);
            int action = event.getActionMasked();
            touchDown = action != MotionEvent.ACTION_UP
                    && action != MotionEvent.ACTION_CANCEL;
            if ((action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) && !flingHandled) {
                int width = getWidth();
                if (width > 0) {
                    goToPage(Math.round((float) getScrollX() / width), true);
                }
            }
            return handled;
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldl, int oldt) {
            super.onScrollChanged(l, t, oldl, oldt);
            int width = getWidth();
            if (width > 0) {
                // beta9 (B): indicador desliza colado no dedo
                // (progresso fracionario); o topo Jogo/Ajustes
                // continua binario, pela pagina assentada.
                if (tabBar != null) {
                    tabBar.setPageProgress((float) l / width);
                }
                updateTabIndicator(Math.round((float) l / width));
            }
            removeCallbacks(settleSnap);
            postDelayed(settleSnap, 200);
        }

        // Foco de controle/teclado: revelar um item focado nunca pode
        // parar com metade da aba vizinha na tela (comportamento
        // padrao do HorizontalScrollView: rola so o suficiente pra
        // mostrar o retangulo). Aqui a pagina dona do retangulo
        // vira a pagina inteira, via goToPage.
        @Override
        public boolean requestChildRectangleOnScreen(View child,
                android.graphics.Rect rectangle, boolean immediate) {
            int width = getWidth();
            if (width <= 0 || rectangle == null) {
                return super.requestChildRectangleOnScreen(child,
                        rectangle, immediate);
            }
            int page = Math.max(0, Math.min(pages.size() - 1,
                    rectangle.left / width));
            if (page != currentPage || getScrollX() != page * width) {
                Diag.log("NACHO_PAD_NAV focus-reveal page=" + page
                        + " from=" + currentPage);
                goToPage(page, !immediate);
            }
            return true;
        }

        // DPAD com o pager focado troca de aba inteira, sem o
        // arrowScroll padrao que anda um pedaco e para no meio.
        @Override
        public boolean arrowScroll(int direction) {
            if (direction == View.FOCUS_LEFT
                    || direction == View.FOCUS_RIGHT) {
                int page = currentPage
                        + (direction == View.FOCUS_RIGHT ? 1 : -1);
                Diag.log("NACHO_PAD_NAV dpad-pager page=" + page);
                goToPage(page, true);
                return true;
            }
            return super.arrowScroll(direction);
        }
    }

    // ---- Controle (GameSir X5 Lite USB-C e afins) no launcher ----
    // L1/L2 = aba anterior, R1/R2 = proxima aba (sem wrap: para na
    // primeira/ultima, igual ao swipe). DPAD segue navegando o foco
    // normalmente; o snap do pager garante aba inteira. Analogico
    // pro lado (esquerdo ou direito) troca de aba inteira ao passar
    // de 65% e so rearma quando volta pra perto do centro -- nunca
    // arrasta o pager ate a metade. Gatilho analogico (L2/R2 como
    // eixo, comum no modo Android) tambem troca de aba.
    private int padStickDir;
    private boolean padTriggerL;
    private boolean padTriggerR;
    private int padLoggedDeviceId = -1;

    private void padTabStep(int delta, String source) {
        int from = currentPage;
        goToPage(from + delta, true);
        Diag.log("NACHO_PAD_NAV " + source + " from=" + from
                + " to=" + currentPage);
    }

    private boolean mansionPadKey(KeyEvent event) {
        if (mansionLauncher == null
                || mansionLauncher.getParent() == null) {
            return false;
        }
        String action = null;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_L2:
                action = "tab-"; break;
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_R2:
                action = "tab+"; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: action = "left"; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: action = "right"; break;
            case KeyEvent.KEYCODE_DPAD_UP: action = "up"; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: action = "down"; break;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                action = "confirm"; break;
            case KeyEvent.KEYCODE_BUTTON_B:
                action = "back"; break;
            default:
                return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0) {
            Diag.log("mansion pad " + action);
            mansionLauncher.padNav(action);
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mansionPadKey(event)) return true;
        int code = event.getKeyCode();
        int delta = 0;
        String name = null;
        if (code == KeyEvent.KEYCODE_BUTTON_L1
                || code == KeyEvent.KEYCODE_BUTTON_L2) {
            delta = -1;
            name = code == KeyEvent.KEYCODE_BUTTON_L1 ? "L1" : "L2";
        } else if (code == KeyEvent.KEYCODE_BUTTON_R1
                || code == KeyEvent.KEYCODE_BUTTON_R2) {
            delta = 1;
            name = code == KeyEvent.KEYCODE_BUTTON_R1 ? "R1" : "R2";
        }
        if (delta != 0 && pager != null && !pages.isEmpty()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0) {
                padTabStep(delta, "key=" + name);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        int source = event.getSource();
        boolean pad = (source & (InputDevice.SOURCE_JOYSTICK
                | InputDevice.SOURCE_GAMEPAD)) != 0;
        if (pad && event.getActionMasked() == MotionEvent.ACTION_MOVE
                && mansionLauncher != null
                && mansionLauncher.getParent() != null) {
            if (event.getDeviceId() != padLoggedDeviceId) {
                padLoggedDeviceId = event.getDeviceId();
                InputDevice device = event.getDevice();
                Diag.log("mansion pad device="
                        + (device != null ? device.getName() : "?"));
            }
            float lt = Math.max(
                    event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_BRAKE));
            float rt = Math.max(
                    event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_GAS));
            if (lt > 0.5f && !padTriggerL) {
                padTriggerL = true;
                mansionLauncher.padNav("tab-");
            } else if (lt < 0.25f) padTriggerL = false;
            if (rt > 0.5f && !padTriggerR) {
                padTriggerR = true;
                mansionLauncher.padNav("tab+");
            } else if (rt < 0.25f) padTriggerR = false;
            float hx = event.getAxisValue(MotionEvent.AXIS_HAT_X);
            float hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
            float x = Math.abs(hx) > 0.3f ? hx
                    : event.getAxisValue(MotionEvent.AXIS_X);
            float y = Math.abs(hy) > 0.3f ? hy
                    : event.getAxisValue(MotionEvent.AXIS_Y);
            int dir = 0;
            String act = null;
            if (Math.abs(x) >= 0.5f && Math.abs(x) >= Math.abs(y)) {
                dir = x > 0 ? 1 : -1; act = x > 0 ? "right" : "left";
            } else if (Math.abs(y) >= 0.5f) {
                dir = y > 0 ? 2 : -2; act = y > 0 ? "down" : "up";
            }
            if (dir == 0 && Math.abs(x) < 0.35f && Math.abs(y) < 0.35f) {
                padStickDir = 0;
            } else if (dir != 0 && padStickDir != dir) {
                padStickDir = dir;
                Diag.log("mansion pad " + act + " (motion)");
                mansionLauncher.padNav(act);
            }
            return true;
        }
        if (pad && event.getActionMasked() == MotionEvent.ACTION_MOVE
                && pager != null && !pages.isEmpty()) {
            if (event.getDeviceId() != padLoggedDeviceId) {
                padLoggedDeviceId = event.getDeviceId();
                InputDevice device = event.getDevice();
                Diag.log("NACHO_PAD_NAV device="
                        + (device != null ? device.getName() : "?")
                        + " id=" + padLoggedDeviceId);
            }
            float lt = Math.max(
                    event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_BRAKE));
            float rt = Math.max(
                    event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_GAS));
            if (lt > 0.5f && !padTriggerL) {
                padTriggerL = true;
                padTabStep(-1, "axis=L2");
            } else if (lt < 0.25f) {
                padTriggerL = false;
            }
            if (rt > 0.5f && !padTriggerR) {
                padTriggerR = true;
                padTabStep(1, "axis=R2");
            } else if (rt < 0.25f) {
                padTriggerR = false;
            }
            if (lt > 0.25f || rt > 0.25f) return true;

            float x = dominantAxis(event, MotionEvent.AXIS_X,
                    MotionEvent.AXIS_Z, MotionEvent.AXIS_HAT_X);
            float y = dominantAxis(event, MotionEvent.AXIS_Y,
                    MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.35f) padStickDir = 0;
            if (Math.abs(x) >= 0.5f && Math.abs(x) >= Math.abs(y)) {
                int dir = x > 0 ? 1 : -1;
                if (padStickDir != dir) {
                    padStickDir = dir;
                    padTabStep(dir, "stick-x="
                            + String.format(java.util.Locale.US,
                                    "%.2f", x));
                }
                return true;
            }
            // Horizontal dominante abaixo do limiar: consome pra o
            // HorizontalScrollView nao arrastar o pager ate a metade
            // da aba. Vertical dominante passa: rola a aba por dentro.
            if (Math.abs(x) > 0.30f && Math.abs(x) > Math.abs(y)) {
                return true;
            }
        }
        return super.dispatchGenericMotionEvent(event);
    }

    private static float dominantAxis(MotionEvent event, int a,
            int b, int c) {
        float va = event.getAxisValue(a);
        float vb = event.getAxisValue(b);
        float vc = event.getAxisValue(c);
        float best = va;
        if (Math.abs(vb) > Math.abs(best)) best = vb;
        if (Math.abs(vc) > Math.abs(best)) best = vc;
        return best;
    }

    private void goToPage(int page, boolean smooth) {
        page = Math.max(0, Math.min(pages.isEmpty() ? TAB_TITLES.length - 1 : pages.size() - 1, page));
        int previous = currentPage;
        currentPage = page;
        updateTabIndicator(page);
        // beta9 (B): sem rolagem suave nao ha scroll pra dirigir o
        // indicador da barra -- posiciona direto.
        if (tabBar != null && (!smooth || pager == null
                || pager.getWidth() == 0)) {
            tabBar.setSelected(page, false);
        }
        if (pager != null && pager.getWidth() > 0) {
            int x = page * pager.getWidth();
            if (smooth) {
                pager.smoothScrollTo(x, 0);
            } else {
                pager.scrollTo(x, 0);
            }
        }
        if (page == pages.size() - 1) {
            refreshReports();
        }
        // beta9 (A): realce de entrada da pagina, por cima do
        // smoothScroll que continua mandando.
        if (smooth && page != previous && page < pages.size()) {
            PremiumTheme.animateTabEnter(pages.get(page),
                    page > previous ? 1 : -1);
        }
    }

    private void updateTabIndicator(int active) {
        // beta9 (B): a fileira de icones virou TabBarPremium, dirigida
        // pelo progresso do pager; aqui so o topo Jogo/Ajustes.
        for (int i = 0; i < topTabViews.size(); i++) {
            boolean sel = (i == 0 && active == 0) || (i == 1 && active != 0);
            TextView tab = topTabViews.get(i);
            tab.setTextColor(sel ? 0xFF1A0406 : TEXT_DIM);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setBackground(sel ? new SkewDrawable(Color.WHITE)
                    : new SkewDrawable(0x00000000));
        }
    }

    /** Parallelogram faixa inclinada (aba ativa estilo referencia). */
    private final class SkewDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        SkewDrawable(int color) { paint.setColor(color); }
        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float skew = dp(14);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(b.left + skew, b.top);
            path.lineTo(b.right, b.top);
            path.lineTo(b.right - skew, b.bottom);
            path.lineTo(b.left, b.bottom);
            path.close();
            canvas.drawPath(path, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
        }
        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** Card translucido com cantos cortados (clip path). */
    private final class CutCard extends LinearLayout {
        CutCard() {
            super(MainActivity.this);
            setOrientation(VERTICAL);
            setPadding(dp(16), dp(12), dp(16), dp(14));
            setWillNotDraw(false);
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            float w = getWidth(), h = getHeight(), c = dp(18);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(c, 0); path.lineTo(w, 0); path.lineTo(w, h - c);
            path.lineTo(w - c, h); path.lineTo(0, h); path.lineTo(0, c);
            path.close();
            android.graphics.Paint fill = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            fill.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    new int[]{0xF24A1626, 0xF22A0A14, 0xF216060C},
                    new float[]{0f, 0.45f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawPath(path, fill);
            android.graphics.Paint stroke = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(1));
            stroke.setColor(PremiumTheme.CARD_STROKE_ACTIVE);
            canvas.drawPath(path, stroke);
            // beta9 (A, opcao conservadora): filete de luz no topo,
            // mantendo o canto cortado que e a identidade do card.
            android.graphics.Paint hairline = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            hairline.setColor(PremiumTheme.CARD_HAIRLINE);
            hairline.setStrokeWidth(dp(1));
            canvas.drawLine(c, dp(1), w - dp(6), dp(1), hairline);
            super.onDraw(canvas);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Fullscreen.apply(this);
        if (!Integrity.ok(this)) {
            Integrity.showBlocked(this);
            return;
        }
        // beta0.15.1 primeiro uso: pasta salva vence; quem ja tem
        // /sdcard/REHDRemaster com jogo/save nao ve fluxo nenhum.
        // Instalacao nova: permissao de todos os arquivos e depois
        // seletor de pasta (onResume), sem criar/mover na mao.
        SharedPreferences bootPrefs =
                getSharedPreferences(PREFS, MODE_PRIVATE);
        // 1.0: idioma manual salvo vence o automatico do telefone;
        // resolver antes de montar qualquer texto da UI.
        LANG = resolveLang(bootPrefs.getString("launcher_lang", "auto"));
        String savedDir = bootPrefs.getString("game_dir", null);
        if (savedDir != null && !savedDir.isEmpty()) {
            setGameDir(savedDir);
        } else if (existingDefaultInstall()) {
            bootPrefs.edit().putBoolean("first_run_done", true).apply();
        }
        if (!firstRunPending()) {
            ensureGameFolder();
        }
        Diag.log("device " + deviceSummary());
        Diag.log("MainActivity.onCreate enter " + APP_VERSION
                + ", sdk=" + Build.VERSION.SDK_INT);

        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            Diag.logThrowable("uncaught in " + thread.getName(), error);
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });

        FrameLayout frame = new FrameLayout(this);
        // vc6: sem flash do launcher antigo -- fundo preto ate o
        // Mansion pintar; arte/scrim/root nativos nao entram na tela
        // (root so e construido pros spinners/opcoes, fora da arvore).
        frame.setBackgroundColor(Color.BLACK);
        // vc7: scrim/glow do tema antigo fora do frame (flash Rev2).


        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        fpsSpinner = optionSpinner(FPS_LABELS,
                indexOf(FPS_CAPS, prefs.getInt("fps_cap", DEFAULT_FPS_CAP),
                        DEFAULT_FPS_CAP));
        // Migrate old prefs: resolution_scale>1 wins, else video_mode.
        int migratedHeight = prefs.getInt("resolution_height", 0);
        if (migratedHeight == 0) {
            int oldScale = prefs.getInt("resolution_scale", 1);
            migratedHeight = oldScale > 1 ? oldScale * 720
                    : prefs.getInt("video_mode", 720);
        }
        resSpinner = optionSpinner(RES_LABELS,
                indexOf(RES_HEIGHTS, migratedHeight));
        frameGenSpinner = optionSpinner(FRAME_GEN_LABELS,
                indexOf(FRAME_GENS, prefs.getInt("frame_gen", 1)));
        memexportSpinner = optionSpinner(MEMEXPORT_LABELS,
                indexOf(TOGGLES, prefs.getInt("memexport_readback", 0)));
        occlusionSpinner = optionSpinner(OCCLUSION_LABELS,
                indexOf(TOGGLES, prefs.getInt("occlusion_query", 0)));
        anisoSpinner = optionSpinner(ANISO_LABELS,
                indexOf(TOGGLES, prefs.getInt("anisotropic", 0)));
        // Alfa5: coalesced submit (8 ms window) is the new default --
        // grouped starved the GPU, per-buffer breaks the render pass
        // at every primary buffer. New pref key so the old default
        // does not stick.
        submitSpinner = optionSpinner(
                new String[]{"Agrupado", "A cada buffer",
                        "Coalescido 8ms (recomendado)",
                        "Coalescido 4ms (teste engasgo)",
                        "Coalescido 16ms (teste engasgo)"},
                indexOf(new int[]{0, 1, 2, 3, 4},
                        prefs.getInt("submit_each_buffer_v3", DEFAULT_SUBMIT),
                        DEFAULT_SUBMIT));
        skipIncompleteSpinner = optionSpinner(SKIP_INCOMPLETE_LABELS,
                indexOf(TOGGLES, prefs.getInt("skip_incomplete_frames", 0)));
        pipelineThreadsSpinner = optionSpinner(PIPELINE_THREADS_LABELS,
                indexOf(PIPELINE_THREADS, prefs.getInt("pipeline_threads", 2)));
        clearPageSpinner = optionSpinner(
                new String[]{"Desligado (rápido)", "Ligado (padrão SDK)"},
                indexOf(TOGGLES, prefs.getInt("clear_page_state", 0)));
        affinitySpinner = optionSpinner(
                new String[]{"Desligado", "Ligado (recomendado)"},
                indexOf(TOGGLES, prefs.getInt("affinity", 1)));
        msaaSpinner = optionSpinner(
                new String[]{"Desligado (rápido)", "Ligado (nativo 2x)"},
                indexOf(TOGGLES, prefs.getInt("msaa2x", 0)));
        // debug3: async compile + startup precompile is the pair that
        // keeps first-appearance pipelines off the frame path. New
        // pref key so the old sync default does not stick.
        asyncShaderSpinner = optionSpinner(
                new String[]{"Síncrono (trava na 1ª vez)",
                        "Assíncrono + pré-compilar (recomendado)"},
                indexOf(TOGGLES,
                        prefs.getInt("async_shaders_v2", DEFAULT_ASYNC_SHADERS),
                        DEFAULT_ASYNC_SHADERS));
        adpfSpinner = optionSpinner(
                new String[]{"Desligado", "Ligado (recomendado)"},
                indexOf(TOGGLES, prefs.getInt("adpf", 1)));
        // Same pref key as alfa6: a saved "radv"/"system" keeps its
        // meaning, "mali" is new, and the default stays RADV (the
        // professor's S24 FE / Xclipse). Unknown values -> RADV.
        // beta0.15.6: sem escolha salva, driver certo pelo aparelho
        // detectado (Xclipse->RADV, Mali->MaliSX2, resto->Sistema).
        driverSpinner = optionSpinner(DRIVER_LABELS,
                driverIndex(initialDriverChoice(prefs)));
        vrsSpinner = optionSpinner(VRS_LABELS,
                indexOf(VRS_VALUES, prefs.getInt("vrs", DEFAULT_VRS),
                        DEFAULT_VRS));
        fifoSpinner = optionSpinner(
                new String[]{"Mailbox (padrão)", "FIFO"},
                // Alfa12: FIFO vira o padrao (fila absorve o
                // jitter de producao a 30 fps); chave nova pra
                // quem tinha mailbox salvo herdar o novo padrao.
                indexOf(TOGGLES,
                        prefs.getInt("fifo_present_v3", DEFAULT_FIFO),
                        DEFAULT_FIFO));
        ecoSpinner = optionSpinner(
                new String[]{"Desligado", "Ligado (bateria/calor)"},
                indexOf(TOGGLES, prefs.getInt("eco_mode", 0)));
        textureSpinner = optionSpinner(
                new String[]{"Alta (padrão)", "Baixa (leve, borra)",
                        "Mínima (capada, trecho pesado)"},
                indexOf(TEXTURE_VALUES,
                        prefs.getInt("texture_quality", 0)));
        raidLightSpinner = optionSpinner(
                new String[]{"Desligado (padrão)",
                        "Ligado (capar textura/pixel)"},
                indexOf(TOGGLES, prefs.getInt("raid_light", 0)));
        // beta0.15.4: downscale interno real 3/4 (960x540 host),
        // default desligado = beta0.15.3. Nao e o 480/540p
        // reportado: aqui o render target encolhe de verdade.
        downscaleSpinner = optionSpinner(
                new String[]{"Desligado (padrão, 720p interno)",
                        "Ligado (540p interno, 3/4)"},
                indexOf(TOGGLES, prefs.getInt("downscale_3_4", 0)));
        // beta0.15.0 A/B bug grafico trecho pesado: default ligado = atual.
        // Teste 1: skip_dump desligado (dump volta).
        // Teste 2: skip_mirror_notex desligado (espelho volta).
        skipDumpSpinner = optionSpinner(
                new String[]{"Desl. (dump volta, teste 1)",
                        "Ligado (padrão)"},
                indexOf(TOGGLES, prefs.getInt("skip_dump", 1), 1));
        skipMirrorNotexSpinner = optionSpinner(
                new String[]{"Desl. (espelho volta, teste 2)",
                        "Ligado (padrão)"},
                indexOf(TOGGLES, prefs.getInt("skip_mirror_notex", 1), 1));
        gammaSpinner = optionSpinner(
                new String[]{"Preciso (UNORM16)", "Rápido (sRGB)"},
                indexOf(TOGGLES, prefs.getInt("gamma_fast", 0)));
        unclippedSpinner = optionSpinner(
                new String[]{"Desligado (padrão SDK)", "Ligado (CPU)"},
                indexOf(TOGGLES, prefs.getInt("unclipped_cpu_v2", 1)));
        // Alfa6 heat: sustained mode held clocks up (+2 degrees).
        sustainedSpinner = optionSpinner(
                new String[]{"Desligado (menos calor, recomendado)",
                        "Ligado (clock travado)"},
                indexOf(TOGGLES,
                        prefs.getInt("sustained_mode", DEFAULT_SUSTAINED),
                        DEFAULT_SUSTAINED));
        // Alfa11: HUD touch com icones por acao (sem botao de Xbox),
        // layout arrastavel dentro do jogo (botao Editar no topo).
        touchHudSpinner = optionSpinner(
                new String[]{"Desligado", "Ligado (recomendado sem controle)"},
                indexOf(TOGGLES, prefs.getInt("touch_hud", 1)));
        touchOpacitySpinner = optionSpinner(
                new String[]{"35%", "50%", "65%", "80%"},
                indexOf(new int[]{35, 50, 65, 80},
                        prefs.getInt("touch_hud_opacity", 50)));
        touchSizeSpinner = optionSpinner(
                new String[]{"80%", "100%", "120%", "140%"},
                indexOf(new int[]{80, 100, 120, 140},
                        prefs.getInt("touch_hud_size", 100)));
        // 1.0: seletor manual de idioma (auto/pt/en/es). Rotulos
        // nos tres idiomas; English/Espanol ficam no nome proprio.
        langSpinner = optionSpinner(
                new String[]{"Automático (telefone)", "Português",
                        "English", "Español"},
                langIndex(prefs.getString("launcher_lang", "auto")));

        // ---- Launcher estilo referencia (PES recomp), paleta Rev2 ----
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(10), dp(22), dp(14));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        String[] topTitles = {"Jogo", "Ajustes"};
        for (int i = 0; i < topTitles.length; i++) {
            final int idx = i;
            TextView tab = label(topTitles[i], 20);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(26), dp(6), dp(26), dp(6));
            tab.setOnClickListener(v -> goToPage(idx == 0 ? 0 : 1, true));
            topTabViews.add(tab);
            topBar.addView(tab);
        }
        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        // beta9 (C+B): versao vira chip no topo (saiu da fileira de
        // abas, que agora e a TabBarPremium de largura toda).
        TextView versionChip = PremiumWidgets.versionChip(this, APP_VERSION);
        LinearLayout.LayoutParams vcp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        vcp.setMargins(0, 0, dp(10), 0);
        vcp.gravity = Gravity.CENTER_VERTICAL;
        topBar.addView(versionChip, vcp);
        TextView lang = label("\u25CE  " + ("pt".equals(LANG) ? "PT-BR" : "es".equals(LANG) ? "ES" : "EN"), 14);
        lang.setTextColor(0xFF1A0406);
        lang.setTypeface(Typeface.DEFAULT_BOLD);
        lang.setPadding(dp(16), dp(7), dp(16), dp(7));
        lang.setBackground(PremiumTheme.whiteChipBackground(this));  // beta9 (A)
        lang.setElevation(dp(4));
        // 1.0: tocar no chip alterna pt -> en -> es -> auto, pro
        // seletor da aba Sistema nao ser o unico caminho.
        lang.setOnClickListener(v -> {
            String cur = getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString("launcher_lang", "auto");
            int next = (langIndex(cur) + 1) % LANG_VALUES.length;
            applyLanguageSelection(next);
        });
        topBar.addView(lang);
        TextView folderTop = label("  \u25A1  \u2600  ", 18);
        folderTop.setTextColor(Color.WHITE);
        folderTop.setShadowLayer(6f, 0f, 2f, 0xCC000000);
        topBar.addView(folderTop);
        clockView = label("", 19);
        clockView.setTextColor(Color.WHITE);
        clockView.setShadowLayer(6f, 0f, 2f, 0xCC000000);
        topBar.addView(clockView);
        root.addView(topBar);
        updateClock();

        // beta9 (B): barra de abas premium com indicador deslizante,
        // no lugar da fileira de icones 64dp fixos + nome do app.
        // Mesmo contrato: toque chama goToPage(page, true).
        tabBar = new TabBarPremium(this);
        tabBar.setTabs(SECTION_ICONS, trAll(TAB_TITLES));
        tabBar.setOnTabSelectedListener(page -> goToPage(page, true));
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tabParams.setMargins(0, dp(8), 0, dp(4));
        root.addView(tabBar, tabParams);

        pages.add(scrollable(playPage()));
        pages.add(scrollable(graphicsPage()));
        pages.add(scrollable(performancePage()));
        pages.add(scrollable(systemPage()));
        pages.add(scrollable(driverPage()));
        pages.add(scrollable(folderPage()));
        pages.add(scrollable(achievementsPage()));
        pages.add(scrollable(logsPage()));
        pages.add(scrollable(creditsPage()));

        LinearLayout pageRow = new LinearLayout(this);
        pageRow.setOrientation(LinearLayout.HORIZONTAL);
        for (View page : pages) {
            pageRow.addView(page, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        pager = new PagerScrollView();
        pager.addView(pageRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        pager.addOnLayoutChangeListener((v, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width <= 0) return;
            boolean changed = false;
            for (View page : pages) {
                ViewGroup.LayoutParams params = page.getLayoutParams();
                if (params.width != width) {
                    params.width = width;
                    page.setLayoutParams(params);
                    changed = true;
                }
            }
            if (changed) pager.post(() -> goToPage(currentPage, false));
        });
        root.addView(pager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // vc6: root nativo NAO anexado (era o flash do launcher do
        // Revelations 2 por ~1s). So entra se a WebView falhar.
        setContentView(frame);

        // vc5 0.5-alfa: launcher Mansion do professor (zip do GPT)
        // como tela principal, design identico, ligado no runtime
        // real: JOGAR=startGame(), pasta=pickGameFolder(), opcoes=
        // mesmos spinners que saveOptions() le. Launcher nativo
        // continua embaixo so como reserva se a WebView falhar.
        try {
            syncMansionOptions();
            mansionLauncher = new MansionView(this, false,
                    new MansionView.Host() {
                        @Override public void ready(MansionView view) {
                            pushMansionInfo();
                        }
                        @Override public void event(String type,
                                String json) {
                            onMansionEvent(type, json);
                        }
                    });
            frame.addView(mansionLauncher, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            Diag.log("launcher mansion 0.13-alfa on");
            deepSearchGameAsync();
        } catch (Throwable e) {
            Diag.logThrowable("launcher mansion", e);
            frame.addView(root, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        updateTabIndicator(0);
        tabBar.setSelected(0, false);
        // beta9 (A): entrada em cascata + pulso de glow do JOGAR.
        PremiumTheme.animateEntrance(root);
        if (playCardRow instanceof ViewGroup) {
            PremiumTheme.animateEntrance((ViewGroup) playCardRow);
        }
        playPulse = PremiumTheme.startPlayPulse(playButton);
        refresh();
        refreshReports();
        Diag.log("MainActivity.onCreate done");
        // vc5: sem popup sobre o launcher Mansion (design identico).
    }

    private void updateClock() {
        if (clockView == null) return;
        clockView.setText(new java.text.SimpleDateFormat("HH:mm",
                java.util.Locale.ROOT).format(new java.util.Date()));
        clockView.postDelayed(this::updateClock, 20000);
    }

    private CutCard card(String title, String recommended) {
        CutCard card = new CutCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = label("/  " + title, 17);
        PremiumTheme.styleCardTitle(t);  // beta9 (A)
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (recommended != null && !recommended.isEmpty()) {
            // beta9 (C): "Recomendado" vira badge, mesmo valor.
            head.addView(PremiumWidgets.recommendedBadge(this, tr(recommended)));
        }
        card.addView(head);
        // beta9 (A): filete divisor sob o titulo do card.
        View divider = new View(this);
        divider.setBackground(PremiumTheme.dividerBackground());
        LinearLayout.LayoutParams dvp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dvp.setMargins(0, dp(4), 0, dp(2));
        card.addView(divider, dvp);
        return card;
    }

    private LinearLayout cardRow(View... cards) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < cards.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMargins(dp(14), 0, 0, 0);
            row.addView(cards[i], lp);
        }
        return row;
    }

    /** Seletor em pilula ligado ao Spinner que saveOptions() le.
     *  Beta9 (C): indicador deslizante premium; contrato identico --
     *  mesma ordem de chamadas, refresher so sincroniza visual. */
    private View pillSelector(Spinner spinner, String[] labels) {
        PremiumWidgets.PillSelectorView selector =
                new PremiumWidgets.PillSelectorView(this, trAll(labels),
                        spinner.getSelectedItemPosition(), idx -> {
                    spinner.setSelection(idx);
                    refreshPills();
                    saveOptions();
                    refreshGauges();
                    if (spinner == driverSpinner) {
                        if (idx == DRIVER_VALUES.length - 1) {
                            pickDriverToImport();
                        } else {
                            refreshDriverStatus();
                        }
                    }
                    if (spinner == langSpinner) {
                        applyLanguageSelection(idx);
                    }
                });
        pillRefreshers.add(() -> selector.syncFromSpinner(spinner));
        return selector;
    }

    private void refreshPills() {
        for (Runnable r : pillRefreshers) r.run();
    }

    private static int langIndex(String pref) {
        for (int i = 0; i < LANG_VALUES.length; i++) {
            if (LANG_VALUES[i].equals(pref)) return i;
        }
        return 0;
    }

    /**
     * 1.0: salva o idioma manual e recria o launcher ja traduzido.
     * "auto" volta a seguir o telefone. Nao mexe em nenhuma opcao
     * do jogo (saveOptions ja rodou antes, sem o idioma).
     */
    private void applyLanguageSelection(int idx) {
        String pref = LANG_VALUES[Math.max(0,
                Math.min(LANG_VALUES.length - 1, idx))];
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (pref.equals(prefs.getString("launcher_lang", "auto"))) {
            return;
        }
        prefs.edit().putString("launcher_lang", pref).apply();
        LANG = resolveLang(pref);
        Diag.log("launcher_lang=" + pref + " -> " + LANG);
        recreate();
    }

    private View optionCard(String title, String recommended,
            Spinner spinner, String[] labels, String noteText) {
        CutCard card = card(title, recommended);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.addView(pillSelector(spinner, labels), lp);
        if (noteText != null && !noteText.isEmpty()) {
            TextView n = note(noteText);
            n.setPadding(0, dp(8), 0, 0);
            card.addView(n);
        }
        return card;
    }

    private Button bigButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(tr(text));
        b.setTextColor(Color.WHITE);
        b.setTextSize(primary ? 20 : 14);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        b.setAllCaps(true);
        if (primary) {
            b.setPadding(dp(28), dp(14), dp(28), dp(14));
        } else {
            b.setPadding(dp(18), dp(10), dp(18), dp(10));
        }
        // Beta9: componente/press feedback do agente C, cores e fundos
        // do tema do agente A (sem duplicar listener de toque).
        PremiumWidgets.styleButton(b, primary);
        if (primary) {
            b.setBackground(PremiumTheme.playButtonBackground(this));
            b.setLetterSpacing(0.08f);
            b.setElevation(dp(10));
            b.setOutlineSpotShadowColor(PremiumTheme.BLOOD);
            b.setOutlineAmbientShadowColor(0xFF000000);
            b.setShadowLayer(dp(3), 0f, dp(1), 0x66000000);
        } else {
            b.setBackground(PremiumTheme.secondaryButtonBackground(this));
            b.setLetterSpacing(0.04f);
            b.setElevation(dp(4));
            b.setOutlineSpotShadowColor(PremiumTheme.BLOOD_DARK);
        }
        return b;
    }

    private void refreshGauges() {
        if (gaugeRes == null) return;
        int resH = RES_HEIGHTS[resSpinner.getSelectedItemPosition()];
        int cap = FPS_CAPS[fpsSpinner.getSelectedItemPosition()];
        int vrs = VRS_VALUES[vrsSpinner.getSelectedItemPosition()];
        gaugeRes.setValue(resH + "p", resH / 2160f);
        gaugeFps.setValue(cap == 0 ? "∞" : String.valueOf(cap),
                cap == 0 ? 1f : cap / 120f);
        gaugeVrs.setValue(
                new String[]{tr("Desl."), "2x1", "2x2", "4x2", "4x4"}[vrs],
                0.2f + vrs * 0.2f);
        if (specView != null) {
            // beta9: versao mora no chip do topo; spec em uma linha
            // devolve altura pro eco ficar visivel sem rolar (P0 B).
            specView.setText(resH + "p  ·  " + (cap == 0 ? tr("sem limite") : cap + " FPS")
                    + "  ·  VRS "
                    + new String[]{tr("desl."), "2x1", "2x2", "4x2", "4x4"}[vrs]
                    + "  ·  " + tr("Xbox 360 · HD Remaster completo") + "  ·  " + LANG.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** Jogo: card do jogo + medidores + dados (estilo referencia). */
    private View playPage() {
        CutCard game = card("Resident Evil HD Remaster", "");
        // beta5: card sem scroll cortava o ultimo botao (eco virava
        // barrinha vazia no print do professor). Conteudo rolavel.
        ScrollView gameScroll = new ScrollView(this);
        // beta9 P0 (B): scroll denunciado (fading edge + barra fina),
        // nunca conteudo escondido sem sinal -- licao do eco cortado.
        gameScroll.setVerticalFadingEdgeEnabled(true);
        gameScroll.setFadingEdgeLength(dp(24));
        LinearLayout gameInner = new LinearLayout(this);
        gameInner.setOrientation(LinearLayout.VERTICAL);
        gameScroll.addView(gameInner);
        game.addView(gameScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        specView = label("", 14);
        specView.setTextColor(TEXT_DIM);
        specView.setPadding(0, dp(4), 0, dp(6));
        gameInner.addView(specView);
        Button play = bigButton("▶  Jogar", true);
        playButton = play;
        play.setOnClickListener(v -> startGame());
        // beta9 P0 (B): orcamento de altura do card do jogo -- JOGAR
        // 52 + eco 48 cabem sem rolar; quem sai da dobra em tela
        // baixa e "recomendadas", nunca o eco.
        gameInner.addView(play, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        // beta4: professor nao achava o eco (aba Desempenho, 1o
        // card). Botao visivel na tela inicial, salva na hora e
        // nao e sobrescrito pelo preset recomendado.
        ecoHomeButton = bigButton("Modo eco", false);
        ecoHomeButton.setTextSize(13);
        ecoHomeButton.setSingleLine(true);
        ecoHomeButton.setMinHeight(dp(48));
        ecoHomeButton.setOnClickListener(v -> {
            int cur = TOGGLES[ecoSpinner.getSelectedItemPosition()];
            ecoSpinner.setSelection(indexOf(TOGGLES, cur == 0 ? 1 : 0));
            refreshPills();
            saveOptions();
            refreshEcoHomeButton();
        });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ep.topMargin = dp(8);
        gameInner.addView(ecoHomeButton, ep);
        refreshEcoHomeButton();
        Button recommended = bigButton("Configurações recomendadas", false);
        recommended.setTextSize(13);
        recommended.setSingleLine(true);
        recommended.setOnClickListener(v -> applyRecommended());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        rp.topMargin = dp(8);
        gameInner.addView(recommended, rp);
        gameInner.addView(note("Recomendado atual: 720p, 30 FPS, VRS "
                + "2x2, textura Alta, submit coalescido, FIFO, "
                + "threads de shader 2. modo leve e 540p interno "
                + "ficam desligados (ligue na aba Imagem pro trecho pesado); "
                + "driver e eco não são trocados."));

        CutCard perf = card("Desempenho", "");
        LinearLayout gauges = new LinearLayout(this);
        gauges.setOrientation(LinearLayout.HORIZONTAL);
        gauges.setGravity(Gravity.CENTER);
        // beta9 (C) medidores premium + P0 (B): peso igual, sem
        // largura minima -- os tres sempre inteiros no card.
        gaugeRes = new PremiumWidgets.PremiumGaugeView(this, tr("Resolução"),
                PremiumWidgets.GAUGE_RES);
        gaugeFps = new PremiumWidgets.PremiumGaugeView(this, "FPS",
                PremiumWidgets.GAUGE_FPS);
        gaugeVrs = new PremiumWidgets.PremiumGaugeView(this, "VRS",
                PremiumWidgets.GAUGE_VRS);
        for (PremiumWidgets.PremiumGaugeView gauge
                : new PremiumWidgets.PremiumGaugeView[]{
                        gaugeRes, gaugeFps, gaugeVrs}) {
            gauges.addView(gauge, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        perf.addView(gauges);
        TextView perfNote = note("Toque nos ícones acima para ajustar. "
                + "30 FPS é o alvo original do Xbox 360; trecho pesado "
                + "pede modo leve + 540p interno (aba Imagem).");
        perf.addView(perfNote);

        // Dev no lugar de Dados do jogo (pedido do professor,
        // 2026-12-19, referencia Creators Team do PES 2013): foto
        // do canal do YouTube + redes sociais dele. Dados do jogo
        // (status/guia) foram pra aba Pasta do jogo.
        // Compacto (2026-12-19): foto grande empurrava o Instagram
        // pra fora do card e nao dava pra rolar. Foto menor ao lado
        // do nome + botoes mais baixos = YouTube e Instagram
        // visiveis sem arrastar.
        CutCard data = card("Dev", "");
        LinearLayout devHead = new LinearLayout(this);
        devHead.setOrientation(LinearLayout.HORIZONTAL);
        devHead.setGravity(Gravity.CENTER_VERTICAL);
        ImageView devPhoto = new ImageView(this);
        devPhoto.setImageBitmap(CreatorPopup.channelPhoto(this));
        devPhoto.setContentDescription(t("Foto do canal do criador",
                "Creator channel photo", "Foto del canal del creador"));
        devHead.addView(devPhoto, new LinearLayout.LayoutParams(
                dp(48), dp(48)));
        LinearLayout devTexts = new LinearLayout(this);
        devTexts.setOrientation(LinearLayout.VERTICAL);
        TextView devName = label("73suave", 17);
        devName.setTypeface(Typeface.DEFAULT_BOLD);
        devTexts.addView(devName);
        TextView devSub = note(t(
                "Siga o criador nas duas redes sociais:",
                "Follow the creator on both social networks:",
                "Sigue al creador en las dos redes sociales:"));
        devSub.setTextSize(12);
        devSub.setPadding(0, dp(1), 0, 0);
        devTexts.addView(devSub);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(10);
        devHead.addView(devTexts, textsLp);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = dp(2);
        data.addView(devHead, headLp);
        Button devYoutube = bigButton("▶  @73suave  ·  YouTube", true);
        devYoutube.setTextSize(15);
        devYoutube.setPadding(dp(12), dp(6), dp(12), dp(6));
        devYoutube.setOnClickListener(v -> {
            Diag.log("NACHO_DEV_CARD youtube");
            openUrl(CreatorPopup.YOUTUBE_URL);
        });
        LinearLayout.LayoutParams ytLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        ytLp.topMargin = dp(8);
        data.addView(devYoutube, ytLp);
        Button devInstagram = bigButton("Instagram  @73suave_", false);
        devInstagram.setTextSize(13);
        devInstagram.setPadding(dp(12), dp(6), dp(12), dp(6));
        devInstagram.setOnClickListener(v -> {
            Diag.log("NACHO_DEV_CARD instagram");
            openUrl(CreatorPopup.INSTAGRAM_URL);
        });
        LinearLayout.LayoutParams igLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        igLp.topMargin = dp(8);
        data.addView(devInstagram, igLp);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        playCardRow = cardRow(game, perf, data);
        page.addView(playCardRow,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        pageCardHeight()));
        refreshGauges();
        return page;
    }

    /**
     * Preset recomendado completo (beta1): TODA opcao volta pro
     * valor provado -- inclusive as da aba Sistema, que antes
     * ficavam de fora e podiam segurar um A/B ruim. A unica
     * excecao e o driver de GPU: RADV e o padrao no Xclipse, mas
     * quem escolheu MaliSX2/Sistema mantem a escolha (trocar o
     * driver por baixo do usuario quebraria aparelho Mali).
     */
    private void refreshEcoHomeButton() {
        if (ecoHomeButton == null || ecoSpinner == null) return;
        int eco = TOGGLES[ecoSpinner.getSelectedItemPosition()];
        // beta9 P0 (B): texto curto que nao trunca + estado por cor
        // (ambar ligado, vidro desligado), legivel num relance.
        ecoHomeButton.setText(tr(eco != 0
                ? "Modo eco: LIGADO" : "Modo eco: desligado"));
        ecoHomeButton.setBackground(eco != 0
                ? PremiumWidgets.statefulBackground(this,
                        0xCC7A4A00, 0xFFFFC24D, dp(12))
                : PremiumTheme.secondaryButtonBackground(this));
    }

    private void applyRecommended() {
        fpsSpinner.setSelection(indexOf(FPS_CAPS, DEFAULT_FPS_CAP));
        resSpinner.setSelection(indexOf(RES_HEIGHTS, DEFAULT_RES_HEIGHT));
        frameGenSpinner.setSelection(indexOf(FRAME_GENS, DEFAULT_FRAME_GEN));
        vrsSpinner.setSelection(indexOf(VRS_VALUES, DEFAULT_VRS));
        submitSpinner.setSelection(
                indexOf(new int[]{0, 1, 2, 3, 4}, DEFAULT_SUBMIT));
        asyncShaderSpinner.setSelection(
                indexOf(TOGGLES, DEFAULT_ASYNC_SHADERS));
        sustainedSpinner.setSelection(indexOf(TOGGLES, DEFAULT_SUSTAINED));
        fifoSpinner.setSelection(indexOf(TOGGLES, DEFAULT_FIFO));
        skipIncompleteSpinner.setSelection(indexOf(TOGGLES, 0));
        pipelineThreadsSpinner.setSelection(indexOf(PIPELINE_THREADS, 2));
        memexportSpinner.setSelection(indexOf(TOGGLES, 0));
        occlusionSpinner.setSelection(indexOf(TOGGLES, 0));
        anisoSpinner.setSelection(indexOf(TOGGLES, 0));
        clearPageSpinner.setSelection(indexOf(TOGGLES, 0));
        affinitySpinner.setSelection(indexOf(TOGGLES, 1));
        msaaSpinner.setSelection(indexOf(TOGGLES, 0));
        adpfSpinner.setSelection(indexOf(TOGGLES, 1));
        gammaSpinner.setSelection(indexOf(TOGGLES, 0));
        unclippedSpinner.setSelection(indexOf(TOGGLES, 1)); // NACHO_TRANSICAO unclipped on
        textureSpinner.setSelection(indexOf(TEXTURE_VALUES, 0));
        raidLightSpinner.setSelection(indexOf(TOGGLES, 0));
        downscaleSpinner.setSelection(indexOf(TOGGLES, 0));
        skipDumpSpinner.setSelection(indexOf(TOGGLES, 1));
        skipMirrorNotexSpinner.setSelection(indexOf(TOGGLES, 1));
        // beta4: eco e escolha do usuario, preset nao sobrescreve.
        touchHudSpinner.setSelection(indexOf(TOGGLES, 1));
        touchOpacitySpinner.setSelection(indexOf(new int[]{35, 50, 65, 80}, 50));
        touchSizeSpinner.setSelection(indexOf(new int[]{80, 100, 120, 140}, 100));
        // driverSpinner: intocado de proposito (ver javadoc acima).
        refreshPills();
        saveOptions();
        refreshGauges();
        android.widget.Toast.makeText(this,
                tr("Configurações recomendadas aplicadas (driver e eco mantidos)"),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Delete only save/profile data; game files, driver and the
     *  shader/pipeline cache stay untouched. */
    private void confirmResetSave() {
        new AlertDialog.Builder(this)
                .setTitle(tr("Apagar save?"))
                .setMessage(tr("Apaga só o save e o perfil do jogo. Os arquivos "
                        + "do jogo, o driver e o cache de shaders ficam. "
                        + "Antes de apagar, o save atual ganha um backup "
                        + "datado (dá pra voltar em Restaurar backup)."))
                .setPositiveButton(tr("Apagar"), (dialog, which) -> {
                    try {
                        SaveUnlock.backupCurrent(new File(GAME_DIR),
                                "antes-apagar");
                    } catch (Exception e) {
                        // Sem backup conferido, nao apaga: a promessa
                        // da tela e poder voltar em Restaurar backup.
                        Diag.logThrowable("backup antes-apagar", e);
                        android.widget.Toast.makeText(this,
                                t("Não apaguei: o backup do save falhou (",
                                  "Not deleted: the save backup failed (",
                                  "No borré: la copia de la partida falló (")
                                        + e.getMessage() + ")",
                                android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    String[] paths = {
                        GAME_DIR + "/rehd-data/B13EBABEBABEBABE/43430841/00000001",
                        GAME_DIR + "/rehd-data/B13EBABEBABEBABE/43430841/Headers/00000001",
                        GAME_DIR + "/rehd-data/43430841/profile/User",
                    };
                    int deleted = 0;
                    for (String path : paths) {
                        deleted += deleteRecursively(new File(path));
                    }
                    android.widget.Toast.makeText(this,
                            deleted > 0 ? t("Save apagado (", "Save deleted (",
                                    "Partida borrada (") + deleted
                                    + t(" arquivos)", " files)", " archivos)")
                                    : tr("Nenhum save encontrado"),
                            android.widget.Toast.LENGTH_LONG).show();
                    refresh();
                })
                .setNegativeButton(tr("Cancelar"), null)
                .show();
    }

    /** Save completo: confirma, backup datado, troca (SaveUnlock). */
    private void confirmInstallCompleteSave() {
        new AlertDialog.Builder(this)
                .setTitle(tr("Desbloquear tudo?"))
                .setMessage(tr("Instala o save completo da pasta "
                        + "save-completo/ (container do Xbox 360 ou "
                        + "savedata.dat solto). O save atual é copiado "
                        + "antes pra um backup datado e dá pra restaurar "
                        + "nesta mesma aba. Feche o jogo antes."))
                .setPositiveButton(tr("Desbloquear"), (dialog, which) ->
                        runSaveTask(() -> SaveUnlock.installCompleteSave(
                                new File(GAME_DIR))))
                .setNegativeButton(tr("Cancelar"), null)
                .show();
    }

    private void confirmRestoreSave() {
        new AlertDialog.Builder(this)
                .setTitle(tr("Restaurar backup do save?"))
                .setMessage(tr("Volta pro backup datado mais recente. "
                        + "O estado atual também ganha backup antes, "
                        + "então dá pra desfazer. Feche o jogo antes."))
                .setPositiveButton(tr("Restaurar"), (dialog, which) ->
                        runSaveTask(() -> SaveUnlock.restoreLatestBackup(
                                new File(GAME_DIR))))
                .setNegativeButton(tr("Cancelar"), null)
                .show();
    }


    /** vc31: opcao Importar no seletor de driver (botando pro lado).
     *  Abre o seletor de arquivos; aceita .so ou .zip de qualquer
     *  driver Vulkan arm64 (Turnip, Mali, RADV, PowerVR, generico),
     *  copia pra driver/imported/, reconhece e seleciona Personalizado.
     *  Launcher e fontes intactos: mesma pill, mesma fonte. */
    private void pickDriverToImport() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, 43);
        } catch (Exception e) {
            Diag.logThrowable("pickDriverToImport", e);
        }
    }

    private void importPickedDriver(Uri uri) {
        new Thread(() -> {
            String name = "driver-importado.so";
            try (Cursor cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String n = cursor.getString(0);
                    if (n != null && !n.isEmpty()) name = new File(n).getName();
                }
            } catch (Exception e) { Diag.logThrowable("importDriverName", e); }
            File dir = new File(DRIVER_DIR, "imported");
            dir.mkdirs();
            boolean ok = false; String kind = "custom"; String shown = name;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("sem stream");
                if (name.toLowerCase().endsWith(".zip")) {
                    ZipInputStream zin = new ZipInputStream(in);
                    ZipEntry e; byte[] buf = new byte[64 * 1024];
                    while ((e = zin.getNextEntry()) != null) {
                        String en = new File(e.getName()).getName();
                        if (!en.endsWith(".so") && !en.equals("meta.json")) continue;
                        try (FileOutputStream fos = new FileOutputStream(new File(dir, en))) {
                            int r; while ((r = zin.read(buf)) > 0) fos.write(buf, 0, r);
                        }
                        if (en.endsWith(".so")) { ok = true; shown = en; kind = recognizeDriverName(en); }
                    }
                } else {
                    File out = new File(dir, name.endsWith(".so") ? name : name + ".so");
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buf = new byte[64 * 1024]; int r;
                        while ((r = in.read(buf)) > 0) fos.write(buf, 0, r);
                    }
                    ok = out.length() > 0; shown = out.getName(); kind = recognizeDriverName(shown);
                }
            } catch (Exception e) { Diag.logThrowable("importPickedDriver", e); }
            final boolean fok = ok; final String fkind = kind; final String fshown = shown;
            Diag.log("vc31 driver import ok=" + fok + " kind=" + fkind + " file=" + fshown);
            runOnUiThread(() -> {
                if (fok) {
                    driverSpinner.setSelection(driverIndex("custom"));
                    String label = "Importado: " + ("turnip".equals(fkind) ? "Turnip"
                            : "mali".equals(fkind) ? "Mali"
                            : "radv".equals(fkind) ? "RADV"
                            : "powervr".equals(fkind) ? "PowerVR" : fshown);
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putString("vulkan_driver_v2", "custom")
                            .putString("imported_driver_label", label).apply();
                    saveOptions(); refreshPills(); refreshDriverStatus();
                    syncMansionOptions(); pushMansionInfo();
                    android.widget.Toast.makeText(this,
                            "Driver importado: " + fshown + " (" + fkind + ")",
                            android.widget.Toast.LENGTH_LONG).show();
                } else {
                    android.widget.Toast.makeText(this,
                            "Não consegui importar esse driver",
                            android.widget.Toast.LENGTH_LONG).show();
                    refreshDriverStatus();
                }
            });
        }).start();
    }

    private static String recognizeDriverName(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("freedreno") || n.contains("turnip") || n.contains("adreno")) return "turnip";
        if (n.contains("malisx") || n.contains("mali")) return "mali";
        if (n.contains("radeon") || n.contains("radv") || n.contains("xclipse")) return "radv";
        if (n.contains("powervr")) return "powervr";
        return "custom";
    }

    /** beta0.15.2: seletor de save pra importar (arquivo do 360,
     *  savedata.dat solto ou zip do export). Backup datado antes. */
    private void pickSaveToImport() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, 42);
        } catch (Exception e) {
            Diag.logThrowable("pickSaveToImport", e);
            android.widget.Toast.makeText(this,
                    tr("Não consegui abrir o seletor de arquivos"),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Copia o escolhido pra pasta do jogo e pede confirmação. */
    private void confirmImportPickedSave(Uri uri) {
        new Thread(() -> {
            String name = "save-escolhido";
            long size = -1;
            try (Cursor cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME,
                            OpenableColumns.SIZE}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int ni = cursor.getColumnIndex(
                            OpenableColumns.DISPLAY_NAME);
                    int si = cursor.getColumnIndex(OpenableColumns.SIZE);
                    if (ni >= 0 && cursor.getString(ni) != null) {
                        name = new File(cursor.getString(ni)).getName();
                    }
                    if (si >= 0 && !cursor.isNull(si)) {
                        size = cursor.getLong(si);
                    }
                }
            } catch (Exception e) {
                Diag.logThrowable("picked save name", e);
            }
            final String displayName = name;
            final File picked = new File(GAME_DIR,
                    ".save-escolhido-" + System.currentTimeMillis()
                            + "-" + displayName);
            String error = null;
            try (java.io.InputStream in =
                         getContentResolver().openInputStream(uri);
                 java.io.OutputStream out =
                         new java.io.BufferedOutputStream(
                                 new FileOutputStream(picked))) {
                if (in == null) {
                    throw new IOException(t("arquivo ilegível", "unreadable file", "archivo ilegible"));
                }
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } catch (Exception e) {
                Diag.logThrowable("picked save copy", e);
                error = e.getMessage();
            }
            final String copyError = error;
            final long pickedSize = picked.isFile()
                    ? picked.length() : size;
            runOnUiThread(() -> {
                if (copyError != null || pickedSize <= 0) {
                    //noinspection ResultOfMethodCallIgnored
                    picked.delete();
                    android.widget.Toast.makeText(this,
                            t("Não deu pra ler esse arquivo: ",
                              "Could not read that file: ",
                              "No pude leer ese archivo: ") + copyError,
                            android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle(tr("Importar este save?"))
                        .setMessage(displayName + " ("
                                + (pickedSize / 1024) + " KB). "
                                + t("O save atual ganha backup datado "
                                    + "antes da troca e dá pra restaurar "
                                    + "nesta aba. Feche o jogo antes.",
                                    "The current save gets a dated backup "
                                    + "before the swap and can be restored "
                                    + "in this tab. Close the game first.",
                                    "La partida actual gana una copia "
                                    + "fechada antes del cambio y se puede "
                                    + "restaurar en esta pestaña. Cierra el "
                                    + "juego antes."))
                        .setPositiveButton(tr("Importar"), (d, w) ->
                                runSaveTask(() -> {
                                    try {
                                        return SaveUnlock
                                                .installPickedSave(
                                                        new File(GAME_DIR),
                                                        picked);
                                    } finally {
                                        //noinspection ResultOfMethodCallIgnored
                                        picked.delete();
                                    }
                                }))
                        .setNegativeButton(tr("Cancelar"), (d, w) -> {
                            //noinspection ResultOfMethodCallIgnored
                            picked.delete();
                        })
                        .show();
            });
        }).start();
    }

    private interface SaveTask {
        SaveUnlock.Result run() throws Exception;
    }

    private void runSaveTask(SaveTask task) {
        new Thread(() -> {
            String text;
            try {
                text = task.run().message;
            } catch (Exception e) {
                Diag.logThrowable("save task", e);
                text = t("Não deu: ", "Failed: ", "No se pudo: ") + e.getMessage();
            }
            final String message = text;
            runOnUiThread(() -> {
                android.widget.Toast.makeText(this, message,
                        android.widget.Toast.LENGTH_LONG).show();
                refresh();
            });
        }).start();
    }

    private int deleteRecursively(File file) {
        if (!file.exists()) return 0;
        int count = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) count += deleteRecursively(child);
        }
        if (file.delete()) count++;
        return count;
    }

    /** Imagem: so o que muda o que voce ve. */
    private View graphicsPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Imagem"));
        page.addView(optionCard("Resolução", "720p", resSpinner,
                new String[]{"480p", "540p", "720p", "1440p", "2160p"},
                "Deixe em 720p, que é o tamanho original do jogo. "
                + "1440p/2160p deixam a imagem maior, mas pesam muito "
                + "e derrubam o FPS. 480p/540p aqui NÃO deixam o jogo "
                + "mais leve (o jogo ignora); pra aliviar de verdade "
                + "use o 540p interno aqui embaixo."));
        page.addView(optionCard("Sombreamento VRS", "2x2", vrsSpinner,
                new String[]{"Desl.", "2x1", "2x2", "4x2", "4x4"},
                "Deixa o jogo mais leve borrando só o sombreamento, "
                + "sem mexer no tamanho da tela. 2x2 é o equilíbrio "
                + "recomendado. Desligado fica mais bonito e mais "
                + "pesado; 4x4 é o mais leve e o mais borrado."));
        page.addView(optionCard("Qualidade de textura", "Alta", textureSpinner,
                new String[]{"Alta", "Baixa", "Mínima"},
                "Alta é a imagem original. Baixa e Mínima deixam "
                + "parede e personagem mais borrados de perto, mas "
                + "usam menos memória. Só vale depois de fechar e "
                + "abrir o jogo de novo."));
        page.addView(optionCard("Modo leve (capar)", "Desl.",
                raidLightSpinner, new String[]{"Desl.", "Ligado"},
                "Botão de emergência pro trecho pesado pesado: capa textura "
                + "e sombreamento de uma vez pra segurar os 30 FPS "
                + "e esquentar menos. A imagem fica mais borrada de "
                + "propósito. Desligado volta ao normal. Só vale "
                + "depois de fechar e abrir o jogo de novo."));
        page.addView(optionCard("Resolução interna 540p (3/4)",
                "Desl.", downscaleSpinner,
                new String[]{"Desl.", "Ligado"},
                "Deixa o jogo mais leve de verdade: ele desenha em "
                + "540p por dentro e estica pra tela. Fica um pouco "
                + "borrado, mas o FPS segura bem melhor no trecho pesado. "
                + "Só vale depois de fechar e abrir o jogo de novo."));
        page.addView(note("Ajustes que só atrapalham (frame gen e "
                + "afins) foram escondidos: eles ficam no padrão "
                + "provado e não precisam da sua atenção."));
        return page;
    }

    /** Desempenho: so eco e FPS; o resto fica no padrao provado. */
    private View performancePage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Desempenho"));
        page.addView(optionCard("Modo economia", "Desl.", ecoSpinner,
                new String[]{"Desl.", "Ligado"},
                "Ligado gasta menos bateria e esquenta menos, "
                + "cravando o jogo em 30 FPS com imagem mais leve. "
                + "Desligado é o desempenho cheio, do jeito que o "
                + "jogo foi testado. Se esquentar muito, ligue."));
        page.addView(optionCard("FPS", "30", fpsSpinner,
                new String[]{"30", "60", "90", "120", "Ilimitado"},
                "30 é o original do Xbox 360 e o que segura sem "
                + "esquentar. 60 só aguenta em menu e trecho leve; "
                + "no trecho pesado pesado ele despenca. Acima de 60 é só "
                + "pra testar."));
        page.addView(optionCard("Submit Vulkan (teste engasgo)",
                "Coalescido 8ms", submitSpinner,
                new String[]{"Agrupado", "A cada buffer",
                        "Coalescido 8ms (recomendado)",
                        "Coalescido 4ms (teste engasgo)",
                        "Coalescido 16ms (teste engasgo)"},
                "Teste A/B do engasgo de transicao: mesmo trecho "
                + "em Agrupado, depois Coalescido 8ms, 4ms e 16ms. "
                + "O padrao provado e o Coalescido 8ms; os outros "
                + "sao so pra medir. Manda o log de cada um."));
        page.addView(note("Os ajustes finos de bastidor (submit, "
                + "shader, vsync e threads) foram escondidos: "
                + "mexer neles só piorava o FPS. Eles ficam travados "
                + "no padrão que foi provado no aparelho."));
        return page;
    }

    /** Sistema: idioma e HUD. O resto fica no padrao provado. */
    private View systemPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Sistema"));
        page.addView(optionCard("Idioma do launcher", "Automático (telefone)",
                langSpinner,
                new String[]{"Automático (telefone)", "Português",
                        "English", "Español"},
                "Automático segue o idioma do telefone. Português, "
                + "English e Español valem em qualquer país: escolha "
                + "aqui e o launcher inteiro troca na hora, sem "
                + "reiniciar o jogo."));
        page.addView(optionCard("Controles touch (HUD)", "Ligado",
                touchHudSpinner,
                new String[]{"Desl.", "Ligado"},
                "Botões na tela pra jogar sem controle: mirar, "
                + "atirar, correr, esquiva e o analógico. Dentro "
                + "do jogo, o botão Editar deixa arrastar cada "
                + "botão pra onde você quiser. Se usa controle "
                + "físico, pode desligar."));
        page.addView(optionCard("Opacidade do HUD", "50%",
                touchOpacitySpinner,
                new String[]{"35%", "50%", "65%", "80%"},
                "O quanto os botões da tela aparecem. Número maior "
                + "= botão mais visível; menor = mais transparente."));
        page.addView(optionCard("Tamanho do HUD", "100%",
                touchSizeSpinner,
                new String[]{"80%", "100%", "120%", "140%"},
                "Tamanho dos botões da tela. A posição você arrasta "
                + "no botão Editar, dentro do jogo."));
        page.addView(note("Os ajustes técnicos de bastidor foram "
                + "escondidos: eles ficam no padrão provado, que é "
                + "o mais rápido e o que não quebra o gráfico."));
        return page;
    }

    /** Driver GPU. */
    private View driverPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Driver da GPU"));
        CutCard card = card("Driver em uso",
                "RADV carrega via loader · MaliSX2 p/ Mali");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.addView(pillSelector(driverSpinner,
                new String[]{"Sistema", "RADV Xclipse",
                        "MaliSX2 (GPU Mali)", "RADV novo",
                        "Turnip (Adreno)", "PowerVR (IMG)",
                        "Personalizado", "Importar"}), lp);
        // beta9 (C): chip de estado acima do paragrafo detalhado.
        driverChip = PremiumWidgets.statusChip(this, "Driver",
                PremiumWidgets.ChipState.NEUTRAL);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.topMargin = dp(10);
        card.addView(driverChip, chipLp);
        driverStatus = note("");
        card.addView(driverStatus);
        card.addView(note(deviceSummary()));
        TextView n = note(t(
                "RADV Xclipse carrega de verdade no S24 FE desde a "
                + "beta11, pelo loader do sistema (é ele que entrega "
                + "a surface Android; o driver só renderiza). "
                + "Overlay/log mostram o driver efetivo. Opções: "
                + "RADV Xclipse (cc87fdf, padrão), RADV novo 1fb017b "
                + "(build PGO, EXPERIMENTAL: pode deixar o mapa "
                + "invisível em alguns trechos; se acontecer, volte "
                + "pro RADV Xclipse padrão), MaliSX2 0.7.0 (só GPU "
                + "Mali — no Xclipse não usar), Turnip (Adreno), "
                + "PowerVR (IMG), Personalizado (seu driver) e "
                + "Sistema. Um driver mais novo em " + DRIVER_DIR
                + " tem prioridade na opção RADV (vulkan.radeon.so) "
                + "ou MaliSX2 (libvulkan_malisx2.so). Se o escolhido "
                + "falhar, volta sozinho pro driver do sistema.",
                "RADV Xclipse really loads on the S24 FE since "
                + "beta11, through the system loader (it delivers "
                + "the Android surface; the driver only renders). "
                + "Overlay/log show the effective driver. Options: "
                + "RADV Xclipse (cc87fdf, default), new RADV "
                + "1fb017b (PGO build, EXPERIMENTAL: may leave the "
                + "map invisible in some sections; if that happens, "
                + "go back to the default RADV Xclipse), MaliSX2 "
                + "0.7.0 (Mali GPU only — do not use on Xclipse), "
                + "Turnip (Adreno), PowerVR (IMG), Custom (your "
                + "driver) and System. A newer driver in "
                + DRIVER_DIR + " takes priority in the RADV "
                + "(vulkan.radeon.so) or MaliSX2 "
                + "(libvulkan_malisx2.so) option. If the chosen one "
                + "fails, it falls back to the system driver by "
                + "itself.",
                "RADV Xclipse carga de verdad en el S24 FE desde la "
                + "beta11, por el loader del sistema (él entrega la "
                + "surface de Android; el driver solo renderiza). "
                + "Overlay/registro muestran el driver efectivo. "
                + "Opciones: RADV Xclipse (cc87fdf, predeterminado), "
                + "RADV nuevo 1fb017b (build PGO, EXPERIMENTAL: "
                + "puede dejar el mapa invisible en algunos tramos; "
                + "si pasa, vuelve al RADV Xclipse predeterminado), "
                + "MaliSX2 0.7.0 (solo GPU Mali — en Xclipse no "
                + "usar), Turnip (Adreno), PowerVR (IMG), "
                + "Personalizado (tu driver) y Sistema. Un driver "
                + "más nuevo en " + DRIVER_DIR + " tiene prioridad "
                + "en la opción RADV (vulkan.radeon.so) o MaliSX2 "
                + "(libvulkan_malisx2.so). Si el elegido falla, "
                + "vuelve solo al driver del sistema."));
        card.addView(n);
        page.addView(card);
        return page;
    }

    /** Pasta do jogo + relatorios + apagar save. */
    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Diag.logThrowable("openUrl " + url, e);
            android.widget.Toast.makeText(this, url,
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private View folderPage() {
        // Dados do jogo em card proprio, visivel de cara na aba
        // Pasta do jogo (antes escondido no scroll do card Pasta).
        CutCard dataCard = card("Dados do jogo", "");
        ScrollView dataScroll = new ScrollView(this);
        dataScroll.setVerticalFadingEdgeEnabled(true);
        dataScroll.setFadingEdgeLength(dp(24));
        LinearLayout dataInner = new LinearLayout(this);
        dataInner.setOrientation(LinearLayout.VERTICAL);
        dataScroll.addView(dataInner);
        dataCard.addView(dataScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        status = label("", 11);
        status.setTextColor(TEXT_DIM);
        status.setLineSpacing(0f, 1.12f);
        dataInner.addView(status);
        dataInner.addView(note(guideText()));
        CutCard folder = card("Pasta do jogo", "");
        ScrollView folderScroll = new ScrollView(this);
        folderScroll.setVerticalFadingEdgeEnabled(true);
        folderScroll.setFadingEdgeLength(dp(24));
        LinearLayout folderInner = new LinearLayout(this);
        folderInner.setOrientation(LinearLayout.VERTICAL);
        folderScroll.addView(folderInner);
        folder.addView(folderScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView folderNote = note(t(
                "Completo: Episódios 1, 2, 3 e 4, extras The "
                + "Struggle e Little Miss e Compatibility Pack "
                + "(trecho pesado Mode) — o jogo completo. A pasta "
                + GAME_DIR + " é criada sozinha na primeira abertura "
                + "(com driver/, rehd-data/ e LEIA-ME.txt). Coloque o "
                + "pacote inteiro do HD Remaster (arquivo único do "
                + "Xbox, sem extensão) nela e reabra o app: ele "
                + "extrai default.xex e nativeXenon/ sozinho. Não "
                + "apague rehd-data (save/cache). Episódios 2-4 e "
                + "outros DLCs: coloque o pacote (arquivo único do "
                + "Xbox, sem extensão) nesta mesma pasta e reabra o "
                + "app — ele instala sozinho em rehd-data. Depois de "
                + "instalado, pode apagar o pacote pra liberar "
                + "espaço.",
                "Complete: Episodes 1, 2, 3 and 4, extras The "
                + "Struggle and Little Miss and the Compatibility "
                + "Pack (trecho pesado Mode) — the complete game. The "
                + "folder " + GAME_DIR + " is created by itself on "
                + "first launch (with driver/, rehd-data/ and "
                + "LEIA-ME.txt). Put the whole game (extracted folder with default.xex) "
                + "(single Xbox file, no extension) in it and "
                + "reopen the app: it extracts default.xex and "
                + "nativeXenon/ by itself. Do not delete rehd-data "
                + "(save/cache). Extras: put "
                + "each package (single Xbox file, no extension) in "
                + "this same folder and reopen the app — it "
                + "installs by itself into rehd-data. Once "
                + "installed, you can delete the package to free "
                + "space.",
                "Completo: Episodios 1, 2, 3 y 4, extras The "
                + "Struggle y Little Miss y Compatibility Pack "
                + "(trecho pesado Mode) — el juego completo. La "
                + "carpeta " + GAME_DIR + " se crea sola en la "
                + "primera apertura (con driver/, rehd-data/ y "
                + "LEIA-ME.txt). Pon el paquete entero del Episodio "
                + "1 (archivo único de Xbox, sin extensión) en ella "
                + "y reabre la app: extrae default.xex y "
                + "nativeXenon/ sola. No borres rehd-data "
                + "(partida/caché). Extras: pon "
                + "el paquete (archivo único de Xbox, sin "
                + "extensión) en esta misma carpeta y reabre la app "
                + "— se instala solo en rehd-data. Una vez "
                + "instalado, puedes borrar el paquete para liberar "
                + "espacio."));
        folderInner.addView(folderNote);
        if (SaveUnlock.ENABLED) {
            folderInner.addView(note(t(
                    "Save completo (desbloquear episódios/trecho pesado): "
                    + "coloque o save completo do seu Xbox 360 na "
                    + "pasta save-completo/ aqui dentro e toque em "
                    + "Desbloquear. O save atual ganha backup datado "
                    + "antes, com botão pra restaurar. Ou toque em "
                    + "Selecionar save pra importar e escolha o "
                    + "arquivo (container do 360, savedata.dat ou zip "
                    + "do export). Exportar save gera a pastinha "
                    + "pequena pra mandar pra análise.",
                    "Complete save (unlock episodes/trecho pesado): put the "
                    + "complete save from your Xbox 360 in the "
                    + "save-completo/ folder in here and tap Unlock. "
                    + "The current save gets a dated backup first, "
                    + "with a button to restore it. Or tap Select "
                    + "save to import and pick the file (360 "
                    + "container, savedata.dat or export zip). "
                    + "Export save makes the small folder to send "
                    + "for analysis.",
                    "Partida completa (desbloquear episodios/trecho pesado): "
                    + "pon la partida completa de tu Xbox 360 en la "
                    + "carpeta save-completo/ aquí dentro y toca "
                    + "Desbloquear. La partida actual gana una copia "
                    + "fechada antes, con botón para restaurarla. O "
                    + "toca Seleccionar partida para importar y elige "
                    + "el archivo (contenedor de 360, savedata.dat o "
                    + "zip del export). Exportar partida genera la "
                    + "carpetita pequeña para enviar a análisis.")));
            Button unlock = bigButton(
                    "Save completo (desbloquear tudo)", false);
            unlock.setOnClickListener(v -> confirmInstallCompleteSave());
            folderInner.addView(unlock, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            Button pickSave = bigButton("Selecionar save pra importar",
                    false);
            pickSave.setOnClickListener(v -> pickSaveToImport());
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            pp.topMargin = dp(10);
            folderInner.addView(pickSave, pp);
            Button exportSave = bigButton("Exportar save pra análise",
                    false);
            exportSave.setOnClickListener(v -> runSaveTask(
                    () -> SaveUnlock.exportSave(new File(GAME_DIR))));
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            ep.topMargin = dp(10);
            folderInner.addView(exportSave, ep);
            Button restoreSave = bigButton("Restaurar backup do save",
                    false);
            restoreSave.setOnClickListener(v -> confirmRestoreSave());
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            sp.topMargin = dp(10);
            folderInner.addView(restoreSave, sp);
        }
        // beta9 P0 (B): acoes fora do scroll nos dois cards (nota
        // rola, acao fica visivel); "Apagar save" destrutivo.
        Button searchFolder = bigButton(t("🔍 Procurar o jogo no celular",
                "🔍 Find the game on this phone",
                "🔍 Buscar el juego en el celular"), false);
        searchFolder.setOnClickListener(v -> searchGameNow());
        folder.addView(searchFolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        Button pickFolder = bigButton("Selecionar pasta do jogo", false);
        pickFolder.setOnClickListener(v -> pickGameFolder());
        folder.addView(pickFolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        Button perm = bigButton("Dar acesso aos arquivos", false);
        perm.setOnClickListener(v -> askAllFiles());
        folder.addView(perm, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        Button resetSave = bigButton("Apagar save", false);
        resetSave.setTextColor(0xFFFF8A94);
        resetSave.setBackground(PremiumWidgets.statefulBackground(this,
                0x66B3121F, 0xFFFF4D5E, dp(12)));
        resetSave.setOnClickListener(v -> confirmResetSave());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(10);
        folder.addView(resetSave, rp);

        CutCard reports = card("Relatórios", "");
        reportText = label("", 11);
        reportText.setTypeface(Typeface.MONOSPACE);
        reportText.setTextColor(TEXT_DIM);
        ScrollView reportScroll = new ScrollView(this);
        reportScroll.setVerticalFadingEdgeEnabled(true);
        reportScroll.setFadingEdgeLength(dp(24));
        reportScroll.addView(reportText);
        reports.addView(reportScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Button refreshButton = bigButton("Atualizar", false);
        refreshButton.setOnClickListener(v -> refreshReports());
        reports.addView(refreshButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(sectionTitle("Pasta do jogo"));
        page.addView(cardRow(dataCard, folder, reports),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        pageCardHeight()));
        return page;
    }


    /**
     * 1.0: aba Conquistas locais estilo Xbox 360. O jogo desbloqueia
     * pelo caminho original (XGIUserWriteAchievements); o runtime
     * mostra o toast "pum" na tela e grava o estado em
     * rehd-data/achievements/43430841.toml. O catalogo (nome/pontos)
     * vem do proprio jogo: o runtime escreve catalog.toml na mesma
     * pasta no boot. Icones ACH###.png sao os do pacote do usuario,
     * na pasta do jogo. Sem Xbox Live: conquista local, neste
     * aparelho.
     */
    private View achievementsPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Conquistas"));
        CutCard card = card("Conquistas", "");
        java.util.Map<Integer, String[]> catalog =
                new java.util.TreeMap<>();
        File catFile = new File(GAME_DIR,
                "rehd-data/achievements/catalog.toml");
        if (catFile.isFile()) {
            try {
                String text = new String(java.nio.file.Files
                        .readAllBytes(catFile.toPath()),
                        StandardCharsets.UTF_8);
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("\\[ach\\.(\\d+)\\]\\s*label = \"([^\"]*)\""
                                + "\\s*gamerscore = (\\d+)"
                                + "(?:\\s*image_id = (\\d+))?")
                        .matcher(text);
                while (m.find()) {
                    catalog.put(Integer.parseInt(m.group(1)),
                            new String[]{m.group(2), m.group(3),
                                    m.group(4)});
                }
            } catch (Exception e) {
                Diag.logThrowable("achievements catalog", e);
            }
        }
        java.util.Set<Integer> unlocked = new java.util.HashSet<>();
        File unlockFile = new File(GAME_DIR,
                "rehd-data/achievements/43430841.toml");
        if (unlockFile.isFile()) {
            try {
                String text = new String(java.nio.file.Files
                        .readAllBytes(unlockFile.toPath()),
                        StandardCharsets.UTF_8);
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("\\[unlocked\\.(\\d+)\\]").matcher(text);
                while (m.find()) {
                    unlocked.add(Integer.parseInt(m.group(1)));
                }
            } catch (Exception e) {
                Diag.logThrowable("achievements unlocks", e);
            }
        }
        int total = catalog.isEmpty() ? 44 : catalog.size();
        int points = 0;
        for (int id : unlocked) {
            String[] e = catalog.get(id);
            if (e != null) {
                try { points += Integer.parseInt(e[1]); }
                catch (NumberFormatException ignored) { }
            }
        }
        card.addView(note("pt".equals(LANG)
                ? "Igual no Xbox 360: ao desbloquear jogando, aparece "
                  + "o aviso na tela. Aqui é local, neste aparelho "
                  + "(sem Xbox Live). Você tem " + unlocked.size()
                  + " de " + total + " conquistas"
                  + (points > 0 ? " (" + points + "G)" : "") + "."
                : "es".equals(LANG)
                ? "Como en Xbox 360: al desbloquear jugando, aparece "
                  + "el aviso en pantalla. Aquí es local, en este "
                  + "aparato (sin Xbox Live). Tienes "
                  + unlocked.size() + " de " + total + " logros."
                : "Just like Xbox 360: unlocking while playing pops "
                  + "the toast on screen. Local to this device "
                  + "(no Xbox Live). You have " + unlocked.size()
                  + " of " + total + " achievements."));
        if (catalog.isEmpty()) {
            card.addView(note("pt".equals(LANG)
                    ? "Abra o jogo uma vez pra lista aparecer com os "
                      + "nomes. Os ícones abaixo já são os do seu jogo."
                    : "es".equals(LANG)
                    ? "Abre el juego una vez para ver los nombres."
                    : "Open the game once to load the names."));
        }
        java.util.List<Integer> ids = catalog.isEmpty()
                ? java.util.stream.IntStream.rangeClosed(1, total)
                        .boxed().collect(java.util.stream.Collectors
                                .toList())
                : new java.util.ArrayList<>(catalog.keySet());
        for (int id : ids) {
            boolean got = unlocked.contains(id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(3), 0, dp(3));
            android.widget.ImageView icon =
                    new android.widget.ImageView(this);
            String[] entry = catalog.get(id);
            int imageId = id;
            if (entry != null && entry.length > 2
                    && entry[2] != null) {
                try {
                    int parsed = Integer.parseInt(entry[2]);
                    if (parsed > 0) imageId = parsed;
                } catch (NumberFormatException ignored) { }
            }
            File iconFile = new File(GAME_DIR,
                    String.format(java.util.Locale.ROOT,
                            "ACH%03d.png", imageId));
            if (iconFile.isFile()) {
                icon.setImageBitmap(android.graphics.BitmapFactory
                        .decodeFile(iconFile.getAbsolutePath()));
            }
            icon.setAlpha(got ? 1f : 0.28f);
            row.addView(icon, new LinearLayout.LayoutParams(
                    dp(44), dp(44)));
            String[] e = catalog.get(id);
            String name = e != null && !e[0].isEmpty()
                    ? e[0] : (t("Conquista ", "Achievement ", "Logro ") + id);
            TextView label = label((got ? "✓ " : "🔒 ") + name
                    + (e != null ? "  (" + e[1] + "G)" : ""), 13);
            label.setTextColor(got ? TEXT_MAIN : TEXT_DIM);
            label.setPadding(dp(10), 0, 0, 0);
            row.addView(label);
            card.addView(row);
        }
        page.addView(card);
        return page;
    }

    /** beta0.15.6: aba Logs — encaminhar os logs da sessao. */
    private View logsPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Logs"));
        CutCard card = card("Logs", "");
        card.addView(note("pt".equals(LANG)
                ? "Fechou o jogo? Os logs da sessão ficam aqui: "
                  + "rehd-log.txt (arquivo único). "
                  + "Toque em Compartilhar logs e mande direto pelo "
                  + "app que quiser (WhatsApp, e-mail...)."
                : "es".equals(LANG)
                ? "¿Cerraste el juego? Los registros de la sesión "
                  + "quedan aquí: rehd-log.txt (archivo único). "
                  + "Toca Compartir registros y "
                  + "envíalos directo."
                : "Closed the game? The session logs are here: "
                  + "rehd-log.txt (single file). "
                  + "Tap Share logs and send them "
                  + "straight from the app."));
        String[] names = {"rehd-log.txt"};
        for (String name : names) {
            File f = new File(GAME_DIR, name);
            card.addView(note(name + (f.isFile()
                    ? " — " + (f.length() / 1024) + " KB"
                    : " — —")));
        }
        Button share = bigButton("Compartilhar logs", true);
        share.setOnClickListener(v -> shareLogs());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(8);
        card.addView(share, lp);
        page.addView(card);
        return page;
    }

    private void shareLogs() {
        String[] names = {"rehd-log.txt"};
        java.util.ArrayList<android.net.Uri> uris =
                new java.util.ArrayList<>();
        for (String name : names) {
            if (new File(GAME_DIR, name).isFile()) {
                uris.add(android.net.Uri.parse(
                        "content://com.netherfiles.rehd.logs/"
                        + name));
            }
        }
        if (uris.isEmpty()) {
            android.widget.Toast.makeText(this,
                    "pt".equals(LANG) ? "Nenhum log ainda — jogue um pouco primeiro"
                    : "es".equals(LANG) ? "Aún no hay registros — juega un poco primero"
                    : "No logs yet — play a little first",
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Intent intent = new android.content.Intent(
                android.content.Intent.ACTION_SEND_MULTIPLE);
        intent.setType("text/plain");
        intent.putParcelableArrayListExtra(
                android.content.Intent.EXTRA_STREAM, uris);
        intent.putExtra(android.content.Intent.EXTRA_SUBJECT,
                "RE HD Remaster " + APP_VERSION + " logs");
        intent.addFlags(android.content.Intent
                .FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(android.content.Intent.createChooser(intent,
                tr("Compartilhar logs")));
    }

    /** beta0.15.6: aba Creditos. */
    private View creditsPage() {
        LinearLayout page = optionsPage();
        page.addView(sectionTitle("Créditos"));
        CutCard card = card("Resident Evil HD Remaster", "");
        String body;
        if ("es".equals(LANG)) {
            body = "Recompilación estática de Resident Evil "
                + "RE HD Remaster de Xbox 360 para Android arm64. "
                + "COMPLETO: Episodios 1, 2, 3 y 4, los episodios "
                + "extra The Struggle y Little Miss y el "
                + "Compatibility Pack con trecho pesado Mode — todos los "
                + "episodios y DLC, montados desde tus propios "
                + "paquetes.\n\n"
                + "Versión: " + APP_VERSION + ".\n\n"
                + "Optimización, etapa por etapa: recompilación "
                + "nativa, sincronización y ritmo de 30 fps, camino "
                + "de memoria de vídeo acortado, drivers Vulkan "
                + "reales por la ruta de Android, resolución "
                + "interna real 540p opcional, preset modo ligero, "
                + "HUD táctil con íconos 3D y logros locales estilo "
                + "Xbox 360. El rendimiento puede variar de "
                + "dispositivo a dispositivo.\n\n"
                + "Creado por 73suave (@netherfiles). Cualquier obra "
                + "derivada — fork, port, modificación o "
                + "redistribución — debe mantener los créditos a "
                + "73suave de forma visible.\n\n"
                + "Trae tu propio juego: ningún archivo del juego "
                + "viene en el APK.";
        } else if ("en".equals(LANG)) {
            body = "Static recompilation of Resident Evil "
                + "RE HD Remaster from Xbox 360 for Android arm64. "
                + "COMPLETE: Episodes 1, 2, 3 and 4, the extra "
                + "episodes The Struggle and Little Miss and the "
                + "Compatibility Pack with trecho pesado Mode — every "
                + "episode and DLC, mounted from your own "
                + "packages.\n\n"
                + "Version: " + APP_VERSION + ".\n\n"
                + "Optimization, stage by stage: native "
                + "recompilation, synchronization and 30 fps "
                + "pacing, shortened video-memory path, real "
                + "Vulkan drivers through the Android route, "
                + "optional real 540p internal resolution, Light "
                + "trecho pesado preset, touch HUD with 3D icons and local "
                + "Xbox 360-style achievements. Performance may "
                + "vary from device to device.\n\n"
                + "Created by 73suave (@netherfiles). Any derived "
                + "work — fork, port, modification or redistribution "
                + "— must keep visible credit to 73suave.\n\n"
                + "Bring your own game: no game files ship in the APK.";
        } else {
            body = "Recompilação estática do Resident Evil "
                + "RE HD Remaster do Xbox 360 pra Android arm64. "
                + "COMPLETO: Episódios 1, 2, 3 e 4, os episódios "
                + "extras The Struggle e Little Miss e o "
                + "Compatibility Pack com trecho pesado Mode — todos os "
                + "episódios e DLCs, montados dos seus próprios "
                + "pacotes.\n\n"
                + "Versão: " + APP_VERSION + ".\n\n"
                + "Otimização, etapa por etapa: recompilação "
                + "nativa, sincronização e ritmo de 30 fps, caminho "
                + "da memória de vídeo encurtado, drivers Vulkan de "
                + "verdade pela rota do Android, resolução interna "
                + "real 540p opcional, preset modo leve, HUD touch "
                + "com ícones 3D e conquistas locais estilo Xbox "
                + "360. O desempenho pode variar de dispositivo "
                + "pra dispositivo.\n\n"
                + "Criado por 73suave (@netherfiles). Qualquer obra "
                + "derivada — fork, porte, modificação ou "
                + "redistribuição — tem que manter os créditos a "
                + "73suave de forma visível.\n\n"
                + "Traga seu próprio jogo: nenhum arquivo do jogo "
                + "vem no APK.";
        }
        card.addView(note(body));
        TextView link = label("github.com/netherfiles/rehdarm64", 14);
        link.setTextColor(0xFFFF8A94);
        link.setPadding(0, dp(6), 0, dp(6));
        link.setOnClickListener(v -> openGithub());
        card.addView(link);
        Button gh = bigButton("Abrir no GitHub", false);
        gh.setOnClickListener(v -> openGithub());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(8);
        card.addView(gh, lp);
        page.addView(card);
        return page;
    }

    private void openGithub() {
        try {
            startActivity(new android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(
                    "https://github.com/netherfiles/rehdarm64")));
        } catch (Exception e) {
            Diag.logThrowable("openGithub", e);
        }
    }

    private TextView sectionTitle(String text) {
        TextView t = label(text, 17);
        PremiumTheme.styleSectionTitle(t);  // beta9 (A)
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private LinearLayout optionsPage() {
        // Alfa4: pages outgrew the fixed panel height; keep the
        // LinearLayout API but let it scroll vertically.
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 0, 0, dp(14));
        return page;
    }

    private View scrollable(View page) {
        // Todas as abas rolaveis (pedido do professor): pagina
        // inteira rola na vertical, com barra visivel de sinal.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** Altura util dos cards em pagina rolavel (tela deitada). */
    private int pageCardHeight() {
        int h = getResources().getDisplayMetrics().heightPixels
                - dp(148);
        return Math.max(dp(240), h);
    }

    private TextView note(String text) {
        TextView view = label(text, 13);
        view.setTextColor(0xFFFFE9EC);
        view.setLineSpacing(0f, 1.15f);
        view.setPadding(0, dp(2), 0, dp(8));
        return view;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            Fullscreen.apply(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Fullscreen.apply(this);
        if (!Integrity.ok(this)) return;
        if (playPulse == null && playButton != null) {
            playPulse = PremiumTheme.startPlayPulse(playButton);
        }
        refresh();
        refreshReports();
        pushMansionInfo();
        maybeFirstRunFlow();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!Integrity.ok(this)) return;
        // beta9 (A): nenhuma animacao rodando com o jogo aberto.
        PremiumTheme.stopPlayPulse(playButton, playPulse);
        playPulse = null;
        saveOptions();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedStroke(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private TextView label(String text, float size) {
        TextView view = new TextView(this);
        view.setText(tr(text));
        view.setTextSize(size);
        view.setTextColor(TEXT_MAIN);
        return view;
    }

    private Spinner optionSpinner(String[] labels, int selection) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item,
                trAll(labels)) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setTextColor(TEXT_MAIN);
                view.setTextSize(14);
                view.setPadding(dp(12), dp(8), dp(12), dp(8));
                return view;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getDropDownView(position, convertView, parent);
                view.setTextColor(TEXT_MAIN);
                view.setBackgroundColor(0xFF2A0A12);
                view.setPadding(dp(14), dp(12), dp(14), dp(12));
                return view;
            }
        };
        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selection);
        spinner.setBackground(roundedStroke(0xCC12030A, 0x99FF4D5E, dp(10)));
        spinner.setPopupBackgroundDrawable(roundedStroke(0xFF2A0A12, NEON_CYAN, dp(10)));
        return spinner;
    }

    private View optionRow(String name, Spinner spinner) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView text = label(name, 14);
        text.setTextColor(TEXT_DIM);
        row.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(spinner, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f));
        return row;
    }

    private static int indexOf(int[] values, int wanted) {
        return indexOf(values, wanted, values.length > 0 ? values[0] : 0);
    }

    /**
     * Index of {@code wanted}, or of {@code fallback} when the saved
     * pref is corrupt/unknown -- so a bad pref lands on the proven
     * default, never silently on values[0] (VRS off, submit
     * agrupado, FIFO desligado...).
     */
    private static int indexOf(int[] values, int wanted, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == wanted) {
                return i;
            }
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i] == fallback) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Fullscreen background (alfa6 premium): the Claire/Moira key
     * art the professor sent, bundled as assets/launcher_bg.jpg,
     * covering the whole screen without distortion. A user-dropped
     * launcher_bg.jpg/png in the game folder still wins. Focal
     * crop (not plain centerCrop): the focal point sits on Claire
     * (x 0.52) and high (y 0.30) so both faces and the logo stay
     * in frame in landscape and portrait alike.
     */
    private ImageView backgroundImage() {
        Bitmap bitmap = null;
        for (String name : new String[] {
                "launcher_bg.jpg", "launcher_bg.png"}) {
            File art = new File(GAME_DIR, name);
            if (art.isFile()) {
                bitmap = BitmapFactory.decodeFile(art.getAbsolutePath());
                if (bitmap != null) {
                    break;
                }
            }
        }
        if (bitmap == null) {
            try (java.io.InputStream in =
                         getAssets().open("launcher_bg.jpg")) {
                bitmap = BitmapFactory.decodeStream(in);
            } catch (java.io.IOException ignored) {
                // No bundled art: dark gradient fallback.
            }
        }
        if (bitmap == null) {
            return null;
        }
        final Bitmap art = bitmap;
        ImageView view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.MATRIX);
        view.setImageBitmap(art);
        view.addOnLayoutChangeListener((v, l, top, r, b,
                ol, ot, orr, ob) -> {
            int vw = r - l;
            int vh = b - top;
            if (vw <= 0 || vh <= 0) {
                return;
            }
            float scale = Math.max((float) vw / art.getWidth(),
                    (float) vh / art.getHeight());
            float dx = vw * 0.52f - art.getWidth() * scale * 0.52f;
            float dy = vh * 0.30f - art.getHeight() * scale * 0.30f;
            dx = Math.min(0f, Math.max(vw - art.getWidth() * scale, dx));
            dy = Math.min(0f, Math.max(vh - art.getHeight() * scale, dy));
            android.graphics.Matrix matrix = new android.graphics.Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate(dx, dy);
            view.setImageMatrix(matrix);
        });
        return view;
    }


    // ---- beta0.15.6: deteccao do aparelho (modelo/chip/grau) ----
    private static String deviceSoc() {
        String soc = "";
        if (Build.VERSION.SDK_INT >= 31) {
            soc = Build.SOC_MODEL == null ? "" : Build.SOC_MODEL;
        }
        if (soc.isEmpty()) soc = Build.HARDWARE == null ? "" : Build.HARDWARE;
        return soc;
    }
    private static String deviceHaystack() {
        return (Build.MANUFACTURER + " " + Build.MODEL + " "
                + Build.DEVICE + " " + Build.BOARD + " "
                + deviceSoc()).toLowerCase(java.util.Locale.ROOT);
    }
    /** GPU family -> bundled driver that matches it. */
    private static String detectedDriver() {
        String h = deviceHaystack();
        // Xclipse (Exynos 2200/2400/2500/2600) -> RADV.
        if (h.contains("xclipse") || h.contains("exynos 2200")
                || h.contains("exynos2200") || h.contains("s5e9925")
                || h.contains("exynos 2400") || h.contains("exynos2400")
                || h.contains("s5e9945") || h.contains("erd9945")
                || h.contains("exynos 2500") || h.contains("exynos 2600")) {
            return "radv";
        }
        // Mali GPUs: Exynos <=2100, Dimensity, Tensor, Kirin.
        if (h.contains("mali") || h.contains("dimensity")
                || h.contains("mt6") || h.contains("mt8")
                || h.contains("tensor") || h.contains("gs101")
                || h.contains("gs201") || h.contains("zuma")
                || h.contains("kirin") || h.contains("exynos")) {
            return "mali";
        }
        // PowerVR (IMG): Tensor G5/DXT, Rogue/BXM/BXS, Unisoc antigos.
        // Sem pacote custom legitimo p/ Android (DDK proprietario);
        // opcao powervr aceita .so do usuario, senao sistema.
        if (h.contains("powervr") || h.contains("rogue")
                || h.contains("bxm") || h.contains("bxs")
                || h.contains("dxt") || h.contains("tensor g5")
                || h.contains("img ")) {
            return "powervr";
        }
        // Adreno (Snapdragon/Qualcomm) -> Turnip (Mesa Freedreno).
        if (h.contains("adreno") || h.contains("snapdragon")
                || h.contains("qualcomm") || h.contains("qcom")
                || h.contains("sm8") || h.contains("sm7")
                || h.contains("sm6") || h.contains("sdm")
                || h.contains("msm")) {
            return "turnip";
        }
        return "system";
    }
    /** 0 fraco, 1 intermediario, 2 forte (pelo chip, nao pelo nome). */
    private static int deviceTier() {
        String h = deviceHaystack();
        String[] forte = {"8 elite", "8 gen 3", "8 gen 2", "8+ gen 1",
            "8 gen 1", "sm8650", "sm8550", "sm8475", "sm8450", "kalama",
            "pineapple", "sun", "exynos 2400", "exynos2400", "s5e9945",
            "erd9945", "exynos 2500", "exynos 2600", "dimensity 9400",
            "dimensity 9300", "dimensity 9200", "mt6989", "mt6985",
            "mt6983", "tensor g4", "tensor g3"};
        for (String k : forte) if (h.contains(k)) return 2;
        String[] medio = {"7+ gen", "7 gen", "778", "780", "855",
            "865", "870", "888", "sm7", "sm8", "exynos 2200",
            "exynos2200", "s5e9925", "exynos 2100", "exynos 1580",
            "exynos 1480", "exynos 1380", "dimensity 8300",
            "dimensity 8200", "dimensity 8100", "dimensity 8000",
            "dimensity 7300", "dimensity 7200", "mt689", "mt688",
            "tensor", "kirin 9"};
        for (String k : medio) if (h.contains(k)) return 1;
        return 0;
    }
    private static String deviceSummary() {
        int tier = deviceTier();
        String grau = tier == 2
                ? t("forte", "strong", "fuerte")
                : tier == 1
                ? t("intermediário", "mid-range", "intermedio")
                : t("fraco", "weak", "débil");
        String driver = detectedDriver();
        String driverNome = "radv".equals(driver) ? "RADV Xclipse"
                                : "turnip".equals(driver) ? "Turnip (Adreno)"
                : "powervr".equals(driver) ? "PowerVR (IMG)"
                : t("Sistema", "System", "Sistema");
        String config = tier == 2
                ? t("config recomendada: padrão (720p, 30 FPS, VRS "
                    + "2x2); trecho pesado: modo leve + 540p interno.",
                    "recommended config: default (720p, 30 FPS, VRS "
                    + "2x2); heavy sections: light mode + internal 540p.",
                    "config recomendada: predeterminada (720p, 30 "
                    + "FPS, VRS 2x2); trecho pesado: modo ligero + 540p "
                    + "interno.")
                : tier == 1
                ? t("config recomendada: 720p, 30 FPS, VRS 2x2, "
                    + "textura Baixa; trecho pesado: modo leve + 540p interno.",
                    "recommended config: 720p, 30 FPS, VRS 2x2, Low "
                    + "textures; trecho pesado: light mode + internal 540p.",
                    "config recomendada: 720p, 30 FPS, VRS 2x2, "
                    + "textura Baja; trecho pesado: modo ligero + 540p "
                    + "interno.")
                : t("config recomendada: modo leve + 540p interno + "
                    + "eco ligado, textura Mínima, 30 FPS.",
                    "recommended config: light mode + internal 540p "
                    + "+ eco on, Minimum textures, 30 FPS.",
                    "config recomendada: modo ligero + 540p interno "
                    + "+ eco activado, textura Mínima, 30 FPS.");
        return t("Aparelho detectado: ", "Detected device: ",
                "Equipo detectado: ") + Build.MANUFACTURER + " "
                + Build.MODEL + " (" + deviceSoc() + ") — "
                + t("grau ", "tier ", "grado ") + grau + ". "
                + t("Driver certo: ", "Right driver: ",
                        "Driver correcto: ")
                + driverNome + "; " + config;
    }

    /**
     * vc25: reconhece a GPU e escolhe o driver ajustado
     * automaticamente. Sem escolha salva, vale o detectado
     * (Mali -> MaliSX2, Xclipse -> RADV). Se o aparelho e Mali
     * mas ficou salvo driver de outra GPU (RADV/Turnip/PowerVR,
     * ex. pref herdada de outro aparelho), corrige pra MaliSX2
     * e registra no log; Sistema/Personalizado sao escolha do
     * usuario e ficam. Nao mexe em nenhuma opcao de desempenho.
     */
    private static String initialDriverChoice(
            android.content.SharedPreferences prefs) {
        String detected = detectedDriver();
        String saved = prefs.getString("vulkan_driver_v2", null);
        if (saved == null) {
            Diag.log("vc25 driver auto detected=" + detected
                    + " saved=none choice=" + detected);
            return detected;
        }
        if ("mali".equals(detected)
                && ("radv".equals(saved) || "turnip".equals(saved)
                        || "powervr".equals(saved))) {
            Diag.log("vc25 driver auto detected=mali saved=" + saved
                    + " choice=mali (driver de outra GPU corrigido)");
            return "mali";
        }
        Diag.log("vc25 driver auto detected=" + detected
                + " saved=" + saved + " choice=" + saved);
        return saved;
    }

    /** Index into DRIVER_VALUES for a saved pref value. */
    private static int driverIndex(String value) {
        for (int i = 0; i < DRIVER_VALUES.length; i++) {
            if (DRIVER_VALUES[i].equals(value)) {
                return i;
            }
        }
        return 1;  // radv: default do S24 FE / Xclipse
    }

    private String selectedDriver() {
        if (driverSpinner == null) {
            return "radv";
        }
        int idx = driverSpinner.getSelectedItemPosition();
        String v = idx >= 0 && idx < DRIVER_VALUES.length
                ? DRIVER_VALUES[idx] : "radv";
        return "import".equals(v) ? "custom" : v;
    }

    /**
     * Driver status for the Driver GPU card, per selected driver so
     * RADV and MaliSX2 never get mixed up. RADV: the user may drop a
     * zip/.so in /sdcard/REHDRemaster/driver/ (extracted here once so
     * native only ever sees the .so); otherwise the embedded RADV is
     * used. MaliSX2: embedded in the APK, with an optional
     * libvulkan_malisx2.so override in driver/. System: nothing.
     */
    private void refreshDriverStatus() {
        if (driverStatus == null) {
            return;
        }
        ensureGameFolder();
        String selected = selectedDriver();
        if ("system".equals(selected)) {
            PremiumWidgets.setChipState(driverChip,
                    t("Driver: sistema", "Driver: system",
                            "Driver: sistema"),
                    PremiumWidgets.ChipState.NEUTRAL);
            driverStatus.setText(t(
                    "Driver do sistema selecionado: nenhum driver "
                    + "customizado será carregado.",
                    "System driver selected: no custom driver will "
                    + "be loaded.",
                    "Driver del sistema seleccionado: no se cargará "
                    + "ningún driver personalizado."));
            return;
        }
        if ("mali".equals(selected)) {
            File override = new File(DRIVER_DIR, "libvulkan_malisx2.so");
            if (override.isFile()) {
                PremiumWidgets.setChipState(driverChip,
                        t("MaliSX2 · pasta driver/",
                                "MaliSX2 · driver/ folder",
                                "MaliSX2 · carpeta driver/"),
                        PremiumWidgets.ChipState.OK);
                driverStatus.setText(t("MaliSX2: usando "
                        + "libvulkan_malisx2.so de ",
                        "MaliSX2: using libvulkan_malisx2.so from ",
                        "MaliSX2: usando libvulkan_malisx2.so de ")
                        + DRIVER_DIR + " ("
                        + (override.length() / (1024 * 1024))
                        + t(" MB), que tem prioridade sobre o "
                            + "embutido. Só pra GPU Mali.",
                            " MB), which takes priority over the "
                            + "built-in one. Mali GPU only.",
                            " MB), que tiene prioridad sobre el "
                            + "integrado. Solo para GPU Mali."));
            } else {
                PremiumWidgets.setChipState(driverChip,
                        t("MaliSX2 0.7.0 embutido",
                                "MaliSX2 0.7.0 built-in",
                                "MaliSX2 0.7.0 integrado"),
                        PremiumWidgets.ChipState.OK);
                driverStatus.setText(t(
                        "MaliSX2 0.7.0 embutido no APK será usado — "
                        + "driver pra GPU Mali; no Xclipse (S24 FE) "
                        + "não usar, volte pro RADV. Um "
                        + "libvulkan_malisx2.so mais novo em ",
                        "Built-in MaliSX2 0.7.0 in the APK will be "
                        + "used — driver for Mali GPU; on Xclipse "
                        + "(S24 FE) do not use it, go back to RADV. A "
                        + "newer libvulkan_malisx2.so in ",
                        "MaliSX2 0.7.0 integrado en el APK será usado "
                        + "— driver para GPU Mali; en Xclipse (S24 FE) "
                        + "no usar, vuelve a RADV. Un "
                        + "libvulkan_malisx2.so más nuevo en ")
                        + DRIVER_DIR
                        + t(" tem prioridade sobre o embutido.",
                            " takes priority over the built-in one.",
                            " tiene prioridad sobre el integrado."));
            }
            return;
        }
        if ("turnip".equals(selected) || "powervr".equals(selected)
                || "custom".equals(selected)) {
            refreshUserDriverStatus(selected);
            return;
        }
        if ("radv_new".equals(selected)) {
            PremiumWidgets.setChipState(driverChip,
                    t("RADV novo 1fb017b embutido",
                            "New RADV 1fb017b built-in",
                            "RADV nuevo 1fb017b integrado"),
                    PremiumWidgets.ChipState.OK);
            driverStatus.setText(t(
                    "RADV Xclipse novo (Mesa 27.0.0-devel-1fb017b, "
                    + "build PGO) embutido no APK será usado, sem "
                    + "olhar a pasta driver/. O RADV atual (cc87fdf) "
                    + "segue na opção anterior como rollback.",
                    "New RADV Xclipse (Mesa 27.0.0-devel-1fb017b, "
                    + "PGO build) built into the APK will be used, "
                    + "without looking at the driver/ folder. The "
                    + "current RADV (cc87fdf) stays in the previous "
                    + "option as rollback.",
                    "RADV Xclipse nuevo (Mesa 27.0.0-devel-1fb017b, "
                    + "build PGO) integrado en el APK será usado, "
                    + "sin mirar la carpeta driver/. El RADV actual "
                    + "(cc87fdf) sigue en la opción anterior como "
                    + "rollback."));
            return;
        }
        // RADV Xclipse (default).
        File dir = new File(DRIVER_DIR);
        File so = new File(dir, "vulkan.radeon.so");
        if (!so.isFile() && !driverExtracting) {
            // The driver zip/.so may already be on the phone outside
            // DRIVER_DIR: dropped in the game folder root, or in the
            // sibling Doritos/Trials HD ports' driver folders. Find
            // it, copy or
            // extract it into DRIVER_DIR, and say where it came from
            // instead of reporting "not found".
            File candidate = findDriverCandidate();
            if (candidate != null) {
                driverExtracting = true;
                driverOrigin = candidate.getAbsolutePath();
                PremiumWidgets.setChipState(driverChip,
                        t("RADV: preparando…", "RADV: preparing…",
                                "RADV: preparando…"),
                        PremiumWidgets.ChipState.WARN);
                driverStatus.setText(t("RADV: preparando de ",
                        "RADV: preparing from ",
                        "RADV: preparando desde ")
                        + candidate.getAbsolutePath() + "…");
                new Thread(() -> {
                    boolean ok = candidate.getName().toLowerCase()
                            .endsWith(".zip")
                            ? extractDriverZip(candidate, dir)
                            : copyDriverSo(candidate, dir);
                    runOnUiThread(() -> {
                        driverExtracting = false;
                        Diag.log("driver prepare " + candidate.getAbsolutePath()
                                + " ok=" + ok);
                        refreshDriverStatus();
                    });
                }).start();
                return;
            }
        }
        if (so.isFile()) {
            String meta = readDriverMeta(new File(dir, "meta.json"));
            PremiumWidgets.setChipState(driverChip,
                    t("RADV · pasta driver/", "RADV · driver/ folder",
                            "RADV · carpeta driver/"),
                    PremiumWidgets.ChipState.OK);
            driverStatus.setText(t("RADV encontrado: ",
                    "RADV found: ", "RADV encontrado: ") + so.getName()
                    + t(" em ", " in ", " en ") + DRIVER_DIR
                    + " (" + (so.length() / (1024 * 1024)) + " MB)"
                    + (meta.isEmpty() ? "" : " — " + meta)
                    + (driverOrigin.isEmpty() ? ""
                            : t(" (veio de ", " (came from ",
                                    " (vino de ") + driverOrigin + ")")
                    + t(". Tem prioridade sobre o embutido.",
                            ". It takes priority over the built-in one.",
                            ". Tiene prioridad sobre el integrado."));
        } else {
            // beta11+: RADV embutido carrega via loader no S24 FE.
            PremiumWidgets.setChipState(driverChip,
                    t("RADV embutido · via loader",
                            "RADV built-in · via loader",
                            "RADV integrado · vía loader"),
                    PremiumWidgets.ChipState.OK);
            driverStatus.setText(t(
                    "RADV Xclipse embutido no APK será usado via "
                    + "loader do sistema (carrega no S24 FE; "
                    + "overlay/log confirmam o driver efetivo). Um "
                    + "zip/.so mais novo em ",
                    "Built-in RADV Xclipse in the APK will be used "
                    + "via the system loader (loads on the S24 FE; "
                    + "overlay/log confirm the effective driver). A "
                    + "newer zip/.so in ",
                    "RADV Xclipse integrado en el APK será usado vía "
                    + "loader del sistema (carga en el S24 FE; "
                    + "overlay/registro confirman el driver "
                    + "efectivo). Un zip/.so más nuevo en ")
                    + DRIVER_DIR + t(", em ", ", in ", ", en ")
                    + GAME_DIR
                    + t(" ou em /sdcard/Doritos/driver ou "
                        + "/sdcard/TrialsHD/driver tem prioridade.",
                        " or in /sdcard/Doritos/driver or "
                        + "/sdcard/TrialsHD/driver takes priority.",
                        " o en /sdcard/Doritos/driver o "
                        + "/sdcard/TrialsHD/driver tiene prioridad."));
        }
    }

    /** 1.0: Turnip/PowerVR/personalizado — driver do usuario.
     *  Aceita zip AdrenoTools (meta.json + .so) ou .so solto em
     *  driver/ ou driver/<tipo>/; extrai pra driver/<tipo>/ e o
     *  nativo carrega pelo mesmo loader+hook. Sem arquivo, cai pro
     *  sistema sozinho (nunca quebra a abertura). */
    private void refreshUserDriverStatus(String kind) {
        File sub = new File(DRIVER_DIR, kind);
        File so = userDriverSo(sub);
        if (so == null) so = userDriverSo(new File(DRIVER_DIR));
        String nome = "turnip".equals(kind) ? "Turnip (Adreno/Snapdragon)"
                : "powervr".equals(kind) ? "PowerVR (IMG)"
                : t("Personalizado", "Custom", "Personalizado");
        if (so != null) {
            String meta = readDriverMeta(new File(so.getParentFile(),
                    "meta.json"));
            PremiumWidgets.setChipState(driverChip,
                    nome + t(" \u00b7 pasta driver/",
                            " \u00b7 driver/ folder",
                            " \u00b7 carpeta driver/"),
                    PremiumWidgets.ChipState.OK);
            driverStatus.setText(nome + t(": usando ", ": using ",
                    ": usando ") + so.getName()
                    + " (" + (so.length() / (1024 * 1024)) + " MB)"
                    + (meta.isEmpty() ? "" : " \u2014 " + meta)
                    + t(". Se falhar, volta sozinho pro sistema; "
                        + "overlay/log mostram o driver efetivo.",
                        ". If it fails, it falls back to the system "
                        + "by itself; overlay/log show the effective "
                        + "driver.",
                        ". Si falla, vuelve solo al sistema; "
                        + "overlay/registro muestran el driver "
                        + "efectivo."));
            return;
        }
        // Zip do usuario esperando extracao?
        File zip = findUserDriverZip(new File(DRIVER_DIR));
        if (zip != null && !driverExtracting) {
            driverExtracting = true;
            PremiumWidgets.setChipState(driverChip,
                    nome + t(": preparando\u2026", ": preparing\u2026",
                            ": preparando\u2026"),
                    PremiumWidgets.ChipState.WARN);
            driverStatus.setText(nome + t(": preparando de ",
                    ": preparing from ", ": preparando desde ")
                    + zip.getName() + "\u2026");
            new Thread(() -> {
                boolean ok = extractUserDriverZip(zip, sub);
                runOnUiThread(() -> {
                    driverExtracting = false;
                    Diag.log("user driver prepare " + kind + " ok=" + ok);
                    refreshDriverStatus();
                });
            }).start();
            return;
        }
        PremiumWidgets.setChipState(driverChip,
                nome + t(" \u00b7 sem arquivo", " \u00b7 no file",
                        " \u00b7 sin archivo"),
                PremiumWidgets.ChipState.WARN);
        driverStatus.setText(nome + t(
                ": coloque o zip do driver (formato AdrenoTools, "
                + "com meta.json) ou o .so solto em ",
                ": put the driver zip (AdrenoTools format, with "
                + "meta.json) or the loose .so in ",
                ": pon el zip del driver (formato AdrenoTools, "
                + "con meta.json) o el .so suelto en ")
                + DRIVER_DIR + t(
                " e reabra esta aba. Sem arquivo, o jogo usa o "
                + "driver do sistema. ",
                " and reopen this tab. With no file, the game uses "
                + "the system driver. ",
                " y reabre esta pestaña. Sin archivo, el juego usa "
                + "el driver del sistema. ")
                + ("turnip".equals(kind)
                    ? t("Turnip é o driver aberto da Mesa pra "
                        + "Adreno; baixe de fonte oficial/comunidade "
                        + "conhecida.",
                        "Turnip is Mesa's open driver for Adreno; "
                        + "download it from an official/known "
                        + "community source.",
                        "Turnip es el driver abierto de Mesa para "
                        + "Adreno; descárgalo de una fuente "
                        + "oficial/comunidad conocida.")
                    : "powervr".equals(kind)
                    ? t("PowerVR não tem driver custom aberto pra "
                        + "Android; o do sistema já é o certo na "
                        + "maioria dos casos.",
                        "PowerVR has no open custom driver for "
                        + "Android; the system one is already right "
                        + "in most cases.",
                        "PowerVR no tiene driver personalizado "
                        + "abierto para Android; el del sistema ya es "
                        + "el correcto en la mayoría de los casos.")
                    : t("Vale qualquer .so Vulkan arm64 da sua GPU.",
                        "Any arm64 Vulkan .so for your GPU works.",
                        "Vale cualquier .so Vulkan arm64 de tu "
                        + "GPU.")));
    }

    private File userDriverSo(File dir) {
        String[] preferred = {"libvulkan_freedreno.so",
                "vulkan.freedreno.so", "vulkan.adreno.so",
                "vulkan.powervr.so", "libvulkan_powervr.so"};
        for (String name : preferred) {
            File f = new File(dir, name);
            if (f.isFile()) return f;
        }
        File[] files = dir.listFiles((d, name) -> name.endsWith(".so")
                && !name.equals("vulkan.radeon.so")
                && !name.equals("libvulkan_malisx2.so")
                && !name.equals("libhardware.so"));
        return files != null && files.length > 0 ? files[0] : null;
    }

    private File findUserDriverZip(File dir) {
        File[] files = dir.listFiles((d, name) ->
                name.toLowerCase().endsWith(".zip"));
        if (files == null) return null;
        for (File f : files) {
            if (f.length() > 64L * 1024 * 1024) continue;
            try (ZipInputStream in = new ZipInputStream(
                    new FileInputStream(f))) {
                ZipEntry e;
                while ((e = in.getNextEntry()) != null) {
                    String n = new File(e.getName()).getName();
                    if (n.endsWith(".so")
                            && !n.equals("vulkan.radeon.so")) {
                        return f;
                    }
                }
            } catch (IOException ex) {
                Diag.logThrowable("findUserDriverZip", ex);
            }
        }
        return null;
    }

    private boolean extractUserDriverZip(File zip, File dir) {
        dir.mkdirs();
        boolean any = false;
        try (ZipInputStream in = new ZipInputStream(
                new FileInputStream(zip))) {
            ZipEntry entry;
            byte[] buffer = new byte[64 * 1024];
            while ((entry = in.getNextEntry()) != null) {
                String name = new File(entry.getName()).getName();
                if (!name.endsWith(".so") && !name.equals("meta.json")) {
                    continue;
                }
                File out = new File(dir, name);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        fos.write(buffer, 0, read);
                    }
                }
                if (name.endsWith(".so")) any = true;
            }
        } catch (IOException e) {
            Diag.logThrowable("extractUserDriverZip", e);
            return false;
        }
        return any;
    }

    /**
     * Driver zip/.so outside DRIVER_DIR, in search order: zip in
     * DRIVER_DIR, then game folder root, then the sibling ports'
     * /sdcard/Doritos/driver and /sdcard/TrialsHD/driver.
     * A zip only counts if it actually contains vulkan.radeon.so (the
     * game folder also holds data zips); a loose .so only counts by
     * that exact name outside a driver folder.
     */
    private File findDriverCandidate() {
        File zip = findDriverZip(new File(DRIVER_DIR));
        if (zip != null && zipContainsDriver(zip)) {
            return zip;
        }
        File rootSo = new File(GAME_DIR, "vulkan.radeon.so");
        if (rootSo.isFile()) {
            return rootSo;
        }
        zip = findDriverZip(new File(GAME_DIR));
        if (zip != null && zipContainsDriver(zip)) {
            return zip;
        }
        for (String sibling : new String[] {"/sdcard/Doritos/driver",
                "/sdcard/TrialsHD/driver"}) {
            File siblingDir = new File(sibling);
            File siblingSo = new File(siblingDir, "vulkan.radeon.so");
            if (siblingSo.isFile()) {
                return siblingSo;
            }
            zip = findDriverZip(siblingDir);
            if (zip != null && zipContainsDriver(zip)) {
                return zip;
            }
        }
        return null;
    }

    private boolean zipContainsDriver(File zip) {
        // Driver packages are a few MB; never scan a game-data zip
        // (hundreds of MB) on the UI thread looking for the .so.
        if (zip.length() > 64L * 1024 * 1024) {
            return false;
        }
        try (ZipInputStream in = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (new File(entry.getName()).getName()
                        .equals("vulkan.radeon.so")) {
                    return true;
                }
            }
        } catch (IOException e) {
            Diag.logThrowable("zipContainsDriver", e);
        }
        return false;
    }

    private boolean copyDriverSo(File source, File dir) {
        File out = new File(dir, "vulkan.radeon.so");
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream fos = new FileOutputStream(out)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                fos.write(buffer, 0, read);
            }
            // meta.json next to the source .so, when present.
            File meta = new File(source.getParentFile(), "meta.json");
            if (meta.isFile()) {
                try (FileInputStream min = new FileInputStream(meta);
                     FileOutputStream mout = new FileOutputStream(
                             new File(dir, "meta.json"))) {
                    while ((read = min.read(buffer)) > 0) {
                        mout.write(buffer, 0, read);
                    }
                }
            }
            return out.isFile();
        } catch (IOException e) {
            Diag.logThrowable("copyDriverSo", e);
            return false;
        }
    }

    private File findDriverZip(File dir) {
        File[] files = dir.listFiles((d, name) ->
                name.toLowerCase().endsWith(".zip"));
        if (files == null || files.length == 0) {
            return null;
        }
        // Prefer a zip that actually contains the driver .so.
        for (File file : files) {
            if (zipContainsDriver(file)) {
                return file;
            }
        }
        return files[0];
    }

    private boolean extractDriverZip(File zip, File dir) {
        try (ZipInputStream in = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry;
            byte[] buffer = new byte[64 * 1024];
            while ((entry = in.getNextEntry()) != null) {
                String name = new File(entry.getName()).getName();
                if (!name.equals("vulkan.radeon.so")
                        && !name.equals("meta.json")
                        && !name.endsWith(".so")) {
                    continue;
                }
                File out = new File(dir, name);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        fos.write(buffer, 0, read);
                    }
                }
            }
            return new File(dir, "vulkan.radeon.so").isFile();
        } catch (IOException e) {
            Diag.logThrowable("extractDriverZip", e);
            return false;
        }
    }

    /** "name (driverVersion)" from the driver package meta.json. */
    private String readDriverMeta(File metaFile) {
        if (!metaFile.isFile()) {
            return "";
        }
        try {
            byte[] bytes = new byte[(int) Math.min(metaFile.length(), 8192)];
            try (FileInputStream in = new FileInputStream(metaFile)) {
                int read = in.read(bytes);
                if (read <= 0) {
                    return "";
                }
            }
            String json = new String(bytes, StandardCharsets.UTF_8);
            String name = jsonString(json, "name");
            String version = jsonString(json, "driverVersion");
            if (name.isEmpty()) {
                return "";
            }
            return version.isEmpty() ? name : name + " (" + version + ")";
        } catch (IOException e) {
            return "";
        }
    }

    private String jsonString(String json, String key) {
        String needle = "\"" + key + "\"";
        int at = json.indexOf(needle);
        if (at < 0) {
            return "";
        }
        int colon = json.indexOf(':', at + needle.length());
        int open = colon < 0 ? -1 : json.indexOf('"', colon);
        int close = open < 0 ? -1 : json.indexOf('"', open + 1);
        return close < 0 ? "" : json.substring(open + 1, close);
    }

    /** Persist options to SharedPreferences and to the file native reads. */
    private void saveOptions() {
        if (fpsSpinner == null) {
            return;
        }
        ensureGameFolder();
        int fpsCap = FPS_CAPS[fpsSpinner.getSelectedItemPosition()];
        int resHeight = RES_HEIGHTS[resSpinner.getSelectedItemPosition()];
        int resScale = resHeight > 720 ? resHeight / 720 : 1;
        int frameGen = FRAME_GENS[frameGenSpinner.getSelectedItemPosition()];
        int memexport = TOGGLES[memexportSpinner.getSelectedItemPosition()];
        int occlusion = TOGGLES[occlusionSpinner.getSelectedItemPosition()];
        int aniso = TOGGLES[anisoSpinner.getSelectedItemPosition()];
        int videoMode = resHeight > 720 ? 720 : resHeight;
        int submit = new int[]{0, 1, 2, 3, 4}[submitSpinner.getSelectedItemPosition()];
        int skipIncomplete =
                TOGGLES[skipIncompleteSpinner.getSelectedItemPosition()];
        int pipelineThreads =
                PIPELINE_THREADS[pipelineThreadsSpinner.getSelectedItemPosition()];
        int clearPage = TOGGLES[clearPageSpinner.getSelectedItemPosition()];
        int affinity = TOGGLES[affinitySpinner.getSelectedItemPosition()];
        int msaa2x = TOGGLES[msaaSpinner.getSelectedItemPosition()];
        int asyncShaders = TOGGLES[asyncShaderSpinner.getSelectedItemPosition()];
        int adpf = TOGGLES[adpfSpinner.getSelectedItemPosition()];
        int sustained = TOGGLES[sustainedSpinner.getSelectedItemPosition()];
        String driver = DRIVER_VALUES[driverSpinner.getSelectedItemPosition()];
        int vrs = VRS_VALUES[vrsSpinner.getSelectedItemPosition()];
        int fifo = TOGGLES[fifoSpinner.getSelectedItemPosition()];
        int gamma = TOGGLES[gammaSpinner.getSelectedItemPosition()];
        int unclipped = TOGGLES[unclippedSpinner.getSelectedItemPosition()];
        int eco = TOGGLES[ecoSpinner.getSelectedItemPosition()];
        int textureQuality =
                TEXTURE_VALUES[textureSpinner.getSelectedItemPosition()];
        int raidLight = TOGGLES[raidLightSpinner.getSelectedItemPosition()];
        int downscale = TOGGLES[downscaleSpinner.getSelectedItemPosition()];
        int skipDump = TOGGLES[skipDumpSpinner.getSelectedItemPosition()];
        int skipMirrorNotex =
                TOGGLES[skipMirrorNotexSpinner.getSelectedItemPosition()];
        int touchHud = TOGGLES[touchHudSpinner.getSelectedItemPosition()];
        int touchOpacity = new int[]{35, 50, 65, 80}[
                touchOpacitySpinner.getSelectedItemPosition()];
        int touchSize = new int[]{80, 100, 120, 140}[
                touchSizeSpinner.getSelectedItemPosition()];
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("fps_cap", fpsCap)
                .putInt("resolution_scale", resScale)
                .putInt("resolution_height", resHeight)
                .putInt("frame_gen", frameGen)
                .putInt("memexport_readback", memexport)
                .putInt("occlusion_query", occlusion)
                .putInt("anisotropic", aniso)
                .putInt("video_mode", videoMode)
                .putInt("submit_each_buffer_v3", submit)
                .putInt("skip_incomplete_frames", skipIncomplete)
                .putInt("pipeline_threads", pipelineThreads)
                .putInt("clear_page_state", clearPage)
                .putInt("affinity", affinity)
                .putInt("msaa2x", msaa2x)
                .putInt("async_shaders_v2", asyncShaders)
                .putInt("adpf", adpf)
                .putInt("sustained_mode", sustained)
                .putString("vulkan_driver_v2", driver)
                .putInt("vrs", vrs)
                .putInt("fifo_present_v3", fifo)
                .putInt("gamma_fast", gamma)
                .putInt("unclipped_cpu_v2", unclipped)
                .putInt("eco_mode", eco)
                .putInt("texture_quality", textureQuality)
                .putInt("raid_light", raidLight)
                .putInt("downscale_3_4", downscale)
                .putInt("skip_dump", skipDump)
                .putInt("skip_mirror_notex", skipMirrorNotex)
                .putInt("touch_hud", touchHud)
                .putInt("touch_hud_opacity", touchOpacity)
                .putInt("touch_hud_size", touchSize)
                .apply();
        // NACHO_FENCE66: radv_user_fence has no launcher spinner
        // (test toggle, native default 1); preserve a manually
        // edited line across this wholesale rewrite, otherwise
        // startGame()/onPause() would silently wipe the A/B off.
        String preservedRadvUserFence = null;
        String preservedPresentDevice = null;  // NACHO_FENCE67
        String preservedSysNorm16Keep = null;  // NACHO_SYSFMT68
        String preservedSysDxn = null;  // NACHO_SYSFMT69
        String preservedSysDxt5a = null;  // NACHO_SYSFMT69
        String preservedSysNorm16Drop = null;  // NACHO_SYSFMT69
        String preservedSysRtBlend = null;  // NACHO_SYSFMT70
        try {
            File optionsFile = new File(GAME_DIR, "rehd-options.txt");
            if (optionsFile.isFile()) {
                byte[] bytes = new byte[(int) Math.min(
                        optionsFile.length(), 65536)];
                try (FileInputStream in = new FileInputStream(optionsFile)) {
                    int read = in.read(bytes);
                    if (read > 0) {
                        String text = new String(bytes, 0, read,
                                StandardCharsets.UTF_8);
                        for (String line : text.split("\n")) {
                            if (line.trim().startsWith("radv_user_fence=")) {
                                preservedRadvUserFence = line.trim();
                            }
                            if (line.trim().startsWith("present_device=")) {
                                preservedPresentDevice = line.trim();
                            }
                            if (line.trim().startsWith("sys_norm16_keep=")) {
                                preservedSysNorm16Keep = line.trim();
                            }
                            if (line.trim().startsWith("sys_dxn=")) {
                                preservedSysDxn = line.trim();
                            }
                            if (line.trim().startsWith("sys_dxt5a=")) {
                                preservedSysDxt5a = line.trim();
                            }
                            if (line.trim().startsWith("sys_norm16_drop=")) {
                                preservedSysNorm16Drop = line.trim();
                            }
                            if (line.trim().startsWith("sys_rt_blend=")) {
                                preservedSysRtBlend = line.trim();
                            }
                        }
                    }
                }
            }
        } catch (IOException ignored) {
            // Native default (1) applies; never block saving options.
        }
        try (FileWriter writer = new FileWriter(
                new File(GAME_DIR, "rehd-options.txt"))) {
            writer.write("fps_cap=" + fpsCap + "\n");
            writer.write("resolution_scale=" + resScale + "\n");
            writer.write("frame_gen=" + frameGen + "\n");
            writer.write("memexport_readback=" + memexport + "\n");
            writer.write("occlusion_query=" + occlusion + "\n");
            writer.write("anisotropic=" + aniso + "\n");
            writer.write("video_mode=" + videoMode + "\n");
            writer.write("submit_each_buffer=" + submit + "\n");
            writer.write("skip_incomplete_frames=" + skipIncomplete + "\n");
            writer.write("pipeline_threads=" + pipelineThreads + "\n");
            writer.write("clear_page_state=0\n");  // vc9 vc7
            writer.write("affinity=" + affinity + "\n");
            writer.write("msaa2x=" + msaa2x + "\n");
            writer.write("async_shaders=" + asyncShaders + "\n");
            writer.write("adpf=" + adpf + "\n");
            writer.write("vulkan_driver=" + driver + "\n");
            // vc26: GPU Mali detectada -> preset Mali no nativo,
            // mesmo se o usuario escolher driver do sistema.
            writer.write("mali_device="
                    + ("mali".equals(detectedDriver()) ? 1 : 0) + "\n");
            writer.write("vrs=0\n");  // vc9 sem VRS
            writer.write("fifo_present=" + fifo + "\n");
            writer.write("gamma_fast=" + gamma + "\n");
            writer.write("unclipped_cpu=" + unclipped + "\n");
            writer.write("eco_mode=" + eco + "\n");
            writer.write("texture_quality=0\n");  // vc9 textura alta
            writer.write("raid_light=" + raidLight + "\n");
            writer.write("downscale_3_4=" + downscale + "\n");
            writer.write("skip_dump=1\n");  // vc9 vc7
            writer.write("skip_mirror_notex=1\n");  // vc9 vc7
            if (preservedRadvUserFence != null) {
                writer.write(preservedRadvUserFence + "\n");  // NACHO_FENCE66
            }
            if (preservedPresentDevice != null) {
                writer.write(preservedPresentDevice + "\n");  // NACHO_FENCE67
            }
            // vc5: defaults diagnosticos herdados do Revelations 2
            // (sys_norm16_drop=1) dropavam a familia norm16 inteira
            // e o Chris renderizava branco (k_16_16 958x no log
            // vc4). Valores bons explicitos vencem linha antiga
            // preservada na pasta do professor.
            writer.write("sys_norm16_keep=0\n"); // vc10 float linear
            writer.write("sys_dxn=1\n");
            writer.write("sys_dxt5a=1\n");
            writer.write("sys_norm16_drop=0\n");
            if (preservedSysRtBlend != null) {
                writer.write(preservedSysRtBlend + "\n");  // NACHO_SYSFMT70
            }
        } catch (IOException e) {
            Diag.logThrowable("saveOptions", e);
        }
        Diag.log("options " + APP_VERSION + " fps_cap=" + fpsCap
                + " resolution_scale=" + resScale
                + " frame_gen=" + frameGen + (frameGen == 2 ? "(2x)" : "(off)")
                + " eco=" + eco + " texture_quality=" + textureQuality + " vrs=" + vrs
                + " submit=" + submit + " async_shaders=" + asyncShaders
                + " driver=" + driver + " sustained=" + sustained
                + " fifo=" + fifo + " skip_dump=" + skipDump
                + " skip_mirror_notex=" + skipMirrorNotex
                + " raid_light=" + raidLight
                + " downscale_3_4=" + downscale);
    }

    private boolean hasAllFiles() {
        return Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager();
    }

    /**
     * Alfa7: create the game folder automatically on first launch —
     * /sdcard/REHDRemaster plus driver/ and rehd-data/, and a short
     * LEIA-ME.txt explaining where the game (extracted folder with default.xex) goes. No-op
     * without file permission (refresh()/onResume retries after the
     * user grants it). Beta1: the LEIA-ME is versioned -- an old
     * one written by us (Alfa/Beta header, older marker) is
     * rewritten in place on upgrade, so existing installs do not
     * keep stale instructions forever. A LEIA-ME that is not ours
     * (no Revelations header) is left untouched, and nothing else
     * in the folder is ever deleted here.
     */
    private boolean ensureGameFolder() {
        if (!hasAllFiles()) {
            return false;
        }
        File dir = new File(GAME_DIR);
        boolean created = !dir.isDirectory();
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, "driver").mkdirs();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, "rehd-data").mkdirs();
        if (!dir.isDirectory()) {
            Diag.log("ensureGameFolder: could not create " + GAME_DIR);
            return false;
        }
        File readme = new File(dir, "LEIA-ME.txt");
        String marker = "Versão do LEIA-ME: " + APP_VERSION + " (" + LANG + ")";
        boolean writeReadme = !readme.exists();
        if (!writeReadme) {
            String head = readFileHead(readme, 4096);
            boolean ours = head.contains("RE HD Remaster Alfa")
                    || head.contains("RE HD Remaster Beta")
                    || head.contains("RE HD Remaster (1.0)");
            writeReadme = ours && !head.contains(marker);
            if (!ours) {
                Diag.log("ensureGameFolder: LEIA-ME.txt nao e nosso, "
                        + "mantido como esta");
            }
        }
        if (writeReadme) {
            String text = "RE HD Remaster (" + APP_VERSION + ") — "
                    + t("pasta do jogo", "game folder",
                            "carpeta del juego") + "\n"
                    + "=====================================\n"
                    + marker + "\n\n"
                    + t("COMPLETO: Episódios 1, 2, 3 e 4, extras The "
                        + "Struggle e Little Miss e Compatibility Pack "
                        + "(trecho pesado Mode) — o jogo completo.\n\n"
                        + "Coloque aqui, nesta pasta (" + GAME_DIR
                        + "), o jogo (pasta extraída com default.xex) do Xbox 360: é o "
                        + "arquivo grande, sem extensão. Depois reabra "
                        + "o app — ele extrai o jogo sozinho, não "
                        + "precisa descompactar nada.\n\n"
                        + "Extras (Compatibility "
                        + "Pack, extras): coloque o pacote de cada um "
                        + "(arquivo único do Xbox, sem extensão) nesta "
                        + "mesma pasta e reabra o app — ele instala "
                        + "sozinho em rehd-data e o episódio aparece no "
                        + "jogo. Espere a instalação terminar antes de "
                        + "jogar. Depois de instalado, pode apagar o "
                        + "pacote pra liberar espaço.\n\n"
                        + "Não apague a pasta rehd-data: é onde ficam "
                        + "o save e o cache de shaders.\n\n"
                        + "Driver de GPU: o padrão já vem no APK e "
                        + "carrega via loader (RADV pra Xclipse, RADV "
                        + "novo 1fb017b como A/B, MaliSX2 pra GPU Mali, "
                        + "Turnip pra Adreno, PowerVR e personalizado — "
                        + "escolha na aba Driver GPU). A pasta driver/ "
                        + "é opcional, só pra um driver mais novo.\n\n"
                        + "Se o desempenho estiver ruim, abra o "
                        + "launcher e toque em \"Configurações "
                        + "recomendadas\" (720p, 30 FPS, VRS 2x2; não "
                        + "troca driver nem eco). Pro trecho pesado, ligue "
                        + "modo leve + Resolução interna 540p (3/4) na "
                        + "aba Imagem e reinicie. Save: "
                        + "exportar/importar/restaurar na aba Pasta do "
                        + "jogo, sempre com backup datado. Os arquivos "
                        + "rehd-*.txt são opções e logs do app.\n",
                        "COMPLETE: Episodes 1, 2, 3 and 4, extras The "
                        + "Struggle and Little Miss and the "
                        + "Compatibility Pack (trecho pesado Mode) — every "
                        + "episode and DLC.\n\n"
                        + "Put here, in this folder (" + GAME_DIR
                        + "), the Xbox 360 game (extracted folder with default.xex): it is "
                        + "the large file, with no extension. Then "
                        + "reopen the app — it extracts the game by "
                        + "itself, no need to unpack anything.\n\n"
                        + "Extras (Compatibility "
                        + "Pack, extras): put each package (single "
                        + "Xbox file, no extension) in this same "
                        + "folder and reopen the app — it installs by "
                        + "itself into rehd-data and the episode shows "
                        + "up in game. Wait for the install to finish "
                        + "before playing. Once installed, you can "
                        + "delete the package to free space.\n\n"
                        + "Do not delete the rehd-data folder: that is "
                        + "where the save and shader cache live.\n\n"
                        + "GPU driver: the default ships in the APK "
                        + "and loads via the loader (RADV for Xclipse, "
                        + "new RADV 1fb017b as A/B, MaliSX2 for Mali "
                        + "GPU, Turnip for Adreno, PowerVR and custom "
                        + "— pick in the GPU Driver tab). The driver/ "
                        + "folder is optional, only for a newer "
                        + "driver.\n\n"
                        + "If performance is bad, open the launcher "
                        + "and tap \"Recommended settings\" (720p, 30 "
                        + "FPS, VRS 2x2; it does not change driver or "
                        + "eco). For heavy sections, turn on light mode + "
                        + "Internal resolution 540p (3/4) in the "
                        + "Graphics tab and restart. Save: "
                        + "export/import/restore in the Game folder "
                        + "tab, always with a dated backup. The "
                        + "rehd-*.txt files are app options and "
                        + "logs.\n",
                        "COMPLETO: Episodios 1, 2, 3 y 4, extras The "
                        + "Struggle y Little Miss y Compatibility Pack "
                        + "(trecho pesado Mode) — todos los episodios y "
                        + "DLC.\n\n"
                        + "Pon aquí, en esta carpeta (" + GAME_DIR
                        + "), el juego (carpeta extraída con default.xex) de Xbox 360: "
                        + "es el archivo grande, sin extensión. Después "
                        + "reabre la app — extrae el juego sola, no "
                        + "hace falta descomprimir nada.\n\n"
                        + "Extras (Compatibility "
                        + "Pack, extras): pon el paquete de cada uno "
                        + "(archivo único de Xbox, sin extensión) en "
                        + "esta misma carpeta y reabre la app — se "
                        + "instala solo en rehd-data y el episodio "
                        + "aparece en el juego. Espera a que termine la "
                        + "instalación antes de jugar. Una vez "
                        + "instalado, puedes borrar el paquete para "
                        + "liberar espacio.\n\n"
                        + "No borres la carpeta rehd-data: ahí quedan "
                        + "la partida y la caché de shaders.\n\n"
                        + "Driver de GPU: el predeterminado ya viene "
                        + "en el APK y carga vía loader (RADV para "
                        + "Xclipse, RADV nuevo 1fb017b como A/B, "
                        + "MaliSX2 para GPU Mali, Turnip para Adreno, "
                        + "PowerVR y personalizado — elige en la "
                        + "pestaña Driver GPU). La carpeta driver/ es "
                        + "opcional, solo para un driver más "
                        + "nuevo.\n\n"
                        + "Si el rendimiento va mal, abre el launcher "
                        + "y toca \"Ajustes recomendados\" (720p, 30 "
                        + "FPS, VRS 2x2; no cambia driver ni eco). Para "
                        + "trecho pesado, activa modo ligero + Resolución "
                        + "interna 540p (3/4) en la pestaña Imagen y "
                        + "reinicia. Partida: exportar/importar/"
                        + "restaurar en la pestaña Carpeta del juego, "
                        + "siempre con copia fechada. Los archivos "
                        + "rehd-*.txt son opciones y registros de la "
                        + "app.\n");
            try (FileOutputStream out = new FileOutputStream(readme)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                Diag.log("ensureGameFolder: LEIA-ME.txt gravado ("
                        + APP_VERSION + ")");
            } catch (IOException e) {
                Diag.logThrowable("ensureGameFolder LEIA-ME", e);
            }
        }
        if (created) {
            Diag.log("ensureGameFolder: created " + GAME_DIR
                    + " (+ driver/, rehd-data/)");
        }
        return true;
    }

    /** First {@code maxBytes} of a file as UTF-8, "" on any error. */
    private static String readFileHead(File file, int maxBytes) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[maxBytes];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n,
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * Beta14: package scan, decoupled from the base game being
     * missing. Runs on every refresh() (cheap: listFiles + header
     * reads; signatures stop re-extraction, and the extractor itself
     * skips files already present with the right size, so a rerun
     * writes 0 bytes).
     *
     * - HD Remaster base package: extracted to GAME_DIR only when the
     *   extracted files are missing (unchanged behaviour).
     * - Marketplace DLC packages (episodes 2-4, Compatibility Pack,
     *   extras): installed into the XContent tree the runtime
     *   enumerates, rehd-data/0000000000000000/43430841/00000002/
     *   <package>/ (preserving DLC_EPISODE_0X/...), plus the .header
     *   sidecar under Headers/00000002/ with the display name read
     *   from the STFS metadata. No native/runtime change; deleting
     *   that folder undoes the install. The original package is
     *   never deleted automatically.
     */
    /** Guia curto em linguagem facil (pt/en/es). */
    private String guideText() {
        return t("Como colocar o jogo (3 passos):\n"
                + "1) Baixe o jogo (pasta extraída com default.xex) (arquivo grande, "
                + "sem extensão) e os DLCs que quiser.\n"
                + "2) Deixe os arquivos onde estão (Downloads serve!) "
                + "ou soltos em " + GAME_DIR + " — pode ser dentro "
                + "de subpasta. Não precisa renomear nem extrair.\n"
                + "3) Toque em “🔍 Procurar o jogo no celular”. "
                + "O app acha e instala sozinho; espere terminar e "
                + "toque em Jogar.\n"
                + "Se vier em .zip, pode deixar zipado que ele abre. "
                + ".rar/.7z precisa descompactar antes.",
                "How to add the game (3 steps):\n"
                + "1) Download the game (extracted folder with default.xex) (large file, "
                + "no extension) and any DLCs you want.\n"
                + "2) Leave the files where they are (Downloads is "
                + "fine!) or loose in " + GAME_DIR + " — a subfolder "
                + "is fine too. No renaming or extracting needed.\n"
                + "3) Tap “🔍 Find the game on this phone”. The app "
                + "finds and installs it by itself; wait for it to "
                + "finish and tap Play.\n"
                + "A .zip is fine, it opens it. .rar/.7z must be "
                + "extracted first.",
                "Cómo poner el juego (3 pasos):\n"
                + "1) Descarga el juego (carpeta extraída con default.xex) (archivo "
                + "grande, sin extensión) y los DLC que quieras.\n"
                + "2) Deja los archivos donde están (¡Descargas "
                + "sirve!) o sueltos en " + GAME_DIR + " — puede ser "
                + "dentro de una subcarpeta. No hay que renombrar ni "
                + "extraer.\n"
                + "3) Toca “🔍 Buscar el juego en el celular”. La "
                + "app lo encuentra e instala sola; espera a que "
                + "termine y toca Jugar.\n"
                + "Si viene en .zip, déjalo así que lo abre. "
                + ".rar/.7z hay que descomprimirlo antes.");
    }

    /** Botao Procurar: forca a busca automatica agora. */
    /** vc42: busca profunda do default.xex em todo o armazenamento. */
    private File deepFindGame(File dir, int depth) {
        if (dir == null || depth < 0) return null;
        File xex = findXex(dir);
        if (xex != null) return dir;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (!f.isDirectory()) continue;
            String n = f.getName();
            if (n.startsWith(".") || n.equals("Android")
                    || n.equals("rehd-data") || n.equals("driver")) continue;
            File found = deepFindGame(f, depth - 1);
            if (found != null) return found;
        }
        return null;
    }

    private void deepSearchGameAsync() {
        if (isGameDir(new File(GAME_DIR)) || !hasAllFiles()) return;
        new Thread(() -> {
            File root = Environment.getExternalStorageDirectory();
            File found = deepFindGame(root, 8);
            Diag.log("vc42 deep search found="
                    + (found == null ? "none" : found.getAbsolutePath()));
            if (found != null) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString("game_dir", found.getAbsolutePath())
                        .putBoolean("first_run_done", true).apply();
                runOnUiThread(() -> {
                    setGameDir(found.getAbsolutePath());
                    android.widget.Toast.makeText(this,
                            "Jogo encontrado: " + found.getAbsolutePath(),
                            android.widget.Toast.LENGTH_LONG).show();
                    refresh();
                });
            }
        }, "rehd-deep-search").start();
    }

    private void searchGameNow() {
        if (!hasAllFiles()) {
            askAllFiles();
            android.widget.Toast.makeText(this, t(
                    "Primeiro permita o acesso aos arquivos; depois "
                    + "toque em Procurar de novo.",
                    "First allow file access; then tap Search again.",
                    "Primero permite el acceso a los archivos; "
                    + "después toca Buscar de nuevo."),
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        ensureGameFolder();
        boolean baseMissing = !isGameDir(new File(GAME_DIR));
        packageStatus = t("🔍 Procurando o jogo no celular…",
                "🔍 Searching this phone for the game…",
                "🔍 Buscando el juego en el celular…");
        refresh();
        maybeExtractPackage(baseMissing, true);
    }

    private void maybeExtractPackage(boolean baseMissing) {
        maybeExtractPackage(baseMissing, false);
    }

    /**
     * 1.1: busca automatica. Antes so olhava o topo de GAME_DIR --
     * quem deixava o pacote em Downloads, numa subpasta ou zipado
     * ficava travado pedindo ajuda. Agora procura (thread, com
     * teto de arquivos) em GAME_DIR+subpastas, Download(s) e
     * Documents; pacote achado fora instala direto de la, sem
     * copiar 1,8 GB; jogo ja extraido numa subpasta vira a pasta
     * do jogo; .zip com o jogo dentro abre sozinho. Erro vira
     * dica clara (detectionHint), nunca silencio.
     */
    private void maybeExtractPackage(boolean baseMissing, boolean force) {
        if (packageExtracting || packageScanning || !hasAllFiles()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now - lastAutoScanMs < 15000) {
            return;
        }
        lastAutoScanMs = now;
        packageScanning = true;
        new Thread(() -> {
            try {
                scanAndInstall(baseMissing, force);
            } catch (Exception e) {
                Diag.logThrowable("auto-scan", e);
            } finally {
                packageScanning = false;
            }
        }).start();
    }

    private void scanAndInstall(boolean baseMissing, boolean force) {
        List<File> candidates = new ArrayList<>();
        List<File> zips = new ArrayList<>();
        List<String> hints = new ArrayList<>();
        File[] extracted = new File[1];
        int[] visited = {0};
        collectCandidates(new File(GAME_DIR), 4, candidates, zips,
                hints, extracted, visited);
        if (!DEFAULT_GAME_DIR.equals(GAME_DIR)) {
            collectCandidates(new File(DEFAULT_GAME_DIR), 3,
                    candidates, zips, hints, extracted, visited);
        }
        for (String root : new String[]{"/sdcard/Download",
                "/sdcard/Downloads", "/sdcard/Documents"}) {
            collectCandidates(new File(root), 5, candidates, zips,
                    hints, extracted, visited);
        }
        Diag.log("auto-scan visited=" + visited[0] + " candidates="
                + candidates.size() + " zips=" + zips.size());

        // Jogo ja extraido em outra pasta: adota como pasta do
        // jogo (so se a atual nao tem o jogo pronto).
        if (baseMissing && extracted[0] != null
                && !extracted[0].getAbsolutePath().equals(GAME_DIR)) {
            final String found = extracted[0].getAbsolutePath();
            Diag.log("auto-scan extracted game at " + found);
            runOnUiThread(() -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString("game_dir", found)
                        .putBoolean("first_run_done", true).apply();
                android.widget.Toast.makeText(this, t(
                        "✓ Jogo encontrado em ", "✓ Game found in ",
                        "✓ Juego encontrado en ") + found,
                        android.widget.Toast.LENGTH_LONG).show();
                setGameDir(found);
                ensureGameFolder();
                recreate();
            });
            return;
        }

        File pkg = null;
        List<File> dlcPackages = new ArrayList<>();
        java.util.Set<String> seenDlc = new java.util.HashSet<>();
        for (File file : candidates) {
            if (StfsExtractor.isRev2DlcPackage(file)) {
                String sig = "dlc:" + file.getName() + ":"
                        + file.length();
                if (!dlcTriedSignatures.contains(sig)
                        && seenDlc.add(sig)) {
                    dlcPackages.add(file);
                }
                continue;
            }
            if (pkg == null && StfsExtractor.isRev2Package(file)) {
                pkg = file;
            }
        }
        File zipBase = null;
        if (baseMissing && pkg == null) {
            for (File zip : zips) {
                if (zipLooksLikeGame(zip)) {
                    zipBase = zip;
                    break;
                }
            }
        }
        final File basePackage = baseMissing ? pkg : null;
        final File baseZip = zipBase;
        String baseSignature = basePackage != null
                ? basePackage.getAbsolutePath() + ":"
                        + basePackage.length()
                : baseZip != null
                        ? "zip:" + baseZip.getAbsolutePath() + ":"
                                + baseZip.length() : "";
        boolean baseWork = (basePackage != null || baseZip != null)
                && !baseSignature.equals(packageTriedSignature);
        if (!baseWork && dlcPackages.isEmpty()) {
            String hint = String.join("\n", hints);
            if (force && baseMissing && hint.isEmpty()) {
                hint = t("⚠ Não achei o jogo (pasta extraída com default.xex) em "
                        + GAME_DIR + ", Downloads nem Documentos. "
                        + "Confira se o download terminou (arquivo "
                        + "grande, sem extensão, ~1,8 GB) e toque em "
                        + "Procurar de novo.",
                        "⚠ I could not find the game (extracted folder with default.xex) in "
                        + GAME_DIR + ", Downloads or Documents. "
                        + "Check the download finished (large file, "
                        + "no extension, ~1.8 GB) and tap Search "
                        + "again.",
                        "⚠ No encontré el juego (carpeta extraída con default.xex) en "
                        + GAME_DIR + ", Descargas ni Documentos. "
                        + "Revisa que la descarga terminó (archivo "
                        + "grande, sin extensión, ~1,8 GB) y toca "
                        + "Buscar de nuevo.");
            }
            if (!hint.equals(detectionHint)) {
                detectionHint = hint;
                runOnUiThread(this::refresh);
            } else if (force) {
                runOnUiThread(this::refresh);
            }
            return;
        }
        detectionHint = "";
        if (baseWork) {
            packageTriedSignature = baseSignature;
        }
        for (File dlc : dlcPackages) {
            dlcTriedSignatures.add("dlc:" + dlc.getName() + ":"
                    + dlc.length());
        }
        packageExtracting = true;
        File foundFile = basePackage != null ? basePackage : baseZip;
        packageStatus = baseWork
                ? t("✓ Pacote do jogo encontrado em ",
                        "✓ Game package found at ",
                        "✓ Paquete del juego encontrado en ")
                        + foundFile.getAbsolutePath()
                        + t(" — instalando sozinho, espere…",
                            " — installing by itself, wait…",
                            " — instalando solo, espera…")
                : t("DLC encontrado: instalando…",
                        "DLC found: installing…",
                        "DLC encontrado: instalando…");
        runOnUiThread(this::refresh);
        List<String> done = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        if (baseWork) {
            long free = new File(GAME_DIR).getUsableSpace();
            if (free > 0 && free < 2600L * 1024 * 1024) {
                failed.add(t("⚠ Espaço livre insuficiente: sobram ",
                        "⚠ Not enough free space: only ",
                        "⚠ Espacio libre insuficiente: quedan ")
                        + (free / (1024 * 1024)) + t(" MB e o jogo "
                        + "precisa de ~2,6 GB livres pra instalar. "
                        + "Libere espaço e toque em Procurar.",
                        " MB free and the game needs ~2.6 GB free to "
                        + "install. Free up space and tap Search.",
                        " MB y el juego necesita ~2,6 GB libres para "
                        + "instalar. Libera espacio y toca Buscar."));
            } else {
                try {
                    long written = basePackage != null
                            ? StfsExtractor.extractGameFiles(
                                    basePackage, new File(GAME_DIR),
                                    (name, doneBytes, total) ->
                                            reportExtractProgress(
                                            t("Instalando o jogo",
                                              "Installing the game",
                                              "Instalando el juego"),
                                            name, doneBytes, total))
                            : extractGameZip(baseZip);
                    done.add(t("✓ Jogo instalado (",
                            "✓ Game installed (",
                            "✓ Juego instalado (")
                            + (written / (1024 * 1024))
                            + t(" MB). Pode tocar em Jogar!",
                                " MB). Tap Play!",
                                " MB). ¡Toca Jugar!"));
                    Diag.log("package extract ok bytes=" + written);
                } catch (Exception e) {
                    failed.add(t("⚠ Falha ao instalar o pacote: ",
                            "⚠ Failed to install the package: ",
                            "⚠ Fallo al instalar el paquete: ")
                            + e.getMessage() + t(". Confira se o "
                            + "download terminou e há espaço livre; "
                            + "depois toque em Procurar.",
                            ". Check the download finished and there "
                            + "is free space; then tap Search.",
                            ". Revisa que la descarga terminó y hay "
                            + "espacio libre; después toca Buscar."));
                    Diag.logThrowable("package extract", e);
                }
            }
        }
        for (File dlc : dlcPackages) {
            installDlcPackage(dlc, done, failed);
        }
        StringBuilder message = new StringBuilder();
        for (String part : done) {
            if (message.length() > 0) message.append("\n");
            message.append(part);
        }
        for (String part : failed) {
            if (message.length() > 0) message.append("\n");
            message.append(part);
        }
        final String text = message.toString();
        final boolean quiet = failed.isEmpty() && !done.isEmpty()
                && done.stream().allMatch(
                        s -> s.startsWith(t("DLC já instalado",
                                "DLC already installed",
                                "DLC ya instalado")));
        runOnUiThread(() -> {
            packageExtracting = false;
            packageStatus = text;
            if (!quiet && !text.isEmpty()) {
                android.widget.Toast.makeText(this, text,
                        android.widget.Toast.LENGTH_LONG).show();
            }
            refresh();
        });
    }

    /** Varredura com teto: pacotes STFS, zips e jogo extraido. */
    private void collectCandidates(File dir, int depth,
            List<File> candidates, List<File> zips,
            List<String> hints, File[] extracted, int[] visited) {
        if (dir == null || depth < 0 || visited[0] > 20000
                || !dir.isDirectory()) {
            return;
        }
        String name = dir.getName();
        if (name.equals("rehd-data") || name.equals("driver")
                || name.startsWith(".")) {
            return;
        }
        // Jogo ja extraido nesta pasta?
        if (extracted[0] == null && isGameDir(dir)) {
            extracted[0] = dir;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (++visited[0] > 20000) {
                return;
            }
            if (file.isDirectory()) {
                collectCandidates(file, depth - 1, candidates, zips,
                        hints, extracted, visited);
                continue;
            }
            long len = file.length();
            String lower = file.getName()
                    .toLowerCase(java.util.Locale.ROOT);
            if (lower.endsWith(".rar") || lower.endsWith(".7z")) {
                if (len > 100L * 1024 * 1024) {
                    hints.add(t("⚠ Achei ", "⚠ Found ", "⚠ Encontré ")
                            + file.getAbsolutePath() + t(", mas .rar/"
                            + ".7z o app não abre: descompacte ele e "
                            + "toque em Procurar.",
                            ", but the app cannot open .rar/.7z: "
                            + "extract it and tap Search.",
                            ", pero la app no abre .rar/.7z: "
                            + "descomprímelo y toca Buscar."));
                }
                continue;
            }
            if (lower.endsWith(".zip")) {
                if (len > 50L * 1024 * 1024) {
                    zips.add(file);
                }
                continue;
            }
            if (lower.endsWith(".part") || lower.endsWith(".crdownload")
                    || lower.endsWith(".tmp")) {
                if (len > 100L * 1024 * 1024) {
                    hints.add(t("⚠ Download ainda incompleto: ",
                            "⚠ Download still incomplete: ",
                            "⚠ Descarga aún incompleta: ")
                            + file.getAbsolutePath() + t(". Espere "
                            + "terminar e toque em Procurar.",
                            ". Wait for it to finish and tap Search.",
                            ". Espera a que termine y toca Buscar."));
                }
                continue;
            }
            // Pacote STFS: arquivo grande sem extensao conhecida.
            // O cabecalho decide (Title ID), nao o nome.
            if (len > 1024 * 1024 && (StfsExtractor.isRev2Package(file)
                    || StfsExtractor.isRev2DlcPackage(file))) {
                candidates.add(file);
            }
        }
    }

    /** Zip contem o jogo (extraido ou pacote STFS dentro)? */
    private boolean zipLooksLikeGame(File zip) {
        try (java.util.zip.ZipFile zf =
                new java.util.zip.ZipFile(zip)) {
            java.util.Enumeration<? extends ZipEntry> entries =
                    zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String n = e.getName().replace('\\', '/');
                if (n.endsWith("default.xex")
                        || n.contains("nativeXenon/")
                        || (!n.contains(".") && e.getSize()
                                > 500L * 1024 * 1024)) {
                    return true;
                }
            }
        } catch (Exception e) {
            Diag.logThrowable("zipLooksLikeGame " + zip.getName(), e);
        }
        return false;
    }

    /** Extrai jogo de dentro de .zip pra GAME_DIR (zip-slip guard). */
    private long extractGameZip(File zip) throws IOException {
        long written = 0;
        File destRoot = new File(GAME_DIR).getCanonicalFile();
        try (java.util.zip.ZipFile zf =
                new java.util.zip.ZipFile(zip)) {
            long total = 0;
            java.util.Enumeration<? extends ZipEntry> count =
                    zf.entries();
            while (count.hasMoreElements()) {
                total += Math.max(0, count.nextElement().getSize());
            }
            java.util.Enumeration<? extends ZipEntry> entries =
                    zf.entries();
            byte[] buf = new byte[256 * 1024];
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String n = e.getName().replace('\\', '/');
                // Pacote STFS dentro do zip: grava temporario e
                // extrai pelo caminho normal.
                if (!e.isDirectory() && !n.contains(".")
                        && e.getSize() > 500L * 1024 * 1024) {
                    File tmp = new File(GAME_DIR, ".pacote-temp");
                    try (java.io.InputStream in = zf.getInputStream(e);
                         FileOutputStream out =
                                 new FileOutputStream(tmp)) {
                        int r;
                        while ((r = in.read(buf)) > 0) {
                            out.write(buf, 0, r);
                            written += r;
                            reportExtractProgress(t("Abrindo o zip",
                                    "Opening the zip",
                                    "Abriendo el zip"), n, written,
                                    total);
                        }
                    }
                    try {
                        return StfsExtractor.extractGameFiles(tmp,
                                new File(GAME_DIR),
                                (name, doneBytes, tot) ->
                                        reportExtractProgress(
                                        t("Instalando o jogo",
                                          "Installing the game",
                                          "Instalando el juego"),
                                        name, doneBytes, tot));
                    } finally {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                }
                // Jogo ja extraido dentro do zip: so os caminhos
                // do jogo, achatando uma pasta-mae se houver.
                int at = n.indexOf("nativeXenon/");
                String rel = null;
                if (n.endsWith("default.xex")) {
                    rel = "default.xex";
                } else if (at >= 0) {
                    rel = n.substring(at);
                } else if (n.endsWith("arcadeinfo.xml")) {
                    rel = "arcadeinfo.xml";
                }
                if (rel == null || e.isDirectory()) {
                    continue;
                }
                File dest = new File(destRoot, rel).getCanonicalFile();
                if (!dest.getPath().startsWith(destRoot.getPath())) {
                    continue;
                }
                //noinspection ResultOfMethodCallIgnored
                dest.getParentFile().mkdirs();
                try (java.io.InputStream in = zf.getInputStream(e);
                     FileOutputStream out =
                             new FileOutputStream(dest)) {
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        out.write(buf, 0, r);
                        written += r;
                    }
                }
                reportExtractProgress(t("Instalando o jogo",
                        "Installing the game", "Instalando el juego"),
                        rel, written, total);
            }
        }
        return written;
    }

    /** Progress status shared by base extraction and DLC install. */
    private void reportExtractProgress(String label, String name,
                                       long doneBytes, long total) {
        if (total <= 0) {
            return;
        }
        long percent = doneBytes * 100 / total;
        String text = label + ": " + percent + "%"
                + (name.isEmpty() ? "" : " (" + name + ")");
        if (!text.equals(packageStatus) && percent % 5 == 0) {
            packageStatus = text;
            runOnUiThread(this::refresh);
        } else {
            packageStatus = text;
        }
    }

    /**
     * Installs one marketplace DLC package into the XContent tree
     * (see maybeExtractPackage). Runs on the extraction thread.
     */
    private void installDlcPackage(File dlc, List<String> done,
                                   List<String> failed) {
        String name = dlc.getName();
        String display = StfsExtractor.displayName(dlc);
        if (display.isEmpty()) {
            display = name;
        }
        // The runtime locates the package by file_name (42 chars max
        // in XCONTENT_DATA); an unsafe/overlong name would enumerate
        // but never open, so refuse it loudly instead.
        if (!isSafePackageName(name)) {
            Diag.log("DLC package skipped (invalid name): " + name
                    + " (" + display + ")");
            failed.add(t("DLC não instalado (nome de arquivo "
                    + "inválido): ",
                    "DLC not installed (invalid file name): ",
                    "DLC no instalado (nombre de archivo "
                    + "inválido): ") + name);
            return;
        }
        File dest = new File(GAME_DIR,
                "rehd-data/0000000000000000/43430841/00000002/" + name);
        File header = new File(GAME_DIR,
                "rehd-data/0000000000000000/43430841/Headers/00000002/"
                        + name + ".header");
        Diag.log("DLC package install start: " + name + " (" + display
                + ", " + dlc.length() + " bytes)");
        try {
            final String label = t("Instalando DLC ", "Installing DLC ", "Instalando DLC ") + display;
            long written = StfsExtractor.extractGameFiles(dlc, dest,
                    (fileName, doneBytes, total) -> reportExtractProgress(
                            label, fileName, doneBytes, total));
            // 1.0: o runtime conta qualquer pasta em 00000002 como
            // item (items=N), mesmo vazia — pasta vazia/incompleta
            // vira "nao tem jogo" dentro do jogo. So conta como
            // instalado se tiver conteudo de verdade.
            String[] children = dest.list();
            if (children == null || children.length == 0) {
                Diag.log("DLC package install EMPTY: " + name
                        + " (" + display + ")");
                failed.add(t("DLC não instalou (pasta vazia): ",
                        "DLC did not install (empty folder): ",
                        "El DLC no se instaló (carpeta vacía): ")
                        + display + t(". Feche e reabra o app pra "
                            + "tentar de novo; confira o espaço "
                            + "livre.",
                            ". Close and reopen the app to try "
                            + "again; check free space.",
                            ". Cierra y reabre la app para intentarlo "
                            + "de nuevo; revisa el espacio libre."));
                return;
            }
            try {
                StfsExtractor.writeDlcHeader(header, display, name);
            } catch (Exception e) {
                // Enumeration falls back to the folder name without a
                // header; log it, the install itself still counts.
                Diag.logThrowable("DLC header " + name, e);
            }
            Diag.log("DLC package installed: " + name + " (" + display
                    + ", " + written + " bytes written)");
            // written==0 on relaunch: extractor skips files already
            // present with the right size. Show the package size and
            // "ja instalado", never a misleading 0 MB.
            if (written == 0) {
                done.add(t("DLC já instalado: ",
                        "DLC already installed: ",
                        "DLC ya instalado: ") + display
                        + t(" (pacote ", " (package ", " (paquete ")
                        + (dlc.length() / (1024 * 1024)) + " MB).");
            } else {
                done.add(t("DLC instalado: ", "DLC installed: ",
                        "DLC instalado: ") + display + " ("
                        + (written / (1024 * 1024)) + " MB). "
                        + t("Pode apagar o pacote ",
                            "You can delete the package ",
                            "Puedes borrar el paquete ") + name
                        + t(" pra liberar espaço.",
                            " to free space.",
                            " para liberar espacio."));
            }
        } catch (Exception e) {
            Diag.logThrowable("DLC install " + name, e);
            failed.add(t("Falha ao instalar DLC ",
                    "Failed to install DLC ",
                    "Fallo al instalar el DLC ") + display + ": "
                    + e.getMessage());
        }
    }

    private static boolean isSafePackageName(String name) {
        if (name.isEmpty() || name.length() > 42
                || name.equals(".") || name.equals("..")) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_'
                    || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private void refresh() {
        if (status == null) {
            return;
        }
        // Cria a pasta na primeira abertura / assim que a permissao
        // de arquivos for concedida (onResume chama refresh()).
        ensureGameFolder();
        File dir = new File(GAME_DIR);
        refreshDriverStatus();
        File xexFile = findXex(new File(GAME_DIR));
        if (xexFile == null) xexFile = new File(GAME_DIR, "default.xex");
        File dataPak = xexFile;
        boolean xexOk = isGameDir(new File(GAME_DIR));
        boolean dataOk = xexOk;
        // beta9 (B): ponto ambar na aba Pasta quando falta jogo/acesso.
        if (tabBar != null) {
            tabBar.setBadge(5, !hasAllFiles() || !xexOk || !dataOk);
        }
        String access = hasAllFiles() ? t("sim","yes","sí") : t("não","no","no");
        String notFound = t("NÃO ENCONTRADO", "NOT FOUND",
                "NO ENCONTRADO");
        String xexStatus = !xexFile.isFile() ? notFound
                : (xexOk ? "ok (" + xexFile.length() + " bytes)"
                        : t("tamanho errado (", "wrong size (",
                                "tamaño incorrecto (")
                                + xexFile.length()
                                + t(" bytes, esperado ",
                                    " bytes, expected ",
                                    " bytes, esperado ")
                                + EXPECTED_XEX_SIZE
                                + t(" do HD Remaster, versão 0.0.0.5)",
                                    " from HD Remaster, version 0.0.0.5)",
                                    " del HD Remaster, versión 0.0.0.5)"));
        String pakStatus = !dataPak.isFile() ? notFound
                : (dataOk ? "ok (" + dataPak.length() + " bytes)"
                        : t("tamanho errado (", "wrong size (",
                                "tamaño incorrecto (")
                                + dataPak.length()
                                + t(" bytes, esperado ",
                                    " bytes, expected ",
                                    " bytes, esperado ")
                                + EXPECTED_TITLE_ARC_SIZE + ")");
        StringBuilder extras = new StringBuilder();
        boolean extrasOk = true;
        maybeExtractPackage(!xexOk);

        StringBuilder warning = new StringBuilder();
        if (!xexOk) {
            warning.append(t("AVISO: default.xex ausente ou de "
                    + "outra versão em ",
                    "WARNING: default.xex missing or from another "
                    + "version in ",
                    "AVISO: default.xex ausente o de otra versión "
                    + "en ")).append(GAME_DIR).append(".\n");
        }
        if (!dataOk) {
            warning.append(t("AVISO: ", "WARNING: ", "AVISO: ")
                    + TITLE_ARC + t(" ausente ou com tamanho errado "
                    + "em ", " missing or with wrong size in ",
                    " ausente o con tamaño incorrecto en "))
                    .append(GAME_DIR).append(".\n");
        }
        if (!packageExtracting && (!xexOk || !dataOk)) {
            warning.append(t(
                    "Ou coloque o pacote inteiro do HD Remaster (o "
                    + "arquivo único do Xbox, sem extensão) nesta "
                    + "pasta e reabra o app: ele extrai default.xex e "
                    + "nativeXenon/ sozinho.\n",
                    "Or put the whole game (extracted folder with default.xex) (the single "
                    + "Xbox file, no extension) in this folder and "
                    + "reopen the app: it extracts default.xex and "
                    + "nativeXenon/ by itself.\n",
                    "O pon el paquete entero del HD Remaster (el "
                    + "archivo único de Xbox, sin extensión) en esta "
                    + "carpeta y reabre la app: extrae default.xex y "
                    + "nativeXenon/ sola.\n"));
        }

        String folderStatus;
        if (!hasAllFiles()) {
            folderStatus = t("Pasta: aguardando permissão de "
                    + "arquivos para criar ",
                    "Folder: waiting for file permission to create ",
                    "Carpeta: esperando permiso de archivos para "
                    + "crear ") + GAME_DIR
                    + t(" automaticamente.", " automatically.",
                            " automáticamente.");
        } else if (!dir.isDirectory()) {
            folderStatus = t("Pasta: não consegui criar ", "Folder: could not create ", "Carpeta: no pude crear ") + GAME_DIR + ".";
        } else if (xexOk && dataOk) {
            folderStatus = t("Pasta criada — jogo encontrado. ✓", "Folder created — game found. ✓", "Carpeta creada — juego encontrado. ✓");
        } else if (packageExtracting) {
            folderStatus = t("Pasta criada — extraindo/instalando pacote…", "Folder created — extracting/installing package…", "Carpeta creada — extrayendo/instalando paquete…");
        } else {
            folderStatus = t("Pasta criada — aguardando jogo: "
                    + "coloque o jogo (pasta extraída com default.xex) aqui (veja o "
                    + "LEIA-ME.txt).",
                    "Folder created — waiting for the game: put the "
                    + "game (extracted folder with default.xex) here (see LEIA-ME.txt).",
                    "Carpeta creada — esperando el juego: pon el "
                    + "juego (carpeta extraída con default.xex) aquí (mira "
                    + "LEIA-ME.txt).");
        }
        // 1.0: Dados do jogo em linguagem facil primeiro (o que a
        // pessoa quer saber: posso jogar? o que falta?), detalhes
        // tecnicos depois, pra quem for depurar.
        boolean ready = xexOk && dataOk && extrasOk;
        StringBuilder easy = new StringBuilder();
        if (!hasAllFiles()) {
            easy.append(t("⚠ Falta dar acesso aos arquivos.\n"
                    + "Toque no botão abaixo e permita.\n",
                    "⚠ File access still needed.\n"
                    + "Tap the button below and allow it.\n",
                    "⚠ Falta dar acceso a los archivos.\n"
                    + "Toca el botón de abajo y permítelo.\n"));
        } else if (packageExtracting) {
            easy.append(t("⏳ Instalando o jogo… espere terminar.\n", "⏳ Installing the game… wait for it to finish.\n", "⏳ Instalando el juego… espera a que termine.\n"));
        } else if (ready) {
            easy.append(t("✓ Jogo pronto pra jogar! Completo: o jogo completo montam dos seus pacotes.\n", "✓ Game ready to play! Complete: the complete game mounts from your packages.\n", "✓ ¡Juego listo para jugar! Completo: el juego completo se montan desde tus paquetes.\n"));
        } else {
            easy.append(t("⚠ Ainda falta o jogo.\n", "⚠ The game is still missing.\n", "⚠ Todavía falta el juego.\n"))
                    .append(guideText()).append("\n");
            if (!detectionHint.isEmpty()) {
                easy.append(detectionHint).append("\n");
            }
        }
        easy.append(t("\nEpisódios e extras instalados (completo = Ep. 1-4 + extras + trecho pesado):\n", "\nEpisodes and extras installed (complete = Ep. 1-4 + extras + trecho pesado):\n", "\nEpisodios y extras instalados (completo = Ep. 1-4 + extras + trecho pesado):\n"));
        java.util.Map<String, String> knownDlc =
                new java.util.LinkedHashMap<>();
        knownDlc.put("D84A892A", t("Episódio 2: Contemplation",
                "Episode 2: Contemplation",
                "Episodio 2: Contemplation"));
        knownDlc.put("162EB7AE", t("Episódio 3: Judgment",
                "Episode 3: Judgment", "Episodio 3: Judgment"));
        knownDlc.put("65BC1203", t("Episódio 4: Metamorphosis",
                "Episode 4: Metamorphosis",
                "Episodio 4: Metamorphosis"));
        knownDlc.put("60C10E12", "Extra: The Struggle (Moira)");
        knownDlc.put("AF91A53C", "Extra: Little Miss (Natalia)");
        knownDlc.put("C27391CF", "Compatibility Pack (trecho pesado Mode)");
        File dlcRoot = new File(GAME_DIR,
                "rehd-data/0000000000000000/43430841/00000002");
        // 1.0: instalado de verdade = pasta com conteudo + header.
        // Pasta vazia (extracao interrompida) o runtime conta como
        // item, mas o jogo nao acha os arquivos ("nao tem jogo").
        java.util.Set<String> installed = new java.util.HashSet<>();
        java.util.Set<String> incomplete = new java.util.HashSet<>();
        File headerRoot = new File(GAME_DIR,
                "rehd-data/0000000000000000/43430841/Headers/00000002");
        File[] dlcDirs = dlcRoot.listFiles();
        if (dlcDirs != null) {
            for (File d : dlcDirs) {
                if (!d.isDirectory() || d.getName().length() < 8) {
                    continue;
                }
                String key = d.getName().substring(0, 8)
                        .toUpperCase(java.util.Locale.ROOT);
                String[] children = d.list();
                boolean hasContent = children != null
                        && children.length > 0;
                boolean hasHeader = new File(headerRoot,
                        d.getName() + ".header").isFile();
                if (hasContent && hasHeader) {
                    installed.add(key);
                } else {
                    incomplete.add(key);
                }
            }
        }
        int dlcCount = 0;
        for (String key : knownDlc.keySet()) {
            if (installed.contains(key)) {
                dlcCount++;
            }
        }
        easy.append(ready
                ? t("  ✓ HD Remaster (jogo base)\n",
                    "  ✓ HD Remaster (base game)\n",
                    "  ✓ HD Remaster (juego base)\n")
                : t("  ○ HD Remaster (jogo base) — falta\n",
                    "  ○ HD Remaster (base game) — missing\n",
                    "  ○ HD Remaster (juego base) — falta\n"));
        for (java.util.Map.Entry<String, String> e
                : knownDlc.entrySet()) {
            if (installed.contains(e.getKey())) {
                easy.append("  ✓ ").append(e.getValue()).append("\n");
            } else if (incomplete.contains(e.getKey())) {
                easy.append("  ⚠ ").append(e.getValue())
                        .append(t(" — instalação incompleta: feche "
                                + "e reabra o app com o pacote na "
                                + "pasta\n",
                                " — incomplete install: close and "
                                + "reopen the app with the package in "
                                + "the folder\n",
                                " — instalación incompleta: cierra y "
                                + "reabre la app con el paquete en la "
                                + "carpeta\n"));
            } else {
                easy.append("  ○ ").append(e.getValue())
                        .append(t(" — não instalado\n", " — not installed\n",
                                " — no instalado\n"));
            }
        }
        easy.append(dlcCount == knownDlc.size()
                ? t("  ★ Completo! Todos os ", "  ★ Complete! All ",
                        "  ★ ¡Completo! Todos los ") + dlcCount
                        + t(" DLCs instalados — o jogo completo "
                            + "e DLCs!\n",
                            " DLCs installed — the complete game and "
                            + "DLC!\n",
                            " DLC instalados — ¡todos los episodios "
                            + "y DLC!\n")
                : t("  DLCs instalados: ", "  DLCs installed: ",
                        "  DLC instalados: ") + dlcCount
                        + t(" de ", " of ", " de ")
                        + knownDlc.size() + "\n");
        if (dlcCount != lastDlcCountLogged) {
            lastDlcCountLogged = dlcCount;
            Diag.log("DLC instalados: " + dlcCount + "/"
                    + knownDlc.size() + " (items esperado no jogo)");
        }
        easy.append(t(
                "\nPra instalar um episódio: coloque o pacote dele "
                + "solto nesta pasta e reabra o app. Ele instala "
                + "sozinho. Depois pode apagar o pacote pra liberar "
                + "espaço.\n",
                "\nTo install an episode: put its package loose in "
                + "this folder and reopen the app. It installs by "
                + "itself. Afterwards you can delete the package to "
                + "free space.\n",
                "\nPara instalar un episodio: pon su paquete "
                + "suelto en esta carpeta y reabre la app. Se "
                + "instala solo. Después puedes borrar el paquete "
                + "para liberar espacio.\n"));
        if (dlcCount > 0) {
            easy.append(t(
                    "\nEpisódio instalado mas com cadeado no jogo? "
                    + "Não é instalação: o jogo pede concluir o "
                    + "episódio anterior. Dá pra destravar com um "
                    + "save completo nos botões de save abaixo (com "
                    + "backup automático do seu save).\n",
                    "\nEpisode installed but locked in game? That "
                    + "is not the install: the game asks you to "
                    + "finish the previous episode. You can unlock "
                    + "it with a complete save using the save "
                    + "buttons below (with automatic backup of "
                    + "your save).\n",
                    "\n¿Episodio instalado pero con candado en el "
                    + "juego? No es la instalación: el juego pide "
                    + "terminar el episodio anterior. Puedes "
                    + "desbloquearlo con una partida completa en los "
                    + "botones de partida de abajo (con copia "
                    + "automática de tu partida).\n"));
        }
        boolean hasSave = new File(GAME_DIR,
                "rehd-data/B13EBABEBABEBABE/43430841/00000001/"
                + "savedata.dat/savedata.dat").isFile();
        easy.append(hasSave
                ? t("\n✓ Seu save está guardado.\n",
                    "\n✓ Your save is stored.\n",
                    "\n✓ Tu partida está guardada.\n")
                : t("\n○ Ainda sem save (começa quando jogar).\n",
                    "\n○ No save yet (it starts when you play).\n",
                    "\n○ Aún sin partida (empieza cuando "
                    + "juegues).\n"));
        easy.append(t("\nPasta do jogo: ", "\nGame folder: ",
                "\nCarpeta del juego: ") + GAME_DIR + "\n");
        status.setText(easy
                + (packageStatus.isEmpty() ? "" : "\n" + packageStatus
                        + "\n")
                + t("\n—— detalhes técnicos ——\n",
                        "\n—— technical details ——\n",
                        "\n—— detalles técnicos ——\n")
                + folderStatus + "\n"
                + "default.xex: " + xexStatus + "\n"
                + TITLE_ARC + ": " + pakStatus + "\n"
                + extras
                + t("Acesso a arquivos: ", "File access: ",
                        "Acceso a archivos: ") + access + "\n\n"
                + (warning.length() > 0 ? warning + "\n" : "")
                + libraryReport() + "\n"
                + "Log: " + GAME_DIR + "/rehd-log.txt");
    }

    /** Tries to load the native libraries and reports the result on screen. */
    private String libraryReport() {
        StringBuilder text = new StringBuilder(t("Bibliotecas:\n", "Libraries:\n", "Bibliotecas:\n"));
        for (String name : new String[] {"c++_shared", "rexruntime", "rexgpu-xenos", "main"}) {
            try {
                System.loadLibrary(name);
                text.append("  ").append(name).append(": ok\n");
            } catch (Throwable error) {
                text.append("  ").append(name).append(": ").append(error).append("\n");
                Diag.logThrowable("load " + name, error);
            }
        }
        return text.toString();
    }

    /**
     * Reports tab: last "rehd perf" samples and recent errors from
     * /sdcard/REHDRemaster/rehd-log.txt. Reads only the tail of the file so a
     * huge log never lands in the UI whole.
     */
    private void refreshReports() {
        if (reportText == null) {
            return;
        }
        File log = new File(GAME_DIR, "rehd-log.txt");
        if (!log.isFile()) {
            reportText.setText(t(
                    "Nenhum relatório ainda.\n\nJogue um pouco e "
                    + "volte aqui: o FPS médio e os erros da última "
                    + "sessão aparecem nesta aba.\n\nArquivo "
                    + "esperado: ",
                    "No report yet.\n\nPlay a little and come back "
                    + "here: the average FPS and errors from the "
                    + "last session show up in this tab.\n\n"
                    + "Expected file: ",
                    "Aún no hay informe.\n\nJuega un poco y vuelve "
                    + "aquí: los FPS medios y los errores de la "
                    + "última sesión aparecen en esta pestaña.\n\n"
                    + "Archivo esperado: ")
                    + GAME_DIR + "/rehd-log.txt");
            return;
        }
        List<String> perf = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        try {
            String tail = readTail(log, 384 * 1024);
            for (String line : tail.split("\n")) {
                int perfAt = line.indexOf("rehd perf");
                if (perfAt >= 0) {
                    perf.add(shorten(line, perfAt));
                    continue;
                }
                String lower = line.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("[error]") || lower.contains("[fatal]")) {
                    errors.add(shorten(line, line.indexOf("] [")));
                }
            }
        } catch (IOException e) {
            Diag.logThrowable("refreshReports", e);
            reportText.setText(t("Não consegui ler o log: ", "Could not read the log: ", "No pude leer el registro: ") + e.getMessage());
            return;
        }

        StringBuilder text = new StringBuilder();
        text.append(t("Desempenho da última sessão (a cada 10 s):\n", "Last session performance (every 10 s):\n", "Rendimiento de la última sesión (cada 10 s):\n"));
        if (perf.isEmpty()) {
            text.append(t("  sem amostras ainda — jogue um pouco e toque em Atualizar.\n", "  no samples yet — play a little and tap Refresh.\n", "  sin muestras aún — juega un poco y toca Actualizar.\n"));
        } else {
            for (String line : lastOf(perf, 10)) {
                text.append("  ").append(line).append("\n");
            }
        }
        text.append(t("\nErros recentes:\n", "\nRecent errors:\n", "\nErrores recientes:\n"));
        if (errors.isEmpty()) {
            text.append(t("  nenhum erro registrado. 🎉\n", "  no errors recorded. 🎉\n", "  ningún error registrado. 🎉\n"));
        } else {
            for (String line : lastOf(errors, 10)) {
                text.append("  ").append(line).append("\n");
            }
        }
        text.append(t("\nLog completo: ", "\nFull log: ", "\nRegistro completo: ")).append(GAME_DIR).append("/rehd-log.txt");
        reportText.setText(text.toString());
    }

    /** "HH:mm:ss rehd perf ..." / trimmed error line, capped for the UI. */
    private static String shorten(String line, int from) {
        String time = line.length() >= 20 && line.charAt(0) == '['
                ? line.substring(12, 20) + " " : "";
        String body = from >= 0 ? line.substring(from) : line;
        String result = time + body.trim();
        return result.length() > 140 ? result.substring(0, 140) + "…" : result;
    }

    private static List<String> lastOf(List<String> lines, int count) {
        return lines.subList(Math.max(0, lines.size() - count), lines.size());
    }

    private static String readTail(File file, int maxBytes) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long length = raf.length();
            long start = Math.max(0, length - maxBytes);
            raf.seek(start);
            byte[] buffer = new byte[(int) (length - start)];
            raf.readFully(buffer);
            String text = new String(buffer, StandardCharsets.UTF_8);
            if (start > 0) {
                int firstNewline = text.indexOf('\n');
                if (firstNewline >= 0) {
                    text = text.substring(firstNewline + 1);
                }
            }
            return text;
        }
    }

    private static void setGameDir(String dir) {
        GAME_DIR = dir;
        DRIVER_DIR = dir + "/driver";
    }

    private boolean existingDefaultInstall() {
        File dir = new File(DEFAULT_GAME_DIR);
        return new File(dir, "default.xex").isFile()
                || new File(dir, "rehd-data").isDirectory()
                || new File(dir, "LEIA-ME.txt").isFile();
    }

    private boolean firstRunPending() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        return prefs.getString("game_dir", null) == null
                && !prefs.getBoolean("first_run_done", false);
    }

    /** Primeiro uso: autorizacao -> seletor de pasta -> salva. */
    private void maybeFirstRunFlow() {
        // vc43: permissao de arquivos pedida sempre na abertura
        // (instalacao limpa nao pedia e a busca nao achava nada)
        if (!hasAllFiles() && !firstRunPromptShown) {
            firstRunPromptShown = true;
            new AlertDialog.Builder(this)
                    .setTitle(tr("Acesso aos arquivos"))
                    .setMessage(tr("Pra achar o jogo onde ele estiver no celular, o app precisa de acesso a todos os arquivos. Toque em Permitir e ative a opcao na tela seguinte."))
                    .setPositiveButton(tr("Permitir"), (d, w) -> {
                        firstRunPromptShown = false;
                        askAllFiles();
                    })
                    .setNegativeButton(tr("Agora nao"), (d, w) -> {
                        firstRunPromptShown = false;
                        if (firstRunPending()) finishFirstRun(DEFAULT_GAME_DIR);
                    })
                    .show();
            return;
        }
        if (!firstRunPending() || firstRunPromptShown) {
            return;
        }
        if (existingDefaultInstall()) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean("first_run_done", true).apply();
            ensureGameFolder();
            refresh();
            return;
        }
        firstRunPromptShown = true;
        if (!hasAllFiles()) {
            new AlertDialog.Builder(this)
                    .setTitle(tr("Acesso aos arquivos"))
                    .setMessage(tr("Pra achar o jogo e os DLCs na pasta que "
                            + "voce escolher, o app precisa de acesso a "
                            + "todos os arquivos. Toque em Permitir e "
                            + "ative a opcao na tela seguinte."))
                    .setPositiveButton(tr("Permitir"), (d, w) -> {
                        firstRunPromptShown = false;
                        askAllFiles();
                    })
                    .setNegativeButton(tr("Agora nao"), (d, w) ->
                            finishFirstRun(DEFAULT_GAME_DIR))
                    .show();
        } else {
            // 1.1: sem seletor de pasta no primeiro uso (era o que
            // mais confundia). Pasta padrao + busca automatica em
            // subpastas/Downloads; seletor continua na aba Pasta.
            finishFirstRun(DEFAULT_GAME_DIR);
        }
    }

    private void pickGameFolder() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, 41);
        } catch (Exception e) {
            Diag.logThrowable("pickGameFolder", e);
            finishFirstRun(DEFAULT_GAME_DIR);
        }
    }

    private void finishFirstRun(String dir) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("game_dir", dir)
                .putBoolean("first_run_done", true).apply();
        setGameDir(dir);
        ensureGameFolder();
        Diag.log("first run game_dir=" + dir);
        recreate();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 43) {
            Uri pickedUri = data != null ? data.getData() : null;
            if (resultCode == RESULT_OK && pickedUri != null) {
                importPickedDriver(pickedUri);
            } else {
                refreshDriverStatus();
            }
            return;
        }
        if (requestCode == 42) {
            Uri pickedUri = data != null ? data.getData() : null;
            if (resultCode == RESULT_OK && pickedUri != null) {
                confirmImportPickedSave(pickedUri);
            }
            return;
        }
        if (requestCode != 41) {
            return;
        }
        firstRunPromptShown = false;
        Uri uri = data != null ? data.getData() : null;
        if (resultCode != RESULT_OK || uri == null) {
            if (firstRunPending()) {
                finishFirstRun(DEFAULT_GAME_DIR);
            }
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            Diag.logThrowable("takePersistableUriPermission", e);
        }
        String path = treeUriToPath(uri);
        if (path == null) {
            android.widget.Toast.makeText(this,
                    t("Não consegui usar essa pasta; usando ",
                            "Could not use that folder; using ",
                            "No pude usar esa carpeta; usando ")
                            + DEFAULT_GAME_DIR,
                    android.widget.Toast.LENGTH_LONG).show();
            finishFirstRun(DEFAULT_GAME_DIR);
            return;
        }
        File picked = new File(path);
        File resolved = resolveGameDir(picked, 6);
        if (resolved != null) {
            Diag.log("pickFolder resolved=" + resolved.getAbsolutePath());
            finishFirstRun(resolved.getAbsolutePath());
            return;
        }
        Diag.log("pickFolder no xex under " + path
                + " readable=" + picked.canRead()
                + " list=" + (picked.list() == null ? "null"
                        : String.valueOf(picked.list().length)));
        if (picked.list() == null && !hasAllFiles()) {
            Diag.log("pickFolder unreadable, asking all-files");
            askAllFiles();
        }
        android.widget.Toast.makeText(this,
                "Pasta salva, mas não achei default.xex nela nem nas subpastas. Confira se o jogo está extraído (não zip/ISO/GOD).",
                android.widget.Toast.LENGTH_LONG).show();
        finishFirstRun(path);
    }

    /** content://.../tree/primary%3APasta -> /storage/emulated/0/Pasta */
    private String treeUriToPath(Uri uri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(uri);
            int colon = docId.indexOf(':');
            if (colon < 0) {
                return null;
            }
            String volume = docId.substring(0, colon);
            String rel = docId.substring(colon + 1);
            String base = null;
            try {
                android.os.storage.StorageManager sm =
                        (android.os.storage.StorageManager)
                                getSystemService(STORAGE_SERVICE);
                for (android.os.storage.StorageVolume v
                        : sm.getStorageVolumes()) {
                    String uuid = v.getUuid();
                    if (("primary".equals(volume) && v.isPrimary())
                            || volume.equals(uuid)) {
                        java.io.File d = v.getDirectory();
                        if (d != null) base = d.getAbsolutePath();
                        break;
                    }
                }
            } catch (Exception ignored) {}
            if (base == null) base = "primary".equals(volume)
                    ? Environment.getExternalStorageDirectory()
                            .getAbsolutePath()
                    : "/storage/" + volume;
            return rel.isEmpty() ? base : base + "/" + rel;
        } catch (Exception e) {
            Diag.logThrowable("treeUriToPath", e);
            return null;
        }
    }

    private void askAllFiles() {
        Diag.log("askAllFiles");
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Diag.logThrowable("askAllFiles", e);
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    private void startGame() {
        Diag.log("startGame");
        saveOptions();
        if (packageExtracting) {
            android.widget.Toast.makeText(this,
                    tr("Extraindo o pacote do jogo, aguenta aí…"),
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!isGameDir(new File(GAME_DIR))) {
            File nested = resolveGameDir(new File(GAME_DIR), 4);
            if (nested != null) {
                Diag.log("startGame nested game at "
                        + nested.getAbsolutePath());
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString("game_dir",
                                nested.getAbsolutePath())
                        .putBoolean("first_run_done", true).apply();
                setGameDir(nested.getAbsolutePath());
            }
        }
        if (!isGameDir(new File(GAME_DIR))) {
            File xexFile = findXex(new File(GAME_DIR));
            Diag.log("startGame blocked: missing game files dir="
                    + GAME_DIR + " xex="
                    + (xexFile == null ? "none"
                            : xexFile.getName() + ":"
                                    + xexFile.length())
                    + " expected=" + EXPECTED_XEX_SIZE);
            refresh();
            new AlertDialog.Builder(this)
                    .setTitle(t("Ainda falta o jogo", "Game still missing",
                            "Todavía falta el juego"))
                    .setMessage(guideText()
                            + (detectionHint.isEmpty() ? ""
                                    : "\n\n" + detectionHint))
                    .setPositiveButton(t("🔍 Procurar no celular",
                            "🔍 Search this phone",
                            "🔍 Buscar en el celular"),
                            (d, w) -> searchGameNow())
                    .setNegativeButton(t("Entendi", "Got it", "Entendido"),
                            null)
                    .show();
            return;
        }
        // Nativo abre "default.xex" exato; RGH pode vir Default.xex.
        try {
            File xex = findXex(new File(GAME_DIR));
            File lower = new File(GAME_DIR, "default.xex");
            if (xex != null && !lower.isFile()) {
                java.nio.file.Files.createSymbolicLink(
                        lower.toPath(), xex.toPath());
                Diag.log("startGame symlink default.xex -> "
                        + xex.getName());
            }
        } catch (Exception e) {
            Diag.logThrowable("default.xex symlink", e);
        }
        Diag.log("startGame ok dir=" + GAME_DIR);
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra("game_dir", GAME_DIR);
        startActivity(intent);
    }

    // ---- vc5: ponte do launcher Mansion com o runtime real ----
    // Sem simulacao: ready/cache/path/device/version vem do estado
    // real; settings/play mexem nos mesmos spinners do saveOptions.

    /** Opcoes atuais do runtime -> prefs que o menu Mansion le. */
    private void syncMansionOptions() {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            int resH = prefs.getInt("resolution_height", 720);
            String resolution = resH <= 480 ? "854 × 480"
                    : resH <= 540 ? "960 × 540"
                    : resH >= 1440 ? "2560 × 1440" : "1280 × 720";
            String driver = prefs.getString("vulkan_driver_v2", detectedDriver());
            String driverLabel = "system".equals(driver) ? "Sistema"
                                        : "turnip".equals(driver) ? "Turnip"
                    : "powervr".equals(driver) ? "PowerVR"
                    : "panvk_frist".equals(driver) ? "PanVK-Frist"
                    : "panvk_faux".equals(driver) ? "PanVK-Faux1"
                    : "custom".equals(driver) ? prefs.getString("imported_driver_label", "Importar") : "RADV Xclipse";
            int tex = prefs.getInt("texture_quality", 0);
            JSONObject cfg = new JSONObject();
            cfg.put("resolution", resolution);
            cfg.put("driver", driverLabel);
            cfg.put("texture", tex == 1 ? "Baixa" : tex == 2 ? "Mínima" : "Alta");
            cfg.put("aa", prefs.getInt("msaa2x", 0) != 0 ? "MSAA 2x" : "Desligado");
            cfg.put("target", prefs.getInt("fps_cap", 30) > 30 ? 60 : 30);
            cfg.put("eco", prefs.getInt("eco_mode", 0) != 0);
            cfg.put("shaders", prefs.getInt("async_shaders_v2", 1) != 0);
            cfg.put("hud", prefs.getInt("touch_hud", 1) != 0);
            cfg.put("fps", prefs.getInt("fps_counter", 1) != 0);
            getSharedPreferences("mansion.v1", MODE_PRIVATE).edit()
                    .putString("options", cfg.toString()).apply();
        } catch (Throwable e) {
            Diag.logThrowable("syncMansionOptions", e);
        }
    }

    private void pushMansionInfo() {
        if (mansionLauncher == null) return;
        try {
            File marker = new File(GAME_DIR,
                    "rehd-data/cache/nacho_pretranslate_done_v1.txt");
            JSONObject info = new JSONObject();
            info.put("ready", isGameDir(new File(GAME_DIR)));
            info.put("cache", marker.isFile());
            info.put("path", GAME_DIR);
            info.put("device", Build.MANUFACTURER + " " + Build.MODEL
                    + " (" + deviceSoc() + ")");
            info.put("version", APP_VERSION);
            String drv = getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString("vulkan_driver_v2", detectedDriver());
            info.put("driver", "system".equals(drv) ? "Sistema"
                                        : "turnip".equals(drv) ? "Turnip"
                    : "powervr".equals(drv) ? "PowerVR"
                    : "panvk_frist".equals(drv) ? "PanVK-Frist"
                    : "panvk_faux".equals(drv) ? "PanVK-Faux1"
                    : "custom".equals(drv) ? getSharedPreferences(PREFS, MODE_PRIVATE).getString("imported_driver_label", "Importar") : "RADV Xclipse");
            info.put("importedDriver", getSharedPreferences(PREFS, MODE_PRIVATE).getString("imported_driver_label", null));
            mansionLauncher.update(info);
        } catch (Throwable e) {
            Diag.logThrowable("pushMansionInfo", e);
        }
    }

    private void applyMansionSettings(JSONObject cfg) {
        try {
            String resolution = cfg.optString("resolution", "1280 × 720");
            int resH = resolution.startsWith("854") ? 480
                    : resolution.startsWith("960") ? 540
                    : resolution.startsWith("2560") ? 1440 : 720;
            resSpinner.setSelection(indexOf(RES_HEIGHTS, resH));
            String driver = cfg.optString("driver", "RADV Xclipse");
            driverSpinner.setSelection(driverIndex(
                    "Sistema".equals(driver) ? "system"
                                        : "Turnip".equals(driver) ? "turnip"
                    : "PowerVR".equals(driver) ? "powervr"
                    : "PanVK-Frist".equals(driver) ? "panvk_frist"
                    : "PanVK-Faux1".equals(driver) ? "panvk_faux"
                    : "Importar".equals(driver) || driver.startsWith("Importado")
                    ? "custom" : "radv"));
            String tex = cfg.optString("texture", "Alta");
            textureSpinner.setSelection(indexOf(TEXTURE_VALUES,
                    "Baixa".equals(tex) ? 1 : "Mínima".equals(tex) ? 2 : 0));
            msaaSpinner.setSelection(
                    "MSAA 2x".equals(cfg.optString("aa")) ? 1 : 0);
            fpsSpinner.setSelection(indexOf(FPS_CAPS,
                    cfg.optInt("target", 30) > 30 ? 60 : 30, 30));
            ecoSpinner.setSelection(cfg.optBoolean("eco") ? 1 : 0);
            asyncShaderSpinner.setSelection(
                    cfg.optBoolean("shaders", true) ? 1 : 0);
            touchHudSpinner.setSelection(
                    cfg.optBoolean("hud", true) ? 1 : 0);
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putInt("fps_counter", cfg.optBoolean("fps", true) ? 1 : 0)
                    .apply();
            saveOptions();
            Diag.log("mansion settings " + cfg);
        } catch (Throwable e) {
            Diag.logThrowable("applyMansionSettings", e);
        }
    }

    private void onMansionEvent(String type, String json) {
        try {
            JSONObject data = json == null || json.isEmpty()
                    ? new JSONObject() : new JSONObject(json);
            Diag.log("mansion event " + type);
            switch (type) {
                case "play":
                    applyMansionSettings(data);
                    startGame();
                    break;
                case "settings":
                    applyMansionSettings(data);
                    break;
                case "folder":
                    pickGameFolder();
                    break;
                case "importDriver":
                    pickDriverToImport();
                    break;
                case "open": {
                    String url = data.optString("url", "");
                    if (url.startsWith("https://youtube.com/")
                            || url.startsWith("https://www.youtube.com/")
                            || url.startsWith("https://github.com/")
                            || url.startsWith("https://yagox-scripts.github.io/")) {
                        openUrl(url);
                    }
                    break;
                }
                case "gate":
                    Diag.log("hiago gate pending");
                    break;
                case "verify":
                    refresh();
                    pushMansionInfo();
                    break;
                case "clear": {
                    File cache = new File(GAME_DIR, "rehd-data/cache");
                    int[] n = {0};
                    deleteRecMansion(cache, n);
                    Diag.log("mansion clearShaderCache files=" + n[0]);
                    pushMansionInfo();
                    break;
                }
                case "log":
                    shareLogs();
                    break;
                case "back":
                    moveTaskToBack(true);
                    break;
                default:
                    break;
            }
        } catch (Throwable e) {
            Diag.logThrowable("onMansionEvent " + type, e);
        }
    }

    private void deleteRecMansion(File f, int[] n) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecMansion(k, n);
        if (f.delete()) n[0]++;
    }

}
