package com.netherfiles.rehd;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Widgets premium do launcher (beta9, agente C -- so apresentacao).
 *
 * Drop-in: copiar este arquivo pra
 * repo/android/app/src/main/java/com/netherfiles/rehd/ e trocar as
 * pecas equivalentes do MainActivity (ver INTEGRATION-C.md). Nenhum
 * widget aqui conhece opcao, default ou valor do jogo: quem chama
 * continua dono dos rotulos, dos indices e de salvar -- igual hoje,
 * onde o Spinner oculto e a fonte da verdade e a pilula so desenha.
 *
 * So android.* padrao, sem dependencia nova. minSdk do projeto e 29,
 * entao ValueAnimator/letterSpacing/elevation estao liberados.
 *
 * Paleta: a mesma do MainActivity (vermelho-sangue sobre preto
 * avermelhado), repetida aqui porque la ela e private. Se um dia a
 * paleta mudar la, mudar aqui tambem -- sao os mesmos hex.
 */
public final class PremiumWidgets {

    // ---- Paleta (espelho exato do MainActivity) ----
    public static final int BG_DEEP = 0xFF12030A;       // near-black red
    public static final int BG_PANEL = 0xCC16060C;      // translucent glass
    public static final int BLOOD_TRIM = 0xFFFF4D5E;    // NEON_CYAN de la
    public static final int REHD_RED = 0xFFC4122E;
    public static final int REHD_RED_DARK = 0xFF7F1D1D;
    public static final int REHD_RED_BRIGHT = 0xFFFF3B4E;
    public static final int TEXT_MAIN = 0xFFFFF5F5;
    public static final int TEXT_DIM = 0xFFFFE9EC;
    /** Cores dos tres medidores da tela Jogo, na ordem de la. */
    public static final int GAUGE_RES = 0xFFFF4D5E;
    public static final int GAUGE_FPS = 0xFFFF8A5E;
    public static final int GAUGE_VRS = 0xFFFFC24D;

    private PremiumWidgets() {
    }

    // ================================================================
    // Utilidades de desenho compartilhadas
    // ================================================================

    /** Mesmo arredondamento do dp() do MainActivity. */
    public static int dp(Context context, int value) {
        return Math.round(value
                * context.getResources().getDisplayMetrics().density);
    }

