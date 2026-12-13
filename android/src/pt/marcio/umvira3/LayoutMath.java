package pt.marcio.umvira3;

/**
 * Geometria pura (em dp) das zonas que já deram problemas em ecrã real:
 * o diálogo "outro lado" de um adversário e a zona dos adversários na mesa.
 * Sem dependências Android, para poder ser testada na JVM.
 */
public final class LayoutMath {

    private LayoutMath() { }

    // ------------------------------------------------ diálogo do outro lado

    /** Altura reservada ao título + explicação, em dp. */
    public static final float PEEK_HEADER_DP = 118f;
    /** Altura reservada ao botão Fechar e margens, em dp. */
    public static final float PEEK_FOOTER_DP = 66f;
    /** Espaço entre cartas da grelha, em dp. */
    public static final float PEEK_GAP_DP = 8f;
    /** Margem lateral total dentro do painel, em dp. */
    public static final float PEEK_SIDE_PAD_DP = 36f;

    public static final class PeekGrid {
        public final int perRow;
        public final int rows;
        public final float cardW;
        public final float cardH;
        public final float gridH;
        public final float panelH;
        /** Quanto a grelha pode rolar (0 = cabe tudo sem rolar). */
        public final float maxScroll;

        PeekGrid(int perRow, int rows, float cardW, float cardH,
                 float gridH, float panelH, float maxScroll) {
            this.perRow = perRow;
            this.rows = rows;
            this.cardW = cardW;
            this.cardH = cardH;
            this.gridH = gridH;
            this.panelH = panelH;
            this.maxScroll = maxScroll;
        }
    }

    /**
     * Grelha do diálogo do outro lado: mostra TODAS as cartas.
     * A altura do painel cresce com o conteúdo até ao máximo do ecrã;
     * só rola quando a mão é tão grande que já não cabe.
     *
     * @param count     número de cartas na mão do adversário (>= 1)
     * @param panelWdp  largura do painel em dp
     * @param maxPanelHdp altura máxima do painel em dp
     */
    public static PeekGrid peekGrid(int count, float panelWdp, float maxPanelHdp) {
        int n = Math.max(1, count);
        int perRow = n <= 4 ? n : n <= 12 ? 4 : n <= 20 ? 5 : 6;
        float cardW = (panelWdp - PEEK_SIDE_PAD_DP - PEEK_GAP_DP * (perRow - 1)) / perRow;
        cardW = Math.min(cardW, 92f);
        float cardH = cardW * 1.45f;
        int rows = (n + perRow - 1) / perRow;
        float gridH = rows * cardH + (rows - 1) * PEEK_GAP_DP;
        float wanted = PEEK_HEADER_DP + gridH + PEEK_FOOTER_DP;
        float panelH = Math.min(wanted, maxPanelHdp);
        float visibleGridH = Math.max(0f, panelH - PEEK_HEADER_DP - PEEK_FOOTER_DP);
        float maxScroll = Math.max(0f, gridH - visibleGridH);
        return new PeekGrid(perRow, rows, cardW, cardH, gridH, panelH, maxScroll);
    }

    // ------------------------------------------------ zona dos adversários

    /** Baseline da legenda única "outro lado", em dp a partir do topo. */
    public static final float LEGEND_Y_DP = 104f;
    /** Topo da zona dos adversários (avatares), em dp. Abaixo das
     *  pílulas de pontuação, que terminam aos 88 dp. */
    public static final float OPPONENTS_TOP_DP = 112f;
    /** Fim das pílulas de pontuação, em dp. */
    public static final float SCORE_CHIPS_BOTTOM_DP = 88f;

    public static float avatarRadiusDp(int bots) {
        return bots >= 5 ? 16f : bots == 4 ? 18f : bots == 3 ? 20f : 22f;
    }

    public static float miniCardWDp(int bots) {
        return bots >= 5 ? 25f : bots == 4 ? 28f : bots == 3 ? 31f : bots == 2 ? 34f : 36f;
    }

    /** Fileiras de mini-cartas conforme o tamanho da mão. */
    public static int miniRows(int bots, int handSize) {
        if (handSize > 18) return 3;
        if ((bots >= 4 && handSize > 7) || handSize > 10) return 2;
        return 1;
    }

    /**
     * Fundo (em dp) da zona de um adversário: avatar + pílula nome/contagem
     * + leque de mini-cartas, empilhados sem sobreposição.
     */
    public static float opponentZoneBottomDp(int bots, int handSize) {
        float avatarD = avatarRadiusDp(bots) * 2f;
        float pillH = 24f;
        float cardW = miniCardWDp(bots);
        int rows = miniRows(bots, handSize);
        if (rows > 1) cardW *= 0.88f;
        float cardH = cardW * 1.45f;
        float fanH = cardH + (rows - 1) * cardH * 0.55f;
        return OPPONENTS_TOP_DP + avatarD + 5f + pillH + 6f + fanH;
    }
}
