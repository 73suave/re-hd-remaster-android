package com.netherfiles.rehd;

import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.hardware.input.InputManager;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;
import org.libsdl.app.SDLActivity;

import ui.mansion.MansionView;

/** SDL3 host activity. SDL owns the surface and calls SDL_main in libmain.so. */
public final class GameActivity extends SDLActivity {
    static {
        System.loadLibrary("rexruntime");
        System.loadLibrary("main");
    }

    private final Handler overlayHandler = new Handler(Looper.getMainLooper());
    private MansionView mansionHud;
    private final java.util.Set<String> mansionPressed =
            new java.util.HashSet<>();
    private float mansionStickX;
    private float mansionStickY;
    private InputManager inputManager;
    private boolean gamepadConnected;
    private boolean integrityBlocked;
    private final java.util.ArrayDeque<long[]> statSamples =
            new java.util.ArrayDeque<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (!Integrity.ok(this)) {
            // vc24: super.onCreate e obrigatorio (SuperNotCalledException
            // se pular). SDL so carrega libs aqui; o jogo nao comeca sem
            // onResume/surface. Mostra o bloqueio no launcher (Activity
            // comum) e encerra esta antes de qualquer resume.
            integrityBlocked = true;
            super.onCreate(savedInstanceState);
            Intent blocked = new Intent(this, MainActivity.class);
            blocked.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(blocked);
            finish();
            return;
        }
        Diag.log("GameActivity.onCreate enter");
        try {
            String gameDir = getIntent().getStringExtra("game_dir");
            if (gameDir == null || gameDir.isEmpty()) {
                gameDir = MainActivity.GAME_DIR;
            }
            Diag.log("GameActivity game_dir=" + gameDir);
            try {
                nativeSetPaths(gameDir);
                Diag.log("GameActivity nativeSetPaths ok");
            } catch (Throwable error) {
                Diag.logThrowable("nativeSetPaths", error);
            }
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            // Alfa6: sustained mode holds clocks up = heat (the
            // professor's +2 degrees on entry). Default off now,
            // A/B toggle in Desempenho ("Modo sustentado").
            try {
                boolean sustained = getSharedPreferences("rehd_options",
                        MODE_PRIVATE).getInt("sustained_mode", 0) != 0;
                getWindow().setSustainedPerformanceMode(sustained);
                Diag.log("sustainedPerformance=" + sustained);
            } catch (Throwable error) {
                Diag.logThrowable("sustainedPerformance", error);
            }
            // Alfa12: vota na maior taxa do painel. A 30 fps, painel
            // a 120 Hz quantiza a exibicao em 8,3 ms (frame = 4
            // refreshes); a 60 Hz qualquer jitter cruza a fronteira
            // e vira 16,7/50 ms alternado. Nao deixar o painel
            // decidir sozinho.
            try {
                android.view.Display display = getWindowManager()
                        .getDefaultDisplay();
                android.view.Display.Mode best = null;
                for (android.view.Display.Mode mode
                        : display.getSupportedModes()) {
                    if (best == null
                            || mode.getRefreshRate() > best.getRefreshRate()) {
                        best = mode;
                    }
                }
                if (best != null) {
                    android.view.WindowManager.LayoutParams lp =
                            getWindow().getAttributes();
                    lp.preferredDisplayModeId = best.getModeId();
                    lp.preferredRefreshRate = best.getRefreshRate();
                    getWindow().setAttributes(lp);
                    Diag.log("refreshVote=" + best.getRefreshRate()
                            + "Hz mode=" + best.getModeId());
                }
            } catch (Throwable error) {
                Diag.logThrowable("refreshVote", error);
            }
            super.onCreate(savedInstanceState);
            Fullscreen.apply(this);
            Diag.log("GameActivity.onCreate returned from SDLActivity");
            installMansionHud();
            installTelemetry();
            vc21Index=new Vc21Index(gameDir);
            Thread indexer=new Thread(vc21Index,"REHD-index");
            indexer.setDaemon(true);
            indexer.start();
            installPrecompileScreen();
        } catch (Throwable error) {
            Diag.logThrowable("GameActivity.onCreate", error);
            showError(error);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            Fullscreen.apply(this);
        } else {
            releaseMansionInput();
        }
    }

    @Override
    protected void onResume() {
        // vc24: super PRIMEIRO, sempre. Sem isso o Android lanca
        // SuperNotCalledException em performResume (crash Beta 1.0
        // no Xiaomi/Mali; nao era a GPU, era lifecycle).
        super.onResume();
        if (integrityBlocked || !Integrity.ok(this)) return;
        Fullscreen.apply(this);
        if (mansionHud != null) mansionHud.onResume();
        updateGamepadAutoHide();
    }

    // V3: D-pad do controle fisico troca de arma no jogo (SDL
    // recebe o evento normalmente); aqui so refletimos o slot
    // no HUD via equipped(). Mapa igual ao touch: w1=cima,
    // w4=baixo, w2=esquerda, w3=direita.
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (mansionHud != null
                && event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
            int slot = 0;
            switch (event.getKeyCode()) {
                case android.view.KeyEvent.KEYCODE_DPAD_UP: slot = 1; break;
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT: slot = 2; break;
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: slot = 3; break;
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN: slot = 4; break;
                default: break;
            }
            if (slot != 0) mansionHud.equipped(slot);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        // Voltar passa pelo HUD: editando, cancela a edicao; fora
        // disso o evento back fecha o jogo (volta ao launcher).
        if (mansionHud != null) {
            mansionHud.backPressed();
        } else {
            super.onBackPressed();
        }
    }

    /**
     * vc5: HUD Mansion do professor (zip do GPT), design identico,
     * no lugar do TouchHudView herdado (apagado). Input ligado no
     * driver sintetico real (nativeTouchState, soma com controle
     * fisico); telemetria real via stats(); olho esconde/restaura,
     * segurar edita; GameSir conectado esconde sozinho (olho fica).
     */
    private void installMansionHud() {
        try {
            android.content.SharedPreferences prefs =
                    getSharedPreferences("rehd_options", MODE_PRIVATE);
            boolean enabled = prefs.getInt("touch_hud", 1) != 0;
            nativeTouchEnabled(1);
            Diag.log("mansion HUD enabled=" + enabled);
            mansionHud = new MansionView(this, true,
                    new MansionView.Host() {
                        @Override public void ready(MansionView view) {
                            updateGamepadAutoHide();
                        }
                        @Override public void event(String type,
                                String json) {
                            onMansionHudEvent(type, json);
                        }
                    });
            addContentView(mansionHud, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            inputManager = (InputManager) getSystemService(INPUT_SERVICE);
            if (inputManager != null) {
                inputManager.registerInputDeviceListener(
                        new InputManager.InputDeviceListener() {
                            @Override public void onInputDeviceAdded(int id) {
                                updateGamepadAutoHide();
                            }
                            @Override public void onInputDeviceRemoved(int id) {
                                updateGamepadAutoHide();
                            }
                            @Override public void onInputDeviceChanged(int id) {
                                updateGamepadAutoHide();
                            }
                        }, overlayHandler);
            }
        } catch (Throwable error) {
            Diag.logThrowable("mansionHud", error);
        }
    }

    private void updateGamepadAutoHide() {
        boolean connected = false;
        try {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice dev = InputDevice.getDevice(id);
                if (dev == null || dev.isVirtual()) continue;
                int sources = dev.getSources();
                if ((sources & InputDevice.SOURCE_GAMEPAD)
                        == InputDevice.SOURCE_GAMEPAD
                        || (sources & InputDevice.SOURCE_JOYSTICK)
                        == InputDevice.SOURCE_JOYSTICK) {
                    connected = true;
                    Diag.log("mansion HUD gamepad=" + dev.getName());
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        if (connected != gamepadConnected) {
            gamepadConnected = connected;
            Diag.log("mansion HUD auto-hide=" + connected);
            if (connected) releaseMansionInput();
            if (mansionHud != null) mansionHud.setAutoHidden(connected);
        }
    }

    private void onMansionHudEvent(String type, String json) {
        try {
            if ("back".equals(type)) {
                releaseMansionInput();
                finish();
                return;
            }
            if (!"input".equals(type)) return;
            JSONObject data = new JSONObject(json);
            String key = data.optString("key");
            if ("stick".equals(key)) {
                org.json.JSONArray v = data.optJSONArray("value");
                mansionStickX = v != null ? (float) v.optDouble(0) : 0f;
                mansionStickY = v != null ? (float) v.optDouble(1) : 0f;
            } else if (data.optBoolean("value")) {
                mansionPressed.add(key);
            } else {
                mansionPressed.remove(key);
            }
            sendMansionTouchState();
        } catch (Throwable error) {
            Diag.logThrowable("mansionHudEvent", error);
        }
    }

    // Mapa real Xbox 360 (mesmo do HUD antigo): LT mirar, RT
    // atirar/faca, LB sub-arma, RB cura, A acao/correr, B esquiva,
    // X pegar/recarregar, Y trocar, LS agachar, RS lanterna,
    // D-pad armas, Back mapa, Start pausa.
    private void sendMansionTouchState() {
        int buttons = 0;
        if (mansionPressed.contains("w1")) buttons |= 0x0001;
        if (mansionPressed.contains("w4")) buttons |= 0x0002;
        if (mansionPressed.contains("w2")) buttons |= 0x0004;
        if (mansionPressed.contains("w3")) buttons |= 0x0008;
        if (mansionPressed.contains("pause")) buttons |= 0x0010;
        if (mansionPressed.contains("map")) buttons |= 0x0020;
        if (mansionPressed.contains("crouch")) buttons |= 0x0040;
        if (mansionPressed.contains("light")) buttons |= 0x0080;
        if (mansionPressed.contains("bomb")) buttons |= 0x0100;
        if (mansionPressed.contains("heal")) buttons |= 0x0200;
        if (mansionPressed.contains("run")
                || mansionPressed.contains("action")) buttons |= 0x1000;
        if (mansionPressed.contains("dodge")) buttons |= 0x2000;
        if (mansionPressed.contains("reload")) buttons |= 0x4000;
        if (mansionPressed.contains("swap")) buttons |= 0x8000;
        int lt = mansionPressed.contains("aim")
                || mansionPressed.contains("combo") ? 255 : 0;
        int rt = mansionPressed.contains("fire")
                || mansionPressed.contains("knife")
                || mansionPressed.contains("combo") ? 255 : 0;
        try {
            nativeTouchState(buttons, lt, rt,
                    axis(mansionStickX), axis(-mansionStickY), 0, 0);
        } catch (Throwable ignored) {
        }
    }

    private static int axis(float v) {
        float c = Math.max(-1f, Math.min(1f, v));
        return Math.round(c * 32767f);
    }

    private void releaseMansionInput() {
        mansionPressed.clear();
        mansionStickX = 0f;
        mansionStickY = 0f;
        try {
            nativeTouchState(0, 0, 0, 0, 0, 0, 0);
        } catch (Throwable ignored) {
        }
    }

    // 1.1: tela de progresso da pre-compilacao de shaders. Observa os
    // contadores nativos; nunca segura o jogo. Some no fim, no primeiro
    // frame apresentado, ou por timeout.
    // vc7: tela de carregamento Mansion (zip v2 do GPT) no lugar da
    // nativa; contadores nativos reais, etapa por etapa:
    // nativo 1 arquivos -> 0, 2 shaders -> 1, 3 pipelines -> 2.
    // vc21: inventory, never a boot dependency. Counts physical records,
    // including distinct copies in separate packages. Do not read payloads.
    private static final class Vc21Index implements Runnable {
        final java.io.File root;
        volatile boolean stop, counted;
        volatile long fx, tex, fxTotal, texTotal;
        int skipped;
        final java.util.ArrayList<java.io.File> arcs = new java.util.ArrayList<>();
        Vc21Index(String dir) { root = new java.io.File(dir, "nativeXenon"); }
        void walk(java.io.File dir, int depth) {
            if (stop || depth < 0) return;
            java.io.File[] files = dir.listFiles();
            if (files == null) { skipped++; return; }
            for (java.io.File file : files) {
                if (stop) return;
                if (file.isDirectory()) { walk(file, depth-1); continue; }
                String name = file.getName().toLowerCase(java.util.Locale.ROOT);
                if (name.endsWith(".arc")) arcs.add(file);
                else if (name.endsWith(".tex")) { texTotal++; if (file.length()>0) tex++; }
                else if (name.endsWith(".efl") || name.endsWith(".efx")) {
                    fxTotal++; if (file.length()>0) fx++;
                }
            }
        }
        void scan(java.io.File f, boolean verify) {
            try (java.io.DataInputStream in = new java.io.DataInputStream(
                    new java.io.BufferedInputStream(new java.io.FileInputStream(f)))) {
                if (in.readInt()!=0x00435241 || in.readUnsignedShort()!=17) {
                    if (!verify) skipped++;
                    return;
                }
                int count = in.readUnsignedShort();
                long end = 8L + 80L*count, bytes = f.length();
                if (end>bytes) { if (!verify) skipped++; return; }
                byte[] name = new byte[64];
                for (int i=0; i<count && !stop; i++) {
                    in.readFully(name);
                    int type = in.readInt();
                    long len = in.readInt() & 0xffffffffL;
                    in.readInt();
                    long offset = in.readInt() & 0xffffffffL;
                    // MT class tags (~CRC32 of class name, low 31 bits).
                    boolean isTex = type==0x241f5deb; // rTexture
                    boolean isFx = type==0x196ad4e4 || type==0x6d5ae854 || type==0x276de8b7;
                    if (!verify) {
                        if (isTex) texTotal++;
                        if (isFx) fxTotal++;
                    } else if (len>0 && offset>=end && offset+len<=bytes) {
                        if (isTex) tex++;
                        if (isFx) fx++;
                    }
                }
            } catch (java.io.IOException e) { skipped++; }
        }
        public void run() {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                walk(root, 12);
                for (java.io.File f : arcs) { if (stop) return; scan(f,false); }
                counted=true;
                for (java.io.File f : arcs) { if (stop) return; scan(f,true); }
                if (!stop) Diag.log("vc21: index fx="+fx+"/"+fxTotal+" tex="+tex+"/"+texTotal+" skipped="+skipped);
            } catch (RuntimeException e) { Diag.logThrowable("vc21 index",e); }
        }
    }
    private Vc21Index vc21Index;
    private long vc21Base = -1;
    private long vc21Last = -1;
    private int vc21Advances;
    private void vc21Close() {
        if (vc21Index != null) vc21Index.stop=true;
        if (mansionHud != null) mansionHud.hideLoading();
    }
    private boolean precompileDone;
    private void installPrecompileScreen() {
        if (mansionHud != null) mansionHud.shaderProgress(0, 0, 0);
        overlayHandler.post(this::updatePrecompile);
    }
    private long vc21Shaders, vc21Total=-1;
    private void updatePrecompile() {
        if (precompileDone || isDestroyed()) return;
        try {
            long[] s=nativePrecompileStats();
            long state=s!=null && s.length>=3?s[2]:0;
            int stage=s!=null && s.length>=7?(int)s[3]:0;
            long done=stage>0?s[4]:0, total=stage>0?s[5]:0, extra=stage>0?s[6]:0;
            long frames=nativePresentCount();
            if (frames>=0) {
                if (vc21Base<0 || frames<vc21Last) { vc21Base=frames; vc21Advances=0; }
                else if (frames>vc21Last) vc21Advances++;
                vc21Last=frames;
            }
            if (stage==2) {
                vc21Shaders=Math.max(vc21Shaders,Math.min(done,total));
                vc21Total=total;
            }
            boolean terminal=stage>=4 || state==2;
            boolean playing=vc21Base>=0 && frames-vc21Base>=4 && vc21Advances>=2
                    && (stage==0 || (stage>=2 && total>0 && done>=total));
            boolean joined=terminal || playing;
            Vc21Index idx=vc21Index;
            boolean counted=idx!=null && idx.counted;
            if (mansionHud!=null) {
                int page=joined?3:stage<2?0:stage==2?1:2;
                long p=stage>=4?done:stage==3?Math.min(total,Math.max(done,extra)):0;
                long shaderDone=stage>=3 && vc21Total>=0?vc21Total:vc21Shaders;
                String args=page+","+shaderDone+","+vc21Total+","+p+","+(stage>=3?total:-1)
                        +","+(counted?idx.fx:0)+","+(counted?idx.fxTotal:-1)
                        +","+(counted?idx.tex:0)+","+(counted?idx.texTotal:-1)
                        +","+(stage==4?extra:0);
                mansionHud.evaluateJavascript("window.vc21Progress&&window.vc21Progress("+args+")",null);
            }
            if (joined) {
                precompileDone=true;
                Diag.log("vc21: close="+(terminal?"joined":"frames")+" stage="+stage+" frames="+frames);
                overlayHandler.postDelayed(this::vc21Close,terminal?220:0);
                overlayHandler.postDelayed(this::vc21Close,850);
                return;
            }
            overlayHandler.postDelayed(this::updatePrecompile,80);
        } catch (Throwable error) {
            Diag.logThrowable("vc21 precompile",error);
            precompileDone=true;
            vc21Close();
        }
    }

    @Override
    protected void onPause() {
        try {
            if (!integrityBlocked && Integrity.ok(this)) {
                releaseMansionInput();
                if (mansionHud != null) {
                    mansionHud.onPause();
                }
            }
        } finally {
            super.onPause();
        }
    }

    /**
     * vc5: telemetria real pro contador do HUD Mansion: FPS dos
     * frames apresentados pelo presenter nativo, ms medio real e
     * temperatura da bateria, 4x/s (janela movel de ~1 s pro FPS
     * nao pular). Log termico/ADPF seguem como antes.
     */
    private void installTelemetry() {
        overlayHandler.postDelayed(this::updateTelemetry, 250);
        // Alfa6: main thread stack dump once (diagnostico).
        overlayHandler.postDelayed(() -> {
            try {
                StringBuilder sb = new StringBuilder("main thread stack:");
                for (StackTraceElement el :
                        android.os.Looper.getMainLooper().getThread()
                                .getStackTrace()) {
                    sb.append("\n  at ").append(el);
                }
                Diag.log(sb.toString());
            } catch (Throwable ignored) {
            }
        }, 45000);
    }

    private void updateTelemetry() {
        try {
            long now = SystemClock.elapsedRealtime();
            long count = -1;
            try {
                count = nativePresentCount();
            } catch (Throwable ignored) {
            }
            long sumNs = -1;
            long histTotal = -1;
            try {
                long[] stats = nativeFrameStats();
                if (stats != null && stats.length >= 4) {
                    sumNs = stats[2];
                    histTotal = stats[3];
                }
            } catch (Throwable ignored) {
            }
            float fps = Float.NaN;
            float ms = Float.NaN;
            if (count >= 0) {
                statSamples.addLast(new long[]{now, count, sumNs, histTotal});
                while (statSamples.size() > 2
                        && now - statSamples.peekFirst()[0] > 1100) {
                    statSamples.pollFirst();
                }
                long[] first = statSamples.peekFirst();
                if (first != null && now > first[0] + 400) {
                    fps = (count - first[1]) * 1000f / (now - first[0]);
                    if (histTotal > first[3] && first[3] >= 0
                            && sumNs >= first[2] && first[2] >= 0) {
                        ms = (float) ((sumNs - first[2]) / 1.0e6
                                / (histTotal - first[3]));
                    } else if (fps > 0) {
                        ms = 1000f / fps;
                    }
                }
            }

            String battery = "--";
            float tempC = Float.NaN;
            Intent batt = registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batt != null) {
                int temp = batt.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                int level = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (temp >= 0) {
                    tempC = temp / 10f;
                    battery = String.format(java.util.Locale.US, "%.1f°C", tempC);
                }
                if (level >= 0 && scale > 0) {
                    battery += " " + (level * 100 / scale) + "%";
                }
            }

            if (mansionHud != null && Float.isFinite(fps)
                    && getSharedPreferences("rehd_options", MODE_PRIVATE)
                            .getInt("fps_counter", 1) != 0) {
                mansionHud.stats(fps, ms, tempC);
            }

            String thermal = "--";
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                thermal = thermalLabel(pm.getCurrentThermalStatus());
            }
            updatePerformanceHint(count);
            if (now - lastThermalLogMs > 10000) {
                lastThermalLogMs = now;
                String driverEff = "?";
                try {
                    driverEff = nativeDriverEffective();
                } catch (Throwable ignored) {
                }
                int eco = getSharedPreferences("rehd_options", MODE_PRIVATE)
                        .getInt("eco_mode", 0);
                float headroom = -1f;
                try {
                    if (pm != null && android.os.Build.VERSION.SDK_INT >= 30) {
                        headroom = pm.getThermalHeadroom(0);
                    }
                } catch (Throwable ignored) {
                }
                long battUa = Long.MIN_VALUE;
                try {
                    BatteryManager bm = (BatteryManager)
                            getSystemService(BATTERY_SERVICE);
                    if (bm != null) {
                        battUa = bm.getIntProperty(
                                BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    }
                } catch (Throwable ignored) {
                }
                Diag.log("thermal status=" + thermal + " headroom0=" + headroom
                        + " batt=" + battery + " batt_ua=" + battUa
                        + " fps=" + fps + " ms=" + ms
                        + " gpu_clock=" + readSysfsFirst(new String[]{
                                "/sys/kernel/gpu/gpu_clock",
                                "/sys/class/misc/mali0/device/clock",
                                "/sys/devices/platform/17000000.mali/devfreq/17000000.mali/cur_freq"})
                        + " gpu_busy=" + readSysfsFirst(new String[]{
                                "/sys/kernel/gpu/gpu_busy",
                                "/sys/class/misc/mali0/device/utilization",
                                "/sys/devices/platform/17000000.mali/devfreq/17000000.mali/load"})
                        + " eco=" + eco
                        + " adpf=" + adpfState
                        + " driver=" + driverEff);
            }
        } catch (Throwable error) {
            Diag.logThrowable("telemetry", error);
        }
        overlayHandler.postDelayed(this::updateTelemetry, 250);
    }

    private static String readSysfsFirst(String[] paths) {  // beta4
        for (String path : paths) {
            try {
                byte[] data = java.nio.file.Files.readAllBytes(
                        java.nio.file.Paths.get(path));
                String value = new String(data,
                        java.nio.charset.StandardCharsets.UTF_8).trim();
                if (!value.isEmpty()) return value;
            } catch (Throwable ignored) {
            }
        }
        return "na";
    }

    private static String thermalLabel(int status) {
        switch (status) {
            case PowerManager.THERMAL_STATUS_NONE: return "ok";
            case PowerManager.THERMAL_STATUS_LIGHT: return MainActivity.t("leve", "light", "ligero");
            case PowerManager.THERMAL_STATUS_MODERATE: return MainActivity.t("moderado", "moderate", "moderado");
            case PowerManager.THERMAL_STATUS_SEVERE: return MainActivity.t("severo", "severe", "severo");
            case PowerManager.THERMAL_STATUS_CRITICAL: return MainActivity.t("crítico", "critical", "crítico");
            case PowerManager.THERMAL_STATUS_EMERGENCY: return MainActivity.t("emergência", "emergency", "emergencia");
            case PowerManager.THERMAL_STATUS_SHUTDOWN: return MainActivity.t("desligando", "shutting down", "apagando");
            default: return String.valueOf(status);
        }
    }


    // ---- ADPF Performance Hint (Zandatsu) ----
    // Tell the Android governor the hot threads owe a frame every
    // 1/fps_cap (33.3 ms at the default 30 fps, the original 360
    // target), and report the real per-frame duration from the
    // present counter. Without it the governor boosts burst-then-
    // throttle: clocks sag mid-gameplay and the phone cooks. Threads
    // are re-picked by CPU time every ~5 s (top 8 from
    // /proc/self/task). Reflection only: API 31+, minSdk is 29.
    private Object hintSession;
    private String adpfState = "?";  // beta3
    private long lastThermalLogMs;  // beta3
    private long lastHintReportMs;
    private long lastHintPresent = -1;
    private long lastHintCpuTicks = -1;  // beta1: CPU-time ADPF
    private long hintActualEmaNs = -1;  // raid0152: smoothed ADPF report
    private long lastHintPickMs;
    private int[] lastHintTids;
    private final java.util.Map<Integer, Long> lastThreadTicks =
            new java.util.HashMap<>();

    private void setAdpfState(String state) {  // beta3
        if (!state.equals(adpfState)) {
            adpfState = state;
            Diag.log("ADPF state=" + state);
        }
    }

    private void updatePerformanceHint(long presentCount) {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            setAdpfState("sdk<31");
            return;
        }
        try {
            if (getSharedPreferences("rehd_options", MODE_PRIVATE)
                    .getInt("adpf", 1) == 0) {
                setAdpfState("off");
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (hintSession == null || now - lastHintPickMs > 15000) {
                lastHintPickMs = now;
                int[] tids = pickHotThreads();
                if (tids.length == 0) {
                    setAdpfState("no_tids");
                    return;
                }
                // Alfa6: same thread set -> keep the session (the
                // 5 s close+create churn fed the governor noise).
                if (hintSession != null
                        && java.util.Arrays.equals(tids, lastHintTids)) {
                    return;
                }
                lastHintTids = tids;
                Object manager = getSystemService("performance_hint");
                if (manager == null) {
                    setAdpfState("manager_null");
                    return;
                }
                int fpsCap = getSharedPreferences("rehd_options",
                        MODE_PRIVATE).getInt("fps_cap", 30);
                long targetNs = fpsCap > 0
                        ? 1_000_000_000L / fpsCap : 16_666_667L;
                Object session = manager.getClass()
                        .getMethod("createHintSession", int[].class, long.class)
                        .invoke(manager, tids, targetNs);
                if (session == null) {
                    setAdpfState("session_null");
                    return;
                }
                if (hintSession != null) {
                    try {
                        hintSession.getClass().getMethod("close")
                                .invoke(hintSession);
                    } catch (Throwable ignored) {
                    }
                }
                hintSession = session;
                lastHintReportMs = now;
                lastHintPresent = presentCount;
                lastHintCpuTicks = hintCpuTicks();
                setAdpfState("ok threads=" + tids.length
                        + " targetNs=" + targetNs);
                return;
            }
            if (presentCount > lastHintPresent && lastHintPresent >= 0
                    && now > lastHintReportMs) {
                long frames = presentCount - lastHintPresent;
                // Beta1: report CPU work of the hinted threads, not
                // wall period (wall == target when capped, which
                // told the governor nothing). Ticks are USER_HZ=100
                // on Android: 1 tick = 10 ms of CPU.
                long cpuTicks = hintCpuTicks();
                long actualNs;
                if (cpuTicks >= 0 && lastHintCpuTicks >= 0
                        && cpuTicks > lastHintCpuTicks) {
                    actualNs = (cpuTicks - lastHintCpuTicks)
                            * 10_000_000L / frames;
                } else {
                    actualNs = (now - lastHintReportMs)
                            * 1_000_000L / frames;
                }
                lastHintCpuTicks = cpuTicks;
                // Clamp to a sane frame budget window.
                actualNs = Math.max(1_000_000L,
                        Math.min(actualNs, 100_000_000L));
                // raid0152: EMA-smooth the report. Raw per-tick
                // CPU/frames swung with pipeline-thread bursts and
                // fed governor oscillation (gpu_clock 252<->1095
                // MHz in the Raid log); same mean, less noise.
                hintActualEmaNs = hintActualEmaNs < 0 ? actualNs
                        : (hintActualEmaNs * 3 + actualNs) / 4;
                actualNs = hintActualEmaNs;
                hintSession.getClass()
                        .getMethod("reportActualWorkDuration", long.class)
                        .invoke(hintSession, actualNs);
                lastHintReportMs = now;
                lastHintPresent = presentCount;
            }
        } catch (Throwable error) {
            setAdpfState("error " + error);
            Diag.logThrowable("adpf", error);
            hintSession = null;
        }
    }

    // Sum of utime+stime ticks of the hinted threads, or -1.
    private long hintCpuTicks() {
        if (lastHintTids == null) {
            return -1;
        }
        long sum = 0;
        boolean any = false;
        for (int tid : lastHintTids) {
            try {
                String stat = new String(java.nio.file.Files.readAllBytes(
                        new java.io.File("/proc/self/task/" + tid + "/stat")
                                .toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                int close = stat.lastIndexOf(')');
                if (close < 0) {
                    continue;
                }
                String[] fields = stat.substring(close + 2).split(" ");
                sum += Long.parseLong(fields[11])
                        + Long.parseLong(fields[12]);
                any = true;
            } catch (Throwable ignored) {
                // Thread exited; skip it.
            }
        }
        return any ? sum : -1;
    }

    private int[] pickHotThreads() {
        java.util.Map<Integer, Long> nowTicks = new java.util.HashMap<>();
        java.io.File[] tasks = new java.io.File("/proc/self/task").listFiles();
        if (tasks == null) {
            return new int[0];
        }
        for (java.io.File task : tasks) {
            try {
                int tid = Integer.parseInt(task.getName());
                String stat = new String(java.nio.file.Files.readAllBytes(
                        new java.io.File(task, "stat").toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                int close = stat.lastIndexOf(')');
                if (close < 0) {
                    continue;
                }
                String[] fields = stat.substring(close + 2).split(" ");
                // fields[0]=state(field3); utime=field14 -> [11], stime -> [12]
                long ticks = Long.parseLong(fields[11])
                        + Long.parseLong(fields[12]);
                // Alfa6: never hint the spinners. The main thread
                // (99% in alfa5), audio and pipeline-creation
                // threads were getting clock boosts for burning.
                String comm = stat.substring(
                        stat.indexOf('(') + 1, close);
                if (tid == android.os.Process.myPid()
                        || comm.contains("Audio")
                        || comm.contains("Vulkan Pipeline")
                        || comm.contains("SDLThread")
                        || comm.contains("GPU VSync")) {
                    continue;
                }
                nowTicks.put(tid, ticks);
            } catch (Throwable ignored) {
                // Thread exited mid-scan.
            }
        }
        java.util.List<int[]> ranked = new java.util.ArrayList<>();
        for (java.util.Map.Entry<Integer, Long> e : nowTicks.entrySet()) {
            Long prev = lastThreadTicks.get(e.getKey());
            long delta = prev == null ? e.getValue() : e.getValue() - prev;
            if (delta > 0) {
                ranked.add(new int[]{e.getKey(), (int) Math.min(delta, 1_000_000)});
            }
        }
        lastThreadTicks.clear();
        lastThreadTicks.putAll(nowTicks);
        ranked.sort((a, b) -> Integer.compare(b[1], a[1]));
        int n = Math.min(8, ranked.size());
        int[] tids = new int[n];
        for (int i = 0; i < n; i++) {
            tids[i] = ranked.get(i)[0];
        }
        return tids;
    }

    @Override
    protected void onDestroy() {
        try {
        if (!integrityBlocked && Integrity.ok(this)) {
        if (vc21Index != null) vc21Index.stop=true;
        overlayHandler.removeCallbacksAndMessages(null);
        releaseMansionInput();
        if (mansionHud != null) {
            mansionHud.destroy();
            mansionHud = null;
        }
        if (hintSession != null) {
            try {
                hintSession.getClass().getMethod("close").invoke(hintSession);
            } catch (Throwable ignored) {
            }
            hintSession = null;
        }
        }
        } finally {
            super.onDestroy();
        }
    }

    /** Called from native code to open a content:// URI. */
    public static ParcelFileDescriptor openContentFd(String uri, String mode) {
        try {
            return getContext().getContentResolver()
                    .openFileDescriptor(Uri.parse(uri), mode == null ? "r" : mode);
        } catch (Throwable error) {
            Diag.logThrowable("openContentFd " + uri, error);
            return null;
        }
    }

    private void showError(Throwable error) {
        TextView text = new TextView(this);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(14);
        text.setText(MainActivity.t("Falha ao iniciar o jogo:\n",
                "Failed to start the game:\n",
                "Fallo al iniciar el juego:\n") + error
                + MainActivity.t("\n\nVeja ", "\n\nSee ",
                        "\n\nMira ")
                + MainActivity.GAME_DIR + "/rehd-log.txt");
        text.setPadding(48, 48, 48, 48);
        setContentView(text);
    }

    @Override
    protected String[] getLibraries() {
        return new String[] {"rexruntime", "main"};
    }

    @Override
    protected String getMainSharedObject() {
        return getApplicationInfo().nativeLibraryDir + "/libmain.so";
    }

    @Override
    protected String getMainFunction() {
        return "SDL_main";
    }

    private static native void nativeSetPaths(String gameDir);

    private static native void nativeTouchEnabled(int enabled);

    private static native void nativeTouchState(int buttons, int lt, int rt,
            int lx, int ly, int rx, int ry);

    private static native long nativePresentCount();

    /** {present, generated, frame_sum_ns, frame_hist_total} for the ms counter. */
    private static native long[] nativeFrameStats();

    /** Beta2: driver efetivo (custom:..., system, fallback). */
    private static native String nativeDriverEffective();
    private static native long[] nativePrecompileStats();
}