    /** Mesmo roundedStroke() do MainActivity (raio ja em px). */
    public static GradientDrawable roundedStroke(Context context,
            int fill, int stroke, int radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    /** Gradiente horizontal vermelho-sangue (o do botao Jogar). */
    public static GradientDrawable bloodGradient(Context context,
            int radiusPx, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFC4122E, 0xFFA30E26, 0xFF8F0E24,
                        0xFF7A0C1D});
        drawable.setCornerRadius(radiusPx);
        if (strokeColor != 0) {
            drawable.setStroke(dp(context, 1), strokeColor);
        }
        return drawable;
    }

    /**
     * Fundo com estados de verdade (pressed / disabled / normal).
     * Hoje nenhum botao do launcher tem isso: apertar nao muda nada
     * na tela e desabilitar so escurece o texto por conta do tema.
     * Aqui: pressed clareia e acende a borda, disabled apaga pra um
     * vidro fosco sem brilho. O estado focado (controle/teclado)
     * ganha a mesma borda acesa do pressed, sem clarear o fundo.
     */
    public static StateListDrawable statefulBackground(Context context,
            int fill, int stroke, int radiusPx) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},
                roundedStroke(context, 0x332A0A12, 0x44FF4D5E, radiusPx));
        states.addState(new int[]{android.R.attr.state_pressed},
                roundedStroke(context, lighten(fill), Color.WHITE, radiusPx));
        states.addState(new int[]{android.R.attr.state_focused},
                roundedStroke(context, fill, 0xFFFFC9CE, radiusPx));
        states.addState(new int[]{},
                roundedStroke(context, fill, stroke, radiusPx));
        return states;
    }

    /** Versao "acesa" de uma cor de fundo pro estado pressed. */
    private static int lighten(int color) {
        int a = Color.alpha(color);
        int r = Math.min(255, Color.red(color) + 46);
        int g = Math.min(255, Color.green(color) + 30);
        int b = Math.min(255, Color.blue(color) + 34);
        return Color.argb(Math.max(a, 0xCC), r, g, b);
    }

    /** Texto que apaga junto quando a view desabilita. */
    public static ColorStateList statefulTextColor(int normal) {
        return new ColorStateList(
                new int[][]{
                        new int[]{-android.R.attr.state_enabled},
                        new int[]{}},
                new int[]{0x88E8B9BE, normal});
    }

    /**
     * Micro-feedback de toque: encolhe 3% enquanto o dedo esta em
     * cima e volta ao soltar. Nao consome o evento (retorna false),
     * entao o OnClickListener existente continua disparando igual.
     * Nao usar em view que ja tenha OnTouchListener proprio.
     */
    public static void applyPressFeedback(final View view) {
        view.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.97f).scaleY(0.97f)
                            .setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(140).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /**
     * Veste um Button existente com o visual premium sem tocar em
     * texto, tamanho, padding nem listener. primary=true e o botao
     * Jogar (gradiente + elevacao); primary=false e o secundario de
     * vidro (eco, recomendadas, permissoes...). Os dois ganham
     * pressed/disabled de verdade e o encolhimento de toque.
     */
    public static void styleButton(Button button, boolean primary) {
        Context context = button.getContext();
        int radius = dp(context, 8);
        if (primary) {
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{-android.R.attr.state_enabled},
                    roundedStroke(context, 0x553A0A12, 0x44FF4D5E, radius));
            GradientDrawable pressed = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFFD31027, 0xFFB20A2C, 0xFF7A0C1D});
            pressed.setCornerRadius(radius);
            pressed.setStroke(dp(context, 1), Color.WHITE);
            states.addState(new int[]{android.R.attr.state_pressed}, pressed);
            states.addState(new int[]{},
                    bloodGradient(context, radius, 0xFFFFC9CE));
            button.setBackground(states);
            button.setElevation(dp(context, 8));
        } else {
            button.setBackground(statefulBackground(context,
                    0x553A0A12, 0xAAFF4D5E, radius));
        }
        button.setTextColor(statefulTextColor(Color.WHITE));
        applyPressFeedback(button);
    }

    // ================================================================
    // Badge "Recomendado" e chips de versao/status
    // ================================================================

    /**
     * Badge do cabecalho do card, no lugar do texto puro
     * "Recomendado: 720p" de hoje: pilula com gradiente sangue,
     * estrela e o valor em destaque. O valor continua sendo a
     * string que o card ja recebia -- nada muda de significado.
     * Valor longo (ex.: o do card de driver, "RADV no Xclipse / MaliSX2 no Mali") cabe numa linha so em paisagem; se um dia
     * apertar, o badge encolhe a fonte em vez de quebrar o card.
     */
    public static TextView recommendedBadge(Context context, String value) {
        TextView badge = new TextView(context);
        String word = "es".equals(MainActivity.LANG) ? "RECOMENDADO"
                : "en".equals(MainActivity.LANG) ? "RECOMMENDED"
                : "RECOMENDADO";
        badge.setText(value == null || value.isEmpty()
                ? "\u2605 " + word
                : "\u2605 " + word + " \u00b7 " + value);
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(11);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setLetterSpacing(0.04f);
        badge.setSingleLine(true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(context, 12), dp(context, 5),
                dp(context, 12), dp(context, 5));
        badge.setBackground(bloodGradient(context, dp(context, 20),
                0x88FFC9CE));
        badge.setElevation(dp(context, 3));
        badge.setContentDescription(word + ": " + value);
        return badge;
    }

    /** Estado visual de um chip de status (so cor, nao logica). */
    public enum ChipState { OK, WARN, ERROR, NEUTRAL }

    private static int chipDotColor(ChipState state) {
        switch (state) {
            case OK:
                return 0xFF4ADE80;
            case WARN:
                return 0xFFFFC24D;
            case ERROR:
                return 0xFFFF4D5E;
            default:
                return TEXT_DIM;
        }
    }

    /**
     * Chip generico de vidro escuro com ponto colorido: "beta9",
     * "RADV Xclipse", "sistema (fallback)"... Quem chama decide
     * texto e estado; o chip so desenha. Serve pra versao (que hoje
     * so aparece como texto solto no topo e na linha de specs) e pro
     * status do driver (que hoje e um paragrafo de nota).
     */
    public static TextView statusChip(Context context, String text,
            ChipState state) {
        TextView chip = new TextView(context);
        chip.setText(text);
        chip.setTextColor(TEXT_MAIN);
        chip.setTextSize(11);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setLetterSpacing(0.03f);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(context, 10), dp(context, 5),
                dp(context, 12), dp(context, 5));
        chip.setBackground(roundedStroke(context, 0xB316060C,
                0x66FF4D5E, dp(context, 20)));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(chipDotColor(state));
        dot.setSize(dp(context, 8), dp(context, 8));
        chip.setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null);
        chip.setCompoundDrawablePadding(dp(context, 7));
        return chip;
    }

    /**
     * Atualiza texto e cor do ponto de um chip ja criado (ex.: o chip
     * do driver dentro de refreshDriverStatus, que roda varias vezes
     * sem recriar a pagina).
     */
    public static void setChipState(TextView chip, String text,
            ChipState state) {
        if (chip == null) {
            return;
        }
        chip.setText(text);
        android.graphics.drawable.Drawable[] drawables =
                chip.getCompoundDrawables();
        if (drawables[0] instanceof GradientDrawable) {
            ((GradientDrawable) drawables[0].mutate())
                    .setColor(chipDotColor(state));
        }
    }

    /** Chip de versao: statusChip com a versao da build (APP_VERSION). */
    public static TextView versionChip(Context context, String version) {
        TextView chip = statusChip(context, version, ChipState.NEUTRAL);
        chip.setContentDescription("Versao " + version);
        return chip;
    }

    // ================================================================
    // Medidor circular premium (Resolucao / FPS / VRS)
    // ================================================================

    /**
     * Substituto direto do GaugeView interno do MainActivity: mesma
     * pegada minima (92x108dp), mesmo setValue(String, float) com a
     * fracao limitada a [0.05, 1], mesma legenda embaixo. O que muda
     * e so o desenho:
     *   - arco de 270 graus com abertura embaixo (leitura de
     *     velocimetro), gradiente varrido da cor base pra cor clara;
     *   - trilho com marquinhas (ticks) e disco interno de vidro;
     *   - brilho (glow) atras do arco e cabeca com halo + nucleo
     *     branco;
     *   - preenchimento animado: ao trocar o valor (ex.: tocar numa
     *     pilula de resolucao), o arco desliza ate a nova fracao em
     *     vez de pular. A primeira exibicao anima a partir do zero.
     * Desabilitado: arco e texto apagam (alpha), sem sumir.
     */
    public static final class PremiumGaugeView extends View {
        private static final float START_ANGLE = 135f;  // abertura embaixo
        private static final float SWEEP = 270f;

        private final String caption;
        private final int colorStart;
        private final int colorEnd;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcBounds = new RectF();
        private String value = "";
        private float fraction = 0.05f;      // alvo
        private float shownFraction = 0f;    // o que esta desenhado
        private ValueAnimator animator;

        public PremiumGaugeView(Context context, String caption, int color) {
            this(context, caption, color, lighten(color));
        }

        public PremiumGaugeView(Context context, String caption,
                int colorStart, int colorEnd) {
            super(context);
            this.caption = caption;
            this.colorStart = colorStart;
            this.colorEnd = colorEnd;
            // beta9 P0 (auditoria B): sem largura minima de 92dp --
            // tres medidores com peso igual cabem em qualquer card.
            setMinimumWidth(0);
            setMinimumHeight(dp(context, 108));
        }

        /** Igual ao GaugeView atual, mas animando o preenchimento. */
        public void setValue(String v, float f) {
            setValue(v, f, true);
        }

        public void setValue(String v, float f, boolean animate) {
            value = v;
            fraction = Math.max(0.05f, Math.min(1f, f));
            setContentDescription(caption + ": " + v);
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            if (!animate) {
                shownFraction = fraction;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(shownFraction, fraction);
            animator.setDuration(480);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(a -> {
                shownFraction = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            shownFraction = fraction;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Context context = getContext();
            float cx = getWidth() / 2f;
            // beta9 P0: raio escala com a largura disponivel (era fixo
            // 34dp e cortava em card estreito); teto continua 34dp.
            float r = Math.min(dp(context, 34),
                    Math.max(dp(context, 16), getWidth() / 2f - dp(context, 8)));
            float cy = r + dp(context, 8);
            int alpha = isEnabled() ? 255 : 110;
            arcBounds.set(cx - r, cy - r, cx + r, cy + r);

            // Disco interno de vidro (gradiente radial escuro).
            paint.reset();
            paint.setAntiAlias(true);
            paint.setShader(new RadialGradient(cx, cy - dp(context, 8),
                    r, 0x332A0A12, 0xCC12030A, Shader.TileMode.CLAMP));
            paint.setAlpha(alpha);
            canvas.drawCircle(cx, cy, r - dp(context, 5), paint);
            paint.setShader(null);

            // Ticks do trilho: 11 marquinhas ao longo dos 270 graus.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(dp(context, 2));
            paint.setColor(0x55FFFFFF);
            paint.setAlpha(alpha * 0x55 / 255);
            for (int i = 0; i <= 10; i++) {
                double ang = Math.toRadians(START_ANGLE + SWEEP * i / 10f);
                float inner = r - dp(context, 1);
                float outer = r + dp(context, 3);
                canvas.drawLine(
                        cx + inner * (float) Math.cos(ang),
                        cy + inner * (float) Math.sin(ang),
                        cx + outer * (float) Math.cos(ang),
                        cy + outer * (float) Math.sin(ang), paint);
            }

            // Trilho apagado.
            paint.setStrokeWidth(dp(context, 7));
            paint.setColor(0x33FFFFFF);
            paint.setAlpha(alpha * 0x33 / 255);
            canvas.drawArc(arcBounds, START_ANGLE, SWEEP, false, paint);

            float sweep = SWEEP * shownFraction;
            if (sweep > 0.5f) {
                // Glow: mesmo arco, mais grosso e translucido.
                paint.setStrokeWidth(dp(context, 13));
                paint.setColor(colorStart);
                paint.setAlpha(alpha * 0x38 / 255);
                canvas.drawArc(arcBounds, START_ANGLE, sweep, false, paint);

                // Arco principal com gradiente varrido. O SweepGradient
                // comeca as 3h; a matriz gira pra comecar na abertura.
                SweepGradient gradient = new SweepGradient(cx, cy,
                        new int[]{colorStart, colorEnd, colorStart},
                        new float[]{0f, SWEEP / 360f, 1f});
                android.graphics.Matrix matrix = new android.graphics.Matrix();
                matrix.setRotate(START_ANGLE, cx, cy);
                gradient.setLocalMatrix(matrix);
                paint.setShader(gradient);
                paint.setStrokeWidth(dp(context, 7));
                paint.setAlpha(alpha);
                canvas.drawArc(arcBounds, START_ANGLE, sweep, false, paint);
                paint.setShader(null);

                // Cabeca: halo colorido + nucleo branco.
                double head = Math.toRadians(START_ANGLE + sweep);
                float hx = cx + r * (float) Math.cos(head);
                float hy = cy + r * (float) Math.sin(head);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(colorEnd);
                paint.setAlpha(alpha * 0x66 / 255);
                canvas.drawCircle(hx, hy, dp(context, 9), paint);
                paint.setColor(Color.WHITE);
                paint.setAlpha(alpha);
                canvas.drawCircle(hx, hy, dp(context, 5), paint);
            }

            // Valor central + legenda (mesmas posicoes de hoje).
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(Math.min(dp(context, 17), r * 0.55f));
            paint.setColor(Color.WHITE);
            paint.setAlpha(alpha);
            canvas.drawText(value, cx, cy + dp(context, 6), paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(Math.min(dp(context, 12), r * 0.38f));
            paint.setColor(TEXT_DIM);
            paint.setAlpha(alpha);
            canvas.drawText(caption, cx, cy + r + dp(context, 22), paint);
        }
    }

    // ================================================================
    // Seletor em pilula premium (segmentado com indicador deslizante)
    // ================================================================

    /**
     * Substituto do pillSelector() do MainActivity: mesma trilha
     * arredondada rolavel na horizontal, mesmos rotulos curtos que
     * quem chama passa, pilula ativa vermelha com texto branco
     * negrito. O que muda:
     *   - o fundo vermelho e um indicador unico que DESLIZA ate a
     *     pilula tocada (com um leve overshoot), em vez de cada
     *     pilula trocar de fundo na hora;
     *   - pilula inativa tem estado pressed (vidro avermelhado) e o
     *     conjunto inteiro tem estado disabled (apaga e ignora toque);
     *   - a pilula selecionada rola pra dentro da tela se a trilha
     *     estiver transbordando (rotulos longos, ex.: driver);
     *   - marcador opcional de recomendado (pontinho ambar no fim do
     *     rotulo) via setRecommendedIndex -- desligado por padrao,
     *     nao altera o texto do rotulo.
     *
     * Contrato de comportamento (identico ao de hoje): tocar numa
     * pilula -- inclusive na ja selecionada -- chama o listener com
     * o indice tocado. Quem chama faz spinner.setSelection(idx),
     * saveOptions(), refreshGauges() etc., exatamente como no
     * OnClickListener atual. syncFromSpinner() e o equivalente ao
     * refresher que hoje entra em pillRefreshers: le a posicao do
     * Spinner (preset recomendado, botao eco) e desliza ate ela sem
     * disparar o listener (sem salvar de novo).
     */
    public static final class PillSelectorView extends HorizontalScrollView {

        public interface OnSelectListener {
            void onSelect(int index);
        }

        private final FrameLayout track;
        private final View indicator;
        private final LinearLayout row;
        private final List<TextView> pills = new ArrayList<>();
        private final OnSelectListener listener;
        private int selected;
        private int recommendedIndex = -1;
        private ValueAnimator slideAnimator;
        private boolean laidOut;

        public PillSelectorView(Context context, String[] labels,
                int selectedIndex, OnSelectListener listener) {
            super(context);
            this.listener = listener;
            this.selected = clamp(selectedIndex, labels.length);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            // beta9 P0 (auditoria B): fading edge denuncia que a
            // trilha rola, em vez de scroll horizontal invisivel.
            setHorizontalFadingEdgeEnabled(true);
            setFadingEdgeLength(dp(context, 24));

            track = new FrameLayout(context);
            track.setBackground(roundedStroke(context, 0xF2160A10,
                    0x66FF4D5E, dp(context, 22)));
            track.setPadding(dp(context, 4), dp(context, 4),
                    dp(context, 4), dp(context, 4));

            indicator = new View(context);
            indicator.setBackground(bloodGradient(context,
                    dp(context, 18), 0xFFFFC9CE));
            indicator.setElevation(0f);
            track.addView(indicator, new FrameLayout.LayoutParams(0, 0));

            row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setTranslationZ(dp(context, 2));
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                TextView pill = new TextView(context);
                pill.setText(labels[i]);
                pill.setTextSize(14);
                pill.setGravity(Gravity.CENTER);
                pill.setSingleLine(true);
                pill.setPadding(dp(context, 16), dp(context, 8),
                        dp(context, 16), dp(context, 8));
                // Largura estavel: a pilula ativa e negrito e a
                // inativa nao; sem reservar a largura do negrito, a
                // pilula mudaria de tamanho ao selecionar e o
                // indicador deslizante pousaria na largura errada.
                Paint measure = new Paint(pill.getPaint());
                measure.setTypeface(Typeface.DEFAULT_BOLD);
                measure.setTextSize(pill.getTextSize());
                pill.setMinWidth((int) Math.ceil(
                        measure.measureText(labels[i]))
                        + dp(context, 32));
                // Pressed so aparece nas inativas: a ativa fica
                // transparente pra mostrar o indicador deslizante.
                StateListDrawable bg = new StateListDrawable();
                bg.addState(new int[]{android.R.attr.state_pressed},
                        roundedStroke(context, 0x33FF4D5E, 0x00000000,
                                dp(context, 18)));
                bg.addState(new int[]{},
                        roundedStroke(context, 0x00000000, 0x00000000,
                                dp(context, 18)));
                pill.setBackground(bg);
                pill.setOnClickListener(v -> {
                    if (!isEnabled()) {
                        return;
                    }
                    select(idx, true);
                    if (listener != null) {
                        listener.onSelect(idx);
                    }
                });
                pills.add(pill);
                row.addView(pill);
            }
            track.addView(row, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(track, new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            refreshPillText();
            track.addOnLayoutChangeListener((v, l, t, r, b,
                    ol, ot, orr, ob) -> {
                if (!laidOut && r > l) {
                    laidOut = true;
                    placeIndicator(false);
                    // beta9 P0: pilula ativa nasce visivel, mesmo se
                    // for a 2a/3a e a trilha transbordar.
                    post(() -> scrollSelectedIntoView(false));
                }
            });
        }

        private static int clamp(int idx, int count) {
            if (count <= 0) {
                return 0;
            }
            return Math.max(0, Math.min(count - 1, idx));
        }

        public int getSelectedIndex() {
            return selected;
        }

        /** Desliza ate o indice sem disparar o listener. */
        public void setSelectedIndex(int index, boolean animate) {
            select(clamp(index, pills.size()), animate);
        }

        /**
         * Equivalente ao refresher atual de pillRefreshers: o Spinner
         * continua sendo a fonte da verdade (preset, eco, restauracao
         * de prefs) e o seletor so acompanha visualmente.
         */
        public void syncFromSpinner(Spinner spinner) {
            if (spinner != null) {
                setSelectedIndex(spinner.getSelectedItemPosition(), true);
            }
        }

        /** Pontinho ambar de "recomendado" numa pilula (-1 = nenhum). */
        public void setRecommendedIndex(int index) {
            recommendedIndex = index;
            Context context = getContext();
            for (int i = 0; i < pills.size(); i++) {
                TextView pill = pills.get(i);
                if (i == recommendedIndex) {
                    GradientDrawable dot = new GradientDrawable();
                    dot.setShape(GradientDrawable.OVAL);
                    dot.setColor(GAUGE_VRS);
                    dot.setSize(dp(context, 7), dp(context, 7));
                    pill.setCompoundDrawablesWithIntrinsicBounds(
                            null, null, dot, null);
                    pill.setCompoundDrawablePadding(dp(context, 6));
                } else {
                    pill.setCompoundDrawablesWithIntrinsicBounds(
                            null, null, null, null);
                }
            }
            // O pontinho muda a largura da pilula: reposiciona o
            // indicador depois do novo layout.
            if (laidOut) {
                track.post(() -> placeIndicator(false));
            }
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.45f);
            for (TextView pill : pills) {
                pill.setEnabled(enabled);
            }
            refreshPillText();
        }

        private void select(int index, boolean animate) {
            selected = index;
            refreshPillText();
            placeIndicator(animate && laidOut);
            scrollSelectedIntoView(animate);
        }

        private void refreshPillText() {
            for (int i = 0; i < pills.size(); i++) {
                boolean active = i == selected;
                pills.get(i).setTextColor(active ? Color.WHITE : TEXT_DIM);
                pills.get(i).setTypeface(active
                        ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                pills.get(i).setShadowLayer(active ? dp(getContext(), 2) : 0f,
                        0f, dp(getContext(), 1), 0x99000000);
            }
        }

        /** Move/redimensiona o indicador ate a pilula selecionada. */
        private void placeIndicator(final boolean animate) {
            if (pills.isEmpty()) {
                return;
            }
            final TextView target = pills.get(selected);
            if (target.getWidth() == 0) {
                target.post(() -> placeIndicator(animate));
                return;
            }
            final float toX = target.getLeft();
            final int toW = target.getWidth();
            final int toH = target.getHeight();
            if (slideAnimator != null) {
                slideAnimator.cancel();
                slideAnimator = null;
            }
            if (!animate) {
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) indicator.getLayoutParams();
                lp.width = toW;
                lp.height = toH;
                indicator.setLayoutParams(lp);
                indicator.setTranslationX(toX);
                indicator.setTranslationY(target.getTop());
                return;
            }
            final float fromX = indicator.getTranslationX();
            final int fromW = indicator.getWidth();
            slideAnimator = ValueAnimator.ofFloat(0f, 1f);
            slideAnimator.setDuration(260);
            slideAnimator.setInterpolator(new OvershootInterpolator(0.55f));
            slideAnimator.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) indicator.getLayoutParams();
                lp.width = Math.round(fromW + (toW - fromW) * t);
                lp.height = toH;
                indicator.setLayoutParams(lp);
                indicator.setTranslationX(fromX + (toX - fromX) * t);
                indicator.setTranslationY(target.getTop());
            });
            slideAnimator.start();
        }

        /** Se a trilha transborda, centraliza a pilula selecionada. */
        private void scrollSelectedIntoView(boolean animate) {
            if (pills.isEmpty() || getWidth() == 0) {
                return;
            }
            TextView target = pills.get(selected);
            int center = track.getPaddingLeft() + target.getLeft()
                    + target.getWidth() / 2;
            int x = Math.max(0, center - getWidth() / 2);
            if (animate) {
                smoothScrollTo(x, 0);
            } else {
                scrollTo(x, 0);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (slideAnimator != null) {
                slideAnimator.cancel();
                slideAnimator = null;
            }
            super.onDetachedFromWindow();
        }
    }
}
