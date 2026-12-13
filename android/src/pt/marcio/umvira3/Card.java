package pt.marcio.umvira3;

/**
 * Carta física de dupla face do Um! Vira: cada carta tem uma face do
 * Lado Claro e uma face do Lado Escuro. Modelo puro, sem Android.
 */
public final class Card {

    public enum Side {
        LIGHT("Lado Claro"), DARK("Lado Escuro");
        public final String label;
        Side(String label) { this.label = label; }
        public Side other() { return this == LIGHT ? DARK : LIGHT; }
    }

    public enum Color {
        RED("Vermelho", Side.LIGHT), YELLOW("Amarelo", Side.LIGHT),
        GREEN("Verde", Side.LIGHT), BLUE("Azul", Side.LIGHT),
        PINK("Rosa", Side.DARK), TEAL("Turquesa", Side.DARK),
        ORANGE("Laranja", Side.DARK), PURPLE("Roxo", Side.DARK);
        public final String label;
        public final Side side;
        Color(String label, Side side) { this.label = label; this.side = side; }
    }

    public enum Kind {
        NUMBER, DRAW_ONE, REVERSE, SKIP, FLIP,
        WILD, WILD_DRAW_TWO,               // Muda de Cor +2 só no Lado Claro
        DRAW_FIVE, SKIP_ALL, WILD_DRAW_COLOR // só Lado Escuro
    }

    /** Uma face de uma carta física. */
    public static final class Face {
        public final Side side;
        public final Color color; // null nas cartas Muda de Cor
        public final Kind kind;
        /** 1-9 para NUMBER; -1 para as restantes. */
        public final int value;

        public Face(Side side, Color color, Kind kind, int value) {
            this.side = side;
            this.color = color;
            this.kind = kind;
            this.value = value;
        }

        public boolean isWild() {
            return kind == Kind.WILD || kind == Kind.WILD_DRAW_TWO
                    || kind == Kind.WILD_DRAW_COLOR;
        }

        /** Muda de Cor com penalidade: só legal sem carta da cor em jogo. */
        public boolean isRestrictedWild() {
            return kind == Kind.WILD_DRAW_TWO || kind == Kind.WILD_DRAW_COLOR;
        }

        public boolean isAction() { return kind != Kind.NUMBER; }

        /** Pontos desta face, se a ronda terminar neste lado. */
        public int points() {
            switch (kind) {
                case NUMBER: return value;
                case DRAW_ONE: return 10;
                case DRAW_FIVE:
                case REVERSE:
                case SKIP:
                case FLIP: return 20;
                case SKIP_ALL: return 30;
                case WILD: return 40;
                case WILD_DRAW_TWO: return 50;
                case WILD_DRAW_COLOR: return 60;
                default: return 0;
            }
        }

        public String symbol() {
            switch (kind) {
                case NUMBER: return String.valueOf(value);
                case SKIP: return "⊘";
                case SKIP_ALL: return "⊘⊘";
                case REVERSE: return "⇄";
                case FLIP: return "⟳";
                case DRAW_ONE: return "+1";
                case DRAW_FIVE: return "+5";
                case WILD: return "✦";
                case WILD_DRAW_TWO: return "+2";
                case WILD_DRAW_COLOR: return "◎";
                default: return "?";
            }
        }

        public String name() {
            switch (kind) {
                case NUMBER: return value + " " + color.label;
                case SKIP: return "Saltar " + color.label;
                case SKIP_ALL: return "Saltar Todos " + color.label;
                case REVERSE: return "Inverter " + color.label;
                case FLIP: return "Vira " + color.label;
                case DRAW_ONE: return "+1 " + color.label;
                case DRAW_FIVE: return "+5 " + color.label;
                case WILD: return "Muda de Cor";
                case WILD_DRAW_TWO: return "Muda de Cor +2";
                case WILD_DRAW_COLOR: return "Muda de Cor e Compra";
                default: return "?";
            }
        }

        @Override public String toString() { return name(); }
    }

    private static int nextId = 1;

    public final int id;
    public final Face light;
    public final Face dark;

    public Card(Face light, Face dark) {
        this.id = nextId++;
        this.light = light;
        this.dark = dark;
    }

    public Face face(Side side) { return side == Side.LIGHT ? light : dark; }

    @Override public String toString() { return light + " / " + dark; }
}
