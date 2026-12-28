package com.netherfiles.rehd;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.TextView;

/**
 * PremiumTheme — camada visual premium do launcher (beta9, agente A).
 *
 * Só apresentação: tokens de cor, drawables e animações. Nenhum método
 * aqui lê/escreve opção, SharedPreferences, arquivo ou estado do jogo;
 * trocar qualquer helper pelo equivalente atual do MainActivity não
 * muda comportamento, defaults nem o rehd-options.txt.
 *
 * Identidade: vermelho-sangue sobre preto-vinho, vidro escuro
 * translúcido sobre a arte Claire/Moira, filete claro no topo dos
 * cards (luz rasante), glow vermelho contido nos elementos ativos.
 * Referência de acabamento: launcher do PES recomp aprovado pelo
 * professor (abas inclinadas, cards de vidro, botão de ação grande).
 *
 * Sem dependência nova: só android.graphics / android.view /
 * android.animation (minSdk 29 do projeto cobre tudo que é usado).
 * Todos os drawables são criados na hora e descartáveis; nada aqui
 * aloca em loop nem roda durante o jogo — o launcher sai de cena
 * quando o GameActivity abre.
 */
public final class PremiumTheme {

    private PremiumTheme() {
    }

    // ------------------------------------------------------------------
    // Tokens de cor
    // ------------------------------------------------------------------
    // Base: preto-vinho profundo. A arte já é escura e vermelha; o
    // fundo nunca compete com ela, só aprofunda as bordas.
    public static final int BG_DEEP = 0xFF0D0207;        // fundo da janela
    public static final int BG_ABYSS = 0xFF060104;       // vinheta, extremos
    public static final int BG_WINE = 0xFF3A0A18;        // topo do gradiente base

    // Vidro dos cards: translúcido pra arte respirar atrás, mas com
    // alfa alto o bastante pra texto 11sp continuar legível.
    public static final int CARD_GLASS_TOP = 0xF2241016;    // luz rasante
    public static final int CARD_GLASS_BOTTOM = 0xF212060B; // corpo do card
    public static final int CARD_GLASS_SOLID = 0xFA16070C;  // card sem arte atrás
    public static final int CARD_STROKE = 0xA6FF5A6A;       // borda sutil (35%)
    public static final int CARD_STROKE_ACTIVE = 0xB3FF4D5E;// borda ativa (70%)
    public static final int CARD_HAIRLINE = 0x33FFFFFF;     // filete de luz no topo

    // Vermelho-sangue: escala do acento, do brilho ao fundo do botão.
    public static final int BLOOD_BRIGHT = 0xFFFF3B4E;   // topo do gradiente JOGAR
    public static final int BLOOD = 0xFFC4122E;          // acento principal
    public static final int BLOOD_DEEP = 0xFF7A0C1D;     // meio-baixo do gradiente
    public static final int BLOOD_DARK = 0xFF4A0611;     // base do gradiente
    public static final int BLOOD_GLOW = 0x66E11D2E;     // halo (40%)
    public static final int BLOOD_TRIM = 0xFFFF4D5E;     // filetes/ícones ativos
    public static final int BLOOD_PALE = 0xFFFFC9CE;     // borda clara do JOGAR

    // Acentos secundários dos medidores (mesma família quente).
    public static final int ACCENT_ORANGE = 0xFFFF8A5E;
    public static final int ACCENT_AMBER = 0xFFFFC24D;

    // Texto.
    public static final int TEXT_MAIN = 0xFFFFF5F5;      // quase-branco rosado
    public static final int TEXT_DIM = 0xFFFFE9EC;       // rosado apagado
    public static final int TEXT_FAINT = 0xE6FFE9EC;     // legenda/rodapé
    public static final int TEXT_ON_BLOOD = 0xFFFFFFFF;
    public static final int TEXT_ON_WHITE = 0xFF1A0406;  // aba/chip branco

    // Superfícies claras (aba ativa inclinada, chip PT-BR).
    public static final int SURFACE_WHITE = 0xFFFFFFFF;
    public static final int SURFACE_WHITE_DIM = 0xE6FFFFFF;

