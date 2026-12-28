package com.netherfiles.rehd;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Barra de abas premium do launcher (beta9, agente B).
 *
 * <p>Substitui a fileira manual de icones ({@code iconRow} +
 * {@code iconViews}/{@code tabViews} do MainActivity) por um componente
 * unico, sem nenhuma biblioteca nova: so {@code android.*} da plataforma.
 *
 * <p>Visual: trilho de vidro translucido arredondado, um item por aba
 * com icone em cima e rotulo embaixo (o rotulo nunca some -- licao da
 * beta5), e um indicador (pilula vermelha) que DESLIZA entre as abas em
 * vez de trocar de fundo de uma vez. O deslize pode ser dirigido pelo
 * proprio toque ou, melhor, pelo progresso fracionario do pager
 * ({@link #setPageProgress(float)}), ficando colado no dedo durante o
 * swipe que o {@code PagerScrollView} ja faz.
 *
 * <p>Contrato de comportamento (importante pra nao mudar nada):
 * <ul>
 *   <li>Toque numa aba so chama {@link OnTabSelectedListener}. Quem
 *       decide o que fazer e o MainActivity (hoje: {@code goToPage}).</li>
 *   <li>{@link #setSelected(int, boolean)} e
 *       {@link #setPageProgress(float)} sao so apresentacao: NUNCA
 *       chamam o listener, entao nao ha loop com o pager.</li>
 *   <li>Nenhuma opcao, default, SharedPreference ou arquivo
 *       rehd-options.txt e lido ou escrito aqui.</li>
 *   <li>A ordem dos itens e a ordem dos arrays que o chamador passar;
 *       o indice devolvido no toque e esse mesmo indice.</li>
 * </ul>
 *
 * <p>Anti-corte (licao do botao eco): os itens dividem a largura com
 * peso igual (sem largura fixa de 64dp por aba), o rotulo e uma linha
 * com reticencias, a altura e {@code wrap_content} com minimo de 56dp
 * (cresce com a fonte do sistema em vez de cortar a segunda linha) e
 * nada aqui tem altura fixa que esconda conteudo.
 */
public final class TabBarPremium extends FrameLayout {

    /** Toque do usuario numa aba. Nao dispara em mudanca programatica. */
    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    /** Uma aba: glifo do icone + rotulo visivel embaixo dele. */
    public static final class Tab {
        public final String icon;
        public final String title;

        public Tab(String icon, String title) {
            this.icon = icon;
            this.title = title;
        }
    }

    // Mesma paleta do MainActivity (alfa6 premium): vermelho sangue
    // sobre vidro quase-preto. Duplicada aqui de proposito pra o
    // componente ser drop-in sem depender de campos privados da Activity.
    // beta10: trilho solido (quase opaco) -- funcoes limpas e
    // legiveis, sem a foto vazando por tras dos icones/rotulos.
    private static final int RAIL_FILL = 0xFA16070C;
    private static final int RAIL_STROKE = 0x66FF4D5E;
    private static final int INDICATOR_FILL = 0xFFA30E26;
    private static final int INDICATOR_STROKE = 0xFFFFC9CE;
    private static final int TEXT_SELECTED = Color.WHITE;
    private static final int TEXT_DIM = 0xFFFFE9EC;
    private static final int BADGE_FILL = 0xFFFFC24D;

    private static final long ANIMATION_MS = 260L;

    private final View indicator;
    private final LinearLayout row;
    private final List<FrameLayout> itemViews = new ArrayList<>();
    private final List<TabIconView> iconViews = new ArrayList<>();
    private final List<TextView> labelViews = new ArrayList<>();
    private final List<View> badgeViews = new ArrayList<>();

    private OnTabSelectedListener listener;
    private int selectedIndex = 0;
    /** Posicao continua do indicador: 0 = 1a aba, 1.5 = meio do swipe. */
    private float progress = 0f;
    private ValueAnimator animator;

    public TabBarPremium(Context context) {
        super(context);
        GradientDrawable rail = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFA241016, RAIL_FILL, 0xFA0D0307});
        rail.setCornerRadius(dp(18));
        rail.setStroke(dp(1), RAIL_STROKE);
        setBackground(rail);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        setMinimumHeight(dp(56));
        // O indicador pode encostar na borda do trilho sem ser cortado
        // pelo padding durante o deslize.
        setClipToPadding(false);

        indicator = new View(context);
        GradientDrawable ind = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFC4122E, 0xFFA30E26, 0xFF7A0C1D, 0xFF4A0611});
        ind.setCornerRadius(dp(14));
        ind.setStroke(dp(1), INDICATOR_STROKE);
        indicator.setBackground(ind);
        // Sem elevation: com ela o vermelho cobria icone+rotulo da
        // aba escolhida (print do professor). Fileira vai por cima.
        indicator.setElevation(0f);
        // Atras dos itens: adicionado primeiro.
        addView(indicator, new LayoutParams(0, LayoutParams.MATCH_PARENT));

        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setTranslationZ(dp(2));
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    /**
     * Define as abas a partir dos arrays que o MainActivity ja tem
     * ({@code SECTION_ICONS} + {@code TAB_TITLES}), na mesma ordem.
     * Chamar uma vez, antes de exibir. Nao dispara o listener.
     */
    public void setTabs(String[] icons, String[] titles) {
        List<Tab> tabs = new ArrayList<>();
        int count = Math.min(icons.length, titles.length);
        for (int i = 0; i < count; i++) {
            tabs.add(new Tab(icons[i], titles[i]));
        }
        setTabs(tabs);
    }

    /** Define as abas. Chamar uma vez, antes de exibir. */
    public void setTabs(List<Tab> tabs) {
        cancelAnimator();
        row.removeAllViews();
        itemViews.clear();
        iconViews.clear();
        labelViews.clear();
        badgeViews.clear();
        selectedIndex = 0;
        progress = 0f;

        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);

            LinearLayout column = new LinearLayout(getContext());
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER);
            column.setPadding(dp(2), dp(5), dp(2), dp(5));

            // beta0.15.1: icone vetorial desenhado por aba (controle,
            // imagem, velocimetro, engrenagem, chip GPU, pasta) --
            // nada de glifo aleatorio de fonte.
            TabIconView icon = new TabIconView(getContext(), index);
            LinearLayout.LayoutParams iconParams =
                    new LinearLayout.LayoutParams(dp(30), dp(28));
            iconParams.gravity = Gravity.CENTER_HORIZONTAL;
            column.addView(icon, iconParams);

            TextView label = new TextView(getContext());
            label.setText(tab.title);
            // 10sp (era 9sp) e sempre uma linha: "Pasta do jogo" e
            // "Desempenho" nao quebram pra segunda linha escondida.
            label.setTextSize(11);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setIncludeFontPadding(false);
            label.setShadowLayer(dp(2), 0f, dp(1), 0xCC000000);
            column.addView(label, new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            FrameLayout item = new FrameLayout(getContext());
            item.setContentDescription(tab.title);
            item.setClickable(true);
            item.setFocusable(true);
            // Foco de controle/teclado visivel na aba (DPAD): borda
            // acesa igual a dos botoes, sem mudar o visual normal.
            StateListDrawable itemBg = new StateListDrawable();
            itemBg.addState(new int[]{android.R.attr.state_focused},
                    rounded(0x33FF4D5E, 0xFFFFC9CE, dp(12)));
            itemBg.addState(new int[]{},
                    rounded(0x00000000, 0x00000000, dp(12)));
            item.setBackground(itemBg);
            applyRipple(item);
            item.addView(column, new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            // Ponto de aviso opcional (ex.: driver em fallback, pasta
            // sem o jogo). Comeca escondido; ver setBadge().
            View badge = new View(getContext());
            badge.setBackground(rounded(BADGE_FILL, BADGE_FILL, dp(4)));
            badge.setVisibility(View.GONE);
            LayoutParams badgeParams = new LayoutParams(dp(8), dp(8));
            badgeParams.gravity = Gravity.TOP | Gravity.END;
            badgeParams.topMargin = dp(4);
            badgeParams.rightMargin = dp(8);
            item.addView(badge, badgeParams);

            item.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onTabSelected(index);
                }
            });

            itemViews.add(item);
            iconViews.add(icon);
            labelViews.add(label);
            badgeViews.add(badge);
            // Peso igual pra todas: em tela estreita todas encolhem
            // juntas (rotulo com reticencias), nenhuma some da fileira.
            row.addView(item, new LinearLayout.LayoutParams(
                    0, LayoutParams.WRAP_CONTENT, 1f));
        }
        applyProgress(progress);
        // O indicador so tem posicao certa depois do primeiro layout.
        post(() -> applyProgress(progress));
    }

    public void setOnTabSelectedListener(OnTabSelectedListener listener) {
        this.listener = listener;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public int getTabCount() {
        return itemViews.size();
    }

    /**
     * Marca a aba ativa. So apresentacao: nao chama o listener.
     *
     * @param animate true desliza o indicador ate a aba (toque sem
     *                pager, ou salto programatico); false posiciona
     *                direto (primeiro layout, troca sem animacao).
     *                Quando o pager dirige o deslize pelo swipe, o
     *                MainActivity deve usar
     *                {@link #setPageProgress(float)} e NAO animar aqui,
     *                senao as duas animacoes brigam.
     */
    public void setSelected(int index, boolean animate) {
        if (itemViews.isEmpty()) {
            return;
        }
        int target = clampIndex(index);
        selectedIndex = target;
        cancelAnimator();
        if (!animate || getWidth() == 0) {
            applyProgress(target);
            return;
        }
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(ANIMATION_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation ->
                applyProgress((Float) animation.getAnimatedValue()));
        animator.start();
    }

    /**
     * Progresso fracionario do pager durante o swipe:
     * {@code scrollX / (float) larguraDaPagina}. O indicador acompanha
     * o dedo e as cores fazem crossfade entre as duas abas vizinhas.
     * So apresentacao: nao chama o listener e nao muda a selecao
     * logica ate o pager assentar (o MainActivity chama
     * {@link #setSelected(int, boolean)} no fim, se quiser).
     */
    public void setPageProgress(float pageProgress) {
        if (itemViews.isEmpty()) {
            return;
        }
        cancelAnimator();
        applyProgress(clampProgress(pageProgress));
    }

    /**
     * Mostra/esconde o ponto de aviso de uma aba. So apresentacao:
     * quem decide quando acender e o MainActivity (ex.: pasta sem o
     * pacote do jogo, driver escolhido em fallback). Padrao: escondido
     * em todas, entao plugar sem chamar isto nao muda nada na tela.
     */
    public void setBadge(int index, boolean visible) {
        if (index < 0 || index >= badgeViews.size()) {
            return;
        }
        badgeViews.get(index).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    /**
     * beta10: a altura da barra e a altura da fileira de abas, e so.
     *
     * <p>Bug da beta9 (print do professor): o indicador e uma View
     * simples com altura MATCH_PARENT dentro deste FrameLayout, que o
     * MainActivity adiciona com WRAP_CONTENT num LinearLayout vertical.
     * Na medicao AT_MOST, uma View MATCH_PARENT reivindica TODA a
     * altura disponivel (getDefaultSize devolve o tamanho do spec),
     * entao a barra esticava pela tela inteira: o indicador virava um
     * bloco vermelho gigante sobre a arte e o pager (JOGAR, eco e as
     * demais funcoes) era espremido pra fora da tela.
     *
     * <p>Correcao: medir so a fileira de itens e derivar a altura
     * dela; o indicador e medido com a altura exata do conteudo e,
     * no layout, o MATCH_PARENT dele passa a significar "altura da
     * barra" (a pilula atras da aba ativa), nao a da tela.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        measureChild(row, widthMeasureSpec,
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int contentHeight = Math.max(getMinimumHeight(),
                row.getMeasuredHeight() + getPaddingTop() + getPaddingBottom());
        LayoutParams indicatorParams =
                (LayoutParams) indicator.getLayoutParams();
        int indicatorWidth = Math.max(0, indicatorParams.width);
        indicator.measure(
                MeasureSpec.makeMeasureSpec(indicatorWidth,
                        MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(
                        Math.max(0, contentHeight
                                - getPaddingTop() - getPaddingBottom()),
                        MeasureSpec.EXACTLY));
        int contentWidth = row.getMeasuredWidth()
                + getPaddingLeft() + getPaddingRight();
        setMeasuredDimension(
                resolveSize(contentWidth, widthMeasureSpec),
                resolveSize(contentHeight, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top,
            int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Rotacao/redimensionamento: reposiciona o indicador na aba
        // atual sem animacao, com a largura nova dos itens.
        if (changed) {
            applyProgress(progress);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        super.onDetachedFromWindow();
    }

    // ---- interno ----------------------------------------------------

    private void applyProgress(float value) {
        progress = clampProgress(value);
        positionIndicator(progress);
        for (int i = 0; i < itemViews.size(); i++) {
            // 1 na aba ativa, 0 nas vizinhas, fracao no meio do swipe.
            float closeness = 1f - Math.min(1f, Math.abs(progress - i));
            int color = blend(TEXT_DIM, TEXT_SELECTED, closeness);
            iconViews.get(i).setIconState(closeness);
            labelViews.get(i).setTextColor(color);
            labelViews.get(i).setTypeface(closeness > 0.5f
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            float scale = 1f + 0.10f * closeness;
            iconViews.get(i).setScaleX(scale);
            iconViews.get(i).setScaleY(scale);
            boolean selected = i == Math.round(progress);
            itemViews.get(i).setSelected(selected);
        }
    }

    private void positionIndicator(float value) {
        if (itemViews.isEmpty() || getWidth() == 0) {
            return;
        }
        int from = (int) Math.floor(value);
        int to = Math.min(itemViews.size() - 1, from + 1);
        float fraction = value - from;
        View fromView = itemViews.get(from);
        View toView = itemViews.get(to);
        if (fromView.getWidth() == 0) {
            return;
        }
        // Coordenadas do item sao relativas a fileira; a fileira fica
        // dentro do padding do trilho, entao soma o padding esquerdo.
        float fromLeft = getPaddingLeft() + fromView.getLeft();
        float toLeft = getPaddingLeft() + toView.getLeft();
        float left = fromLeft + (toLeft - fromLeft) * fraction;
        float width = fromView.getWidth()
                + (toView.getWidth() - fromView.getWidth()) * fraction;

        LayoutParams params = (LayoutParams) indicator.getLayoutParams();
        int newWidth = Math.round(width);
        if (params.width != newWidth) {
            params.width = newWidth;
            indicator.setLayoutParams(params);
        }
        indicator.setTranslationX(left);
    }

    private int clampIndex(int index) {
        return Math.max(0, Math.min(itemViews.size() - 1, index));
    }

    private float clampProgress(float value) {
        if (itemViews.isEmpty()) {
            return 0f;
        }
        return Math.max(0f, Math.min(itemViews.size() - 1, value));
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private void applyRipple(View view) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        TypedArray attrs = getContext().obtainStyledAttributes(
                new int[] {android.R.attr.selectableItemBackgroundBorderless});
        try {
            view.setForeground(attrs.getDrawable(0));
        } finally {
            attrs.recycle();
        }
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private static int blend(int from, int to, float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        int a = Math.round(Color.alpha(from)
                + (Color.alpha(to) - Color.alpha(from)) * f);
        int r = Math.round(Color.red(from)
                + (Color.red(to) - Color.red(from)) * f);
        int g = Math.round(Color.green(from)
                + (Color.green(to) - Color.green(from)) * f);
        int b = Math.round(Color.blue(from)
                + (Color.blue(to) - Color.blue(from)) * f);
        return Color.argb(a, r, g, b);
    }

    private int dp(int value) {
        return Math.round(value
                * getResources().getDisplayMetrics().density);
    }

    /**
     * Icone vetorial por aba (beta0.15.1, remodelado a pedido do
     * professor): cada aba tem desenho proprio preenchido, sombreado
     * e colorido -- controle (Jogo), foto com sol/montanha (Imagem),
     * velocimetro (Desempenho), engrenagem (Sistema), chip com pinos
     * (Driver GPU) e pasta com folha (Pasta do jogo). Nada de glifo
     * aleatorio nem quadrado vazio. A aba ativa fica em cor cheia com
     * brilho; as demais esmaecem (alpha) sem perder a identidade.
     */
    static final class TabIconView extends View {
        private final int kind;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float closeness = 0f;

        TabIconView(Context context, int kind) {
            super(context);
            this.kind = kind;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
            // Sombra suave sob o desenho (icones pequenos, custo zero
            // perceptivel; launcher nao roda durante o jogo).
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        /** 1 = aba ativa (cor cheia), 0 = vizinha (esmaecida). */
        void setIconState(float closeness) {
            this.closeness = Math.max(0f, Math.min(1f, closeness));
            invalidate();
        }

        /** Compatibilidade: branco = ativa, dim = vizinha. */
        void setIconColor(int color) {
            setIconState(color == Color.WHITE ? 1f : 0f);
        }

        private int alpha() {
            return Math.round(150 + 105 * closeness);
        }

        private void setFill(int rgb) {
            fill.setColor((alpha() << 24) | (rgb & 0x00FFFFFF));
            fill.setShadowLayer(2.2f, 0f, 1.6f, 0x99000000);
        }

        private void setStroke(int rgb, float width) {
            stroke.setColor((alpha() << 24) | (rgb & 0x00FFFFFF));
            stroke.setStrokeWidth(width);
            stroke.setShadowLayer(2.2f, 0f, 1.6f, 0x99000000);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float u = Math.min(w, h) / 24f;
            float cx = w / 2f, cy = h / 2f;
            Path p = new Path();
            switch (kind) {
                case 0: { // Jogo: controle vermelho com botoes coloridos
                    RectF body = new RectF(cx - 10.5f * u, cy - 6 * u,
                            cx + 10.5f * u, cy + 6 * u);
                    setFill(0xFF4054);
                    c.drawRoundRect(body, 6 * u, 6 * u, fill);
                    setFill(0xFFFFFF);
                    fill.setAlpha(Math.round(alpha() * 0.28f));
                    c.drawRoundRect(new RectF(body.left, body.top,
                            body.right, cy), 6 * u, 6 * u, fill);
                    setStroke(0xFFD5DB, 1.5f * u);
                    c.drawRoundRect(body, 6 * u, 6 * u, stroke);
                    setStroke(0xFFFFFF, 2.1f * u);
                    c.drawLine(cx - 7 * u, cy, cx - 3.6f * u, cy, stroke);
                    c.drawLine(cx - 5.3f * u, cy - 1.7f * u,
                            cx - 5.3f * u, cy + 1.7f * u, stroke);
                    setFill(0xFFD65A);
                    c.drawCircle(cx + 4.4f * u, cy - 2.1f * u, 1.35f * u, fill);
                    setFill(0x78E6FF);
                    c.drawCircle(cx + 7.4f * u, cy + 1f * u, 1.35f * u, fill);
                    setFill(0xBEFFAA);
                    c.drawCircle(cx + 7.4f * u, cy - 3.4f * u, 1f * u, fill);
                    setFill(0xFFFFFF);
                    c.drawCircle(cx + 4.4f * u, cy + 2.4f * u, 1f * u, fill);
                    break;
                }
                case 1: { // Imagem: foto (ceu, sol, montanhas)
                    RectF frame = new RectF(cx - 9.5f * u, cy - 8 * u,
                            cx + 9.5f * u, cy + 8 * u);
                    setFill(0x2678A0);
                    c.drawRoundRect(frame, 2.4f * u, 2.4f * u, fill);
                    c.save();
                    c.clipRect(frame);
                    setFill(0xFFCD46);
                    c.drawCircle(cx + 5 * u, cy - 3.8f * u, 2.3f * u, fill);
                    p.moveTo(cx - 9.5f * u, cy + 6 * u);
                    p.lineTo(cx - 3.2f * u, cy - 1f * u);
                    p.lineTo(cx + 1.4f * u, cy + 3.6f * u);
                    p.lineTo(cx + 4.6f * u, cy + 0.4f * u);
                    p.lineTo(cx + 9.5f * u, cy + 6 * u);
                    p.lineTo(cx + 9.5f * u, cy + 8 * u);
                    p.lineTo(cx - 9.5f * u, cy + 8 * u);
                    p.close();
                    setFill(0xFF6E50);
                    c.drawPath(p, fill);
                    p.reset();
                    p.moveTo(cx - 9.5f * u, cy + 8 * u);
                    p.lineTo(cx - 5.2f * u, cy + 2.6f * u);
                    p.lineTo(cx - 0.4f * u, cy + 6.4f * u);
                    p.lineTo(cx + 3.2f * u, cy + 3.6f * u);
                    p.lineTo(cx + 9.5f * u, cy + 8 * u);
                    p.close();
                    setFill(0x2EB482);
                    c.drawPath(p, fill);
                    c.restore();
                    setStroke(0xBEEBFF, 1.5f * u);
                    c.drawRoundRect(frame, 2.4f * u, 2.4f * u, stroke);
                    break;
                }
                case 2: { // Desempenho: velocimetro com arco colorido
                    RectF arc = new RectF(cx - 9.5f * u, cy - 8.5f * u,
                            cx + 9.5f * u, cy + 10.5f * u);
                    setStroke(0x5ADC8C, 2.6f * u);
                    c.drawArc(arc, 180, 55, false, stroke);
                    setStroke(0xFF9646, 2.6f * u);
                    c.drawArc(arc, 235, 65, false, stroke);
                    setStroke(0xFF3C46, 2.6f * u);
                    c.drawArc(arc, 300, 60, false, stroke);
                    setStroke(0xFFF0E6, 1.3f * u);
                    for (int i = 0; i <= 4; i++) {
                        double a = Math.PI + i * Math.PI / 4;
                        c.drawLine(cx + (float) Math.cos(a) * 6.8f * u,
                                cy + 1 * u + (float) Math.sin(a) * 6.8f * u,
                                cx + (float) Math.cos(a) * 8.6f * u,
                                cy + 1 * u + (float) Math.sin(a) * 8.6f * u,
                                stroke);
                    }
                    double needle = Math.PI * 1.72;
                    setStroke(0xFF4650, 2f * u);
                    c.drawLine(cx, cy + 1 * u,
                            cx + (float) Math.cos(needle) * 7f * u,
                            cy + 1 * u + (float) Math.sin(needle) * 7f * u,
                            stroke);
                    setFill(0xFFDC78);
                    c.drawCircle(cx, cy + 1 * u, 1.7f * u, fill);
                    setStroke(0xFFFFFF, 1f * u);
                    c.drawCircle(cx, cy + 1 * u, 1.7f * u, stroke);
                    break;
                }
                case 3: { // Sistema: engrenagem azul-aco com cubo
                    setStroke(0x8CB4E1, 3.4f * u);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        c.drawLine(cx + (float) Math.cos(a) * 6.6f * u,
                                cy + (float) Math.sin(a) * 6.6f * u,
                                cx + (float) Math.cos(a) * 9.6f * u,
                                cy + (float) Math.sin(a) * 9.6f * u, stroke);
                    }
                    setFill(0x5F91CD);
                    c.drawCircle(cx, cy, 7.2f * u, fill);
                    setFill(0xFFFFFF);
                    fill.setAlpha(Math.round(alpha() * 0.30f));
                    c.drawCircle(cx, cy - 2.4f * u, 5.2f * u, fill);
                    setStroke(0xD7EBFF, 1.4f * u);
                    c.drawCircle(cx, cy, 7.2f * u, stroke);
                    setFill(0x1C2846);
                    c.drawCircle(cx, cy, 3f * u, fill);
                    setStroke(0xE6F5FF, 1.3f * u);
                    c.drawCircle(cx, cy, 3f * u, stroke);
                    setFill(0xFFD264);
                    c.drawCircle(cx, cy, 1.1f * u, fill);
                    break;
                }
                case 4: { // Driver GPU: chip verde-azulado com pinos
                    setStroke(0x78EBC8, 1.9f * u);
                    for (int i = -1; i <= 1; i++) {
                        c.drawLine(cx + i * 5 * u, cy - 10f * u,
                                cx + i * 5 * u, cy - 6.8f * u, stroke);
                        c.drawLine(cx + i * 5 * u, cy + 6.8f * u,
                                cx + i * 5 * u, cy + 10f * u, stroke);
                        c.drawLine(cx - 10f * u, cy + i * 5 * u,
                                cx - 6.8f * u, cy + i * 5 * u, stroke);
                        c.drawLine(cx + 6.8f * u, cy + i * 5 * u,
                                cx + 10f * u, cy + i * 5 * u, stroke);
                    }
                    RectF chip = new RectF(cx - 6.8f * u, cy - 6.8f * u,
                            cx + 6.8f * u, cy + 6.8f * u);
                    setFill(0x126E5F);
                    c.drawRoundRect(chip, 2 * u, 2 * u, fill);
                    setFill(0xFFFFFF);
                    fill.setAlpha(Math.round(alpha() * 0.22f));
                    c.drawRoundRect(new RectF(chip.left, chip.top,
                            chip.right, cy - 1.4f * u), 2 * u, 2 * u, fill);
                    setStroke(0xAAFFE1, 1.5f * u);
                    c.drawRoundRect(chip, 2 * u, 2 * u, stroke);
                    RectF core = new RectF(cx - 3.4f * u, cy - 3.4f * u,
                            cx + 3.4f * u, cy + 3.4f * u);
                    setFill(0x1EC8A0);
                    c.drawRoundRect(core, 1.2f * u, 1.2f * u, fill);
                    setStroke(0xDCFFF0, 1.2f * u);
                    c.drawRoundRect(core, 1.2f * u, 1.2f * u, stroke);
                    setFill(0xFFF0AA);
                    c.drawCircle(cx, cy, 1.2f * u, fill);
                    break;
                }
                case 6: { // Conquistas: trofeu dourado estilo Xbox
                    setStroke(0xFFC24D, 2.2f * u);
                    c.drawArc(new RectF(cx - 10f * u, cy - 8f * u,
                            cx - 3f * u, cy + 1f * u), 90, 180, false, stroke);
                    c.drawArc(new RectF(cx + 3f * u, cy - 8f * u,
                            cx + 10f * u, cy + 1f * u), -90, 180, false, stroke);
                    p.moveTo(cx - 6.5f * u, cy - 9f * u);
                    p.lineTo(cx + 6.5f * u, cy - 9f * u);
                    p.lineTo(cx + 5f * u, cy + 1.5f * u);
                    p.lineTo(cx + 1.6f * u, cy + 4.5f * u);
                    p.lineTo(cx - 1.6f * u, cy + 4.5f * u);
                    p.lineTo(cx - 5f * u, cy + 1.5f * u);
                    p.close();
                    setFill(0xFFC24D);
                    c.drawPath(p, fill);
                    setFill(0xFFFFFF);
                    fill.setAlpha(Math.round(alpha() * 0.30f));
                    c.drawRoundRect(new RectF(cx - 6.5f * u, cy - 9f * u,
                            cx + 6.5f * u, cy - 5.5f * u),
                            1.5f * u, 1.5f * u, fill);
                    setFill(0xE09A28);
                    c.drawRect(cx - 1.4f * u, cy + 4.5f * u,
                            cx + 1.4f * u, cy + 7.5f * u, fill);
                    c.drawRoundRect(new RectF(cx - 5f * u, cy + 7.5f * u,
                            cx + 5f * u, cy + 9.5f * u),
                            1f * u, 1f * u, fill);
                    setFill(0x7F4A00);
                    c.drawCircle(cx, cy - 3.6f * u, 2f * u, fill);
                    break;
                }
                case 7: { // Logs: folha com linhas
                    setFill(0xFAFAF0);
                    c.drawRoundRect(new RectF(cx - 7f * u, cy - 9f * u,
                            cx + 7f * u, cy + 9f * u), 1.2f * u, 1.2f * u, fill);
                    setStroke(0xE11D2E, 1.5f * u);
                    for (int i = -1; i <= 1; i++) {
                        c.drawLine(cx - 4.5f * u, cy + i * 4f * u,
                                cx + 4.5f * u, cy + i * 4f * u, stroke);
                    }
                    break;
                }
                case 8: { // Creditos: estrela dourada
                    setFill(0xFFC24D);
                    p.reset();
                    for (int i = 0; i < 10; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 5;
                        float r = (i % 2 == 0 ? 9.5f : 4.2f) * u;
                        float x = cx + (float) Math.cos(a) * r;
                        float y = cy + (float) Math.sin(a) * r;
                        if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                    p.close();
                    c.drawPath(p, fill);
                    break;
                }
                default: { // Pasta do jogo: pasta ambar com folha
                    p.moveTo(cx - 10f * u, cy + 7.8f * u);
                    p.lineTo(cx - 10f * u, cy - 6.2f * u);
                    p.lineTo(cx - 3.4f * u, cy - 6.2f * u);
                    p.lineTo(cx - 1f * u, cy - 3.2f * u);
                    p.lineTo(cx + 10f * u, cy - 3.2f * u);
                    p.lineTo(cx + 10f * u, cy + 7.8f * u);
                    p.close();
                    setFill(0xFFB43C);
                    c.drawPath(p, fill);
                    setStroke(0xFFEBBE, 1.4f * u);
                    c.drawPath(p, stroke);
                    // Folha saindo da pasta.
                    setFill(0xFFFAF0);
                    c.drawRoundRect(new RectF(cx - 7.6f * u, cy - 4.6f * u,
                            cx + 7.6f * u, cy + 5.4f * u),
                            1 * u, 1 * u, fill);
                    // Tampa frontal mais escura, com filete de luz.
                    p.reset();
                    p.moveTo(cx - 10f * u, cy - 0.4f * u);
                    p.lineTo(cx + 10f * u, cy - 0.4f * u);
                    p.lineTo(cx + 8.6f * u, cy + 7.8f * u);
                    p.lineTo(cx - 8.6f * u, cy + 7.8f * u);
                    p.close();
                    setFill(0xF58C28);
                    c.drawPath(p, fill);
                    setStroke(0xFFEBBE, 1.4f * u);
                    c.drawPath(p, stroke);
                    setStroke(0xFFDCAA, 1.3f * u);
                    c.drawLine(cx - 5.8f * u, cy + 3.2f * u,
                            cx + 5.8f * u, cy + 3.2f * u, stroke);
                    break;
                }
            }
        }
    }
}