    // Trilhos e fundos de controle.
    public static final int TRACK_BG = 0xF2160A10;       // fundo do trilho de pills
    public static final int TRACK_STROKE = 0x66FF8A94;   // borda do trilho (18%)
    public static final int SECONDARY_BG_TOP = 0x803A0A12;
    public static final int SECONDARY_BG_BOTTOM = 0x6612030A;
    public static final int SECONDARY_STROKE = 0x80FF4D5E;

    // Raios (dp) — escala única pra tudo parecer da mesma família.
    public static final int RADIUS_CARD = 18;
    public static final int RADIUS_BUTTON = 12;
    public static final int RADIUS_PILL = 18;
    public static final int RADIUS_TRACK = 22;
    public static final int RADIUS_ICON = 14;
    public static final int RADIUS_CHIP = 20;

    // Tempos de animação (ms).
    public static final int ANIM_ENTRANCE_MS = 420;
    public static final int ANIM_STAGGER_MS = 55;
    public static final int ANIM_PRESS_MS = 110;
    public static final int ANIM_TAB_MS = 260;

    /** Converte dp usando a densidade do contexto (mesma conta do MainActivity). */
    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------
    // Fundo: vinheta + respiro sobre a arte
    // ------------------------------------------------------------------

    /**
     * Gradiente base da janela (quando não há arte): vinho no topo
     * caindo pro quase-preto. Substitui o setBackgroundColor(BG_DEEP)
     * do FrameLayout raiz sem mudar layout.
     */
    public static GradientDrawable windowBackground() {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG_WINE, BG_DEEP, BG_ABYSS});
        bg.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        return bg;
    }

    /**
     * Vinheta premium sobre a arte Claire/Moira, em duas camadas:
     * 1) linear topo→base: escurece a faixa da topBar, abre no meio
     *    (rostos/logo respiram) e fecha forte embaixo, onde ficam
     *    os cards — é o que garante leitura do texto pequeno;
     * 2) radial centrado um pouco acima do meio: bordas laterais
     *    afundam pro preto-vinho, centro fica limpo (efeito cinema).
     * Substitui o scrim atual (TOP_BOTTOM de 4 paradas) 1:1.
     */
    public static LayerDrawable vignetteScrim() {
        GradientDrawable linear = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xA60D0207, 0x330D0207, 0x140D0207,
                        0x8C0D0207, 0xFA0D0207});
        linear.setGradientType(GradientDrawable.LINEAR_GRADIENT);

        GradientDrawable radial = new GradientDrawable();
        radial.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        radial.setGradientRadius(1400f); // px; LayerDrawable estica com a tela
        radial.setGradientCenter(0.52f, 0.34f); // mesmo ponto focal da arte
        radial.setColors(new int[]{0x000D0207, 0x000D0207, 0x73060104});

        return new LayerDrawable(new Drawable[]{linear, radial});
    }

    /**
     * Brilho de chão: halo vermelho suave subindo da base, atrás dos
     * cards da página Jogo. Opcional — uma View fina (ex.: 120dp) no
     * rodapé do FrameLayout, antes do root. Não intercepta toque se
     * a View for não-clicável (padrão de View simples).
     */
    public static GradientDrawable floorGlow() {
        GradientDrawable glow = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x40E11D2E, 0x14E11D2E, 0x00000000});
        glow.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        return glow;
    }

    // ------------------------------------------------------------------
    // Cards
    // ------------------------------------------------------------------

    /**
     * Fundo de card premium: vidro em gradiente vertical (luz rasante
     * no topo), borda vermelho-sangue sutil e filete claro de 1px no
     * topo simulando a quina do vidro. Pra usar como background de
     * qualquer View (inclusive dentro do CutCard.onDraw, ver
     * INTEGRATION-A.md — lá o desenho continua no clip cortado).
     *
     * @param active true = borda mais viva + halo externo contido
     *               (card em foco/selecionado); false = repouso.
     */
    public static LayerDrawable cardBackground(Context context, boolean active) {
        GradientDrawable glass = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{CARD_GLASS_TOP, CARD_GLASS_BOTTOM});
        glass.setCornerRadius(dp(context, RADIUS_CARD));
        glass.setStroke(dp(context, 1),
                active ? CARD_STROKE_ACTIVE : CARD_STROKE);

        // Filete de luz: linha clara só no topo, inset lateral pra
        // não vazar nos cantos arredondados.
        GradientDrawable hairline = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00FFFFFF, CARD_HAIRLINE, 0x00FFFFFF});
        hairline.setCornerRadius(dp(context, RADIUS_CARD));

        LayerDrawable layers = new LayerDrawable(
                new Drawable[]{glass, hairline});
        int inset = dp(context, 14);
        layers.setLayerInset(1, inset, 0, inset, 0);
        // Altura do filete: recorta a camada pra faixa do topo.
        layers.setLayerHeight(1, Math.max(1, dp(context, 1)));
        layers.setLayerGravity(1, android.view.Gravity.TOP);
        return layers;
    }

    /** Card de repouso (atalho). */
    public static LayerDrawable cardBackground(Context context) {
        return cardBackground(context, false);
    }

    /**
     * Sombra/glow do card via elevation + cor de sombra tingida de
     * vermelho (API 28+; minSdk 29 cobre). Chamar uma vez na criação.
     */
    public static void applyCardDepth(View card, Context context, boolean active) {
        card.setElevation(dp(context, active ? 10 : 6));
        card.setOutlineSpotShadowColor(BLOOD);
        card.setOutlineAmbientShadowColor(0xFF000000);
    }

    // ------------------------------------------------------------------
    // Botão primário JOGAR e secundários
    // ------------------------------------------------------------------

    /**
     * Fundo do botão JOGAR: gradiente diagonal vermelho-sangue
     * (brilho no canto superior esquerdo → fundo escuro embaixo),
     * borda clara fina e estado pressionado mais profundo. O brilho
     * de vidro (faixa clara no topo) vai como camada separada.
     * Retorna StateListDrawable: pressed/focused/default.
     */
    public static StateListDrawable playButtonBackground(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                playFace(context, true));
        states.addState(new int[]{android.R.attr.state_focused},
                playFace(context, false));
        states.addState(new int[]{}, playFace(context, false));
        return states;
    }

    private static LayerDrawable playFace(Context context, boolean pressed) {
        GradientDrawable body = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                pressed
                        ? new int[]{BLOOD, BLOOD_DEEP, BLOOD_DARK}
                        : new int[]{0xFFC4122E, 0xFFA30E26, BLOOD_DEEP, BLOOD_DARK});
        body.setCornerRadius(dp(context, RADIUS_BUTTON));
        body.setStroke(dp(context, 1), pressed ? BLOOD_TRIM : BLOOD_PALE);

        // Faixa de vidro: branco translúcido esmaecendo até o meio.
        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{pressed ? 0x14FFFFFF : 0x26FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(dp(context, RADIUS_BUTTON));

        LayerDrawable layers = new LayerDrawable(
                new Drawable[]{body, sheen});
        layers.setLayerInset(1, dp(context, 2), dp(context, 2),
                dp(context, 2), 0);
        // Sheen ocupa só a metade superior.
        layers.setLayerHeight(1, dp(context, 30));
        layers.setLayerGravity(1, android.view.Gravity.TOP);
        return layers;
    }

    /**
     * Fundo dos botões secundários (Modo eco, Recomendadas, permissão):
     * vidro escuro, borda vermelha média, pressionado acende a borda.
     */
    public static StateListDrawable secondaryButtonBackground(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                secondaryFace(context, true));
        states.addState(new int[]{}, secondaryFace(context, false));
        return states;
    }

    private static GradientDrawable secondaryFace(Context context, boolean pressed) {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                pressed
                        ? new int[]{0xCC5E0B14, 0xCC2A0A12}
                        : new int[]{SECONDARY_BG_TOP, SECONDARY_BG_BOTTOM});
        bg.setCornerRadius(dp(context, RADIUS_BUTTON));
        bg.setStroke(dp(context, 1),
                pressed ? BLOOD_TRIM : SECONDARY_STROKE);
        return bg;
    }

    /**
     * Aplica o visual completo do botão JOGAR (fundo, tipografia,
     * sombra tingida, press-scale). Não toca texto nem listener —
     * o clique continua sendo o startGame() de sempre.
     */
    public static void stylePlayButton(Button button) {
        Context context = button.getContext();
        button.setBackground(playButtonBackground(context));
        button.setTextColor(TEXT_ON_BLOOD);
        button.setTypeface(Typeface.create(
                Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        button.setLetterSpacing(0.08f);
        button.setAllCaps(true);
        button.setElevation(dp(context, 10));
        button.setOutlineSpotShadowColor(BLOOD);
        button.setOutlineAmbientShadowColor(0xFF000000);
        button.setShadowLayer(dp(context, 3), 0f, dp(context, 1), 0x66000000);
        button.setPadding(dp(context, 28), dp(context, 14),
                dp(context, 28), dp(context, 14));
        applyPressScale(button, 0.965f);
    }

    /** Visual completo dos botões secundários. Idem: sem tocar listener. */
    public static void styleSecondaryButton(Button button) {
        Context context = button.getContext();
        button.setBackground(secondaryButtonBackground(context));
        button.setTextColor(TEXT_MAIN);
        button.setTypeface(Typeface.create(
                Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        button.setLetterSpacing(0.04f);
        button.setAllCaps(true);
        button.setElevation(dp(context, 4));
        button.setOutlineSpotShadowColor(BLOOD_DARK);
        button.setPadding(dp(context, 18), dp(context, 10),
                dp(context, 18), dp(context, 10));
        applyPressScale(button, 0.975f);
    }

    // ------------------------------------------------------------------
    // Pills (seletores), ícones de seção, chips e abas
    // ------------------------------------------------------------------

    /** Trilho atrás das pills de um seletor. */
    public static GradientDrawable pillTrackBackground(Context context) {
        GradientDrawable track = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xA612030A, TRACK_BG});
        track.setCornerRadius(dp(context, RADIUS_TRACK));
        track.setStroke(dp(context, 1), TRACK_STROKE);
        return track;
    }

    /** Pill ativa: gradiente sangue com brilho no topo e borda clara. */
    public static LayerDrawable pillActiveBackground(Context context) {
        GradientDrawable body = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFC4122E, 0xFFA30E26, BLOOD_DEEP});
        body.setCornerRadius(dp(context, RADIUS_PILL));
        body.setStroke(dp(context, 1), 0xFFFF8A94);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x1FFFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(dp(context, RADIUS_PILL));

        LayerDrawable layers = new LayerDrawable(
                new Drawable[]{body, sheen});
        layers.setLayerInset(1, dp(context, 3), dp(context, 2),
                dp(context, 3), 0);
        layers.setLayerHeight(1, dp(context, 14));
        layers.setLayerGravity(1, android.view.Gravity.TOP);
        return layers;
    }

    /** Pill inativa: transparente (o trilho aparece), sem borda. */
    public static GradientDrawable pillInactiveBackground(Context context) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x00000000);
        bg.setCornerRadius(dp(context, RADIUS_PILL));
        return bg;
    }

    /**
     * Estado visual de uma pill. Substitui o miolo do refresher em
     * pillSelector(): mesma decisão ativo/inativo, acabamento novo
     * (gradiente + elevação na ativa). Não mexe em seleção nem salva.
     */
    public static void stylePill(TextView pill, boolean active) {
        Context context = pill.getContext();
        pill.setTextColor(active ? TEXT_ON_BLOOD : TEXT_DIM);
        pill.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        pill.setBackground(active
                ? pillActiveBackground(context)
                : pillInactiveBackground(context));
        pill.setElevation(active ? dp(context, 5) : 0f);
        if (active) {
            pill.setOutlineSpotShadowColor(BLOOD);
        }
    }

    /**
     * Ícone de seção (fileira sob a topBar). Selecionado: gradiente
     * sangue + borda branca + elevação; repouso: vidro escuro com
     * borda vermelha discreta. Substitui o roundedStroke do
     * updateTabIndicator() mantendo a mesma lógica sel/não-sel.
     */
    public static Drawable iconTabBackground(Context context, boolean selected) {
        if (!selected) {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xD93D1020, 0xC9260A13});
            bg.setCornerRadius(dp(context, RADIUS_ICON));
            bg.setStroke(dp(context, 1), 0x66FF4D5E);
            return bg;
        }
        GradientDrawable body = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFC4122E, BLOOD_DEEP});
        body.setCornerRadius(dp(context, RADIUS_ICON));
        body.setStroke(dp(context, 1), SURFACE_WHITE);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x24FFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(dp(context, RADIUS_ICON));

        LayerDrawable layers = new LayerDrawable(
                new Drawable[]{body, sheen});
        layers.setLayerInset(1, dp(context, 2), dp(context, 2),
                dp(context, 2), 0);
        layers.setLayerHeight(1, dp(context, 16));
        layers.setLayerGravity(1, android.view.Gravity.TOP);
        return layers;
    }

    /** Estado completo do ícone de seção (cor + fundo + profundidade). */
    public static void styleIconTab(TextView icon, boolean selected) {
        Context context = icon.getContext();
        icon.setTextColor(selected ? Color.WHITE : TEXT_DIM);
        icon.setBackground(iconTabBackground(context, selected));
        icon.setElevation(selected ? dp(context, 7) : 0f);
        if (selected) {
            icon.setOutlineSpotShadowColor(BLOOD);
        }
    }

    /** Chip branco (PT-BR da topBar): branco com leve gradiente e sombra. */
    public static GradientDrawable whiteChipBackground(Context context) {
        GradientDrawable chip = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{SURFACE_WHITE, 0xFFF3D9DC});
        chip.setCornerRadius(dp(context, RADIUS_CHIP));
        chip.setStroke(dp(context, 1), SURFACE_WHITE);
        return chip;
    }

    /**
     * Filete divisor premium: linha que nasce e morre nas pontas,
     * vermelho no centro. Pra separar título de card do conteúdo
     * (View de 1dp de altura) sem peso visual.
     */
    public static GradientDrawable dividerBackground() {
        return new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00FF4D5E, 0x80FF4D5E, 0x00FF4D5E});
    }

    // ------------------------------------------------------------------
    // Tipografia de apoio
    // ------------------------------------------------------------------

    /** Título de card no padrão premium (itálico pesado + tracking). */
    public static void styleCardTitle(TextView title) {
        title.setTextColor(TEXT_MAIN);
        title.setTypeface(Typeface.create(
                Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        title.setLetterSpacing(0.02f);
        title.setShadowLayer(6f, 0f, 2f, 0xCC000000);
    }

    /** Título de seção (Imagem/Desempenho/...): pesado, tracking largo. */
    public static void styleSectionTitle(TextView title) {
        title.setTextColor(TEXT_MAIN);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.06f);
        title.setShadowLayer(6f, 0f, 2f, 0xCC000000);
    }

    // ------------------------------------------------------------------
    // Animações — entrada, press, troca de aba, pulso do JOGAR
    // ------------------------------------------------------------------

    /**
     * Entrada em cascata: filhos diretos de {@code parent} sobem
     * 18dp esmaecendo, um após o outro. Pensado pra topBar, fileira
     * de ícones e a linha de cards da página Jogo logo após o
     * setContentView. Só alpha/translation: não altera layout,
     * não bloqueia toque (a View continua clicável durante).
     */
    public static void animateEntrance(ViewGroup parent) {
        if (parent == null) {
            return;
        }
        float rise = dp(parent.getContext(), 18);
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            child.setAlpha(0f);
            child.setTranslationY(rise);
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay((long) i * ANIM_STAGGER_MS)
                    .setDuration(ANIM_ENTRANCE_MS)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        }
    }

    /** Entrada de uma View só (fade + subida), com atraso opcional. */
    public static void animateIn(View view, long delayMs) {
        if (view == null) {
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 16));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(ANIM_ENTRANCE_MS)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    /**
     * Press-scale tátil: encolhe levemente ao tocar e volta com um
     * respiro (overshoot curto) ao soltar. O OnTouchListener retorna
     * false sempre — clique, long-press e acessibilidade seguem
     * intactos; é só a camada visual reagindo ao dedo.
     *
     * @param pressedScale escala no toque (0.96–0.98 é o ponto doce).
     */
    public static void applyPressScale(View view, final float pressedScale) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate()
                            .scaleX(pressedScale)
                            .scaleY(pressedScale)
                            .setDuration(ANIM_PRESS_MS)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(180)
                            .setInterpolator(new OvershootInterpolator(2.2f))
                            .start();
                    break;
                default:
                    break;
            }
            return false; // nunca consome: o clique é do dono da View
        });
    }

    /** Press-scale padrão (0.97). */
    public static void applyPressScale(View view) {
        applyPressScale(view, 0.97f);
    }

    /**
     * Realce de troca de aba: a página que entra desliza 24dp do lado
     * pra onde o usuário navegou e esmaece de 0.35→1, por cima do
     * smoothScroll do pager (que continua mandando na rolagem).
     * Chamar em goToPage() depois do smoothScrollTo, só quando
     * {@code smooth} for true e a página tiver mudado.
     *
     * @param direction +1 avançando (entra da direita),
     *                  -1 voltando (entra da esquerda).
     */
    public static void animateTabEnter(View page, int direction) {
        if (page == null) {
            return;
        }
        float slide = dp(page.getContext(), 24) * (direction >= 0 ? 1f : -1f);
        page.setAlpha(0.35f);
        page.setTranslationX(slide);
        page.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(ANIM_TAB_MS)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
    }

    /**
     * Pop do ícone selecionado: pulso de escala 1→1.12→1 ao trocar
     * de seção. Chamar em updateTabIndicator() só pro ícone ativo e
     * só quando o índice realmente mudou (senão o onScrollChanged
     * dispararia o pulso a cada frame da rolagem).
     */
    public static void animateIconPop(View icon) {
        if (icon == null) {
            return;
        }
        icon.animate().cancel();
        icon.setScaleX(1f);
        icon.setScaleY(1f);
        icon.animate()
                .scaleX(1.12f)
                .scaleY(1.12f)
                .setDuration(120)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> icon.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(160)
                        .setInterpolator(new OvershootInterpolator(2.5f))
                        .start())
                .start();
    }

    /**
     * Respiro do botão JOGAR: elevação oscila devagar (glow pulsando
     * na sombra tingida) pra chamar o olho sem piscar a tela.
     * Retorna o animator: quem chama guarda e cancela no onPause /
     * ao sair do launcher — nada de animação rodando com o jogo aberto.
     * Ciclo de 1.8s, amplitude pequena de propósito (premium é contido).
     */
    public static ObjectAnimator startPlayPulse(Button playButton) {
        if (playButton == null) {
            return null;
        }
        float base = dp(playButton.getContext(), 8);
        float peak = dp(playButton.getContext(), 16);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(
                playButton, "elevation", base, peak);
        pulse.setDuration(900);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setInterpolator(new AccelerateDecelerateInterpolator());
        pulse.start();
        return pulse;
    }

    /** Para o pulso e devolve a elevação de repouso do JOGAR. */
    public static void stopPlayPulse(Button playButton, Animator pulse) {
        if (pulse != null) {
            pulse.cancel();
        }
        if (playButton != null) {
            playButton.setElevation(dp(playButton.getContext(), 10));
        }
    }

    /**
     * Contagem animada de um medidor: interpola a fração do GaugeView
     * em vez de pular direto pro valor novo quando a opção muda.
     * Genérico via callback pra não acoplar no GaugeView (classe
     * interna do MainActivity): quem chama passa
     * {@code f -> gauge.setValue(texto, f)}.
     */
    public interface FractionSetter {
        void set(float fraction);
    }

    public static void animateFraction(float from, float to,
                                       FractionSetter setter) {
        if (setter == null) {
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(380);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(
                a -> setter.set((Float) a.getAnimatedValue()));
        animator.start();
    }

    /**
     * Fade curto de confirmação (ex.: texto de status/driver que
     * acabou de atualizar): pisca suave pra indicar "mudou" sem
     * toast. Não altera o texto — só o alpha, e termina em 1.
     */
    public static void flashUpdated(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(0.35f);
        view.animate()
                .alpha(1f)
                .setDuration(320)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    // ------------------------------------------------------------------
    // Utilitário interno
    // ------------------------------------------------------------------

    /** Mistura duas cores ARGB (t=0 → a, t=1 → b). Útil pra estados. */
    public static int blend(int a, int b, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int alpha = Math.round(Color.alpha(a)
                + (Color.alpha(b) - Color.alpha(a)) * clamped);
        int red = Math.round(Color.red(a)
                + (Color.red(b) - Color.red(a)) * clamped);
        int green = Math.round(Color.green(a)
                + (Color.green(b) - Color.green(a)) * clamped);
        int blue = Math.round(Color.blue(a)
                + (Color.blue(b) - Color.blue(a)) * clamped);
        return Color.argb(alpha, red, green, blue);
    }

    /** Listener vazio reutilizável pra encadear fim de animação. */
    public static AnimatorListenerAdapter onEnd(Runnable action) {
        return new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (action != null) {
                    action.run();
                }
            }
        };
    }
}
