package pt.marcio.umvira3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Motor de regras do Um! Vira (estilo Uno Flip): baralho físico de 112
 * cartas de dupla face, Lado Claro e Lado Escuro, sem empilhar penalidades.
 * Código puro Java, testável na JVM.
 *
 * Visibilidade fiel ao jogo físico: cada jogador vê o lado ativo da própria
 * mão e o lado INATIVO das mãos dos adversários (é esse lado que está virado
 * para ele). Ninguém vê o lado ativo das mãos alheias nem o lado inativo da
 * própria mão. Bots e sugestões só recebem essa informação pública através
 * de {@link PublicHand}/{@link #publicView}.
 */
public final class GameEngine {
    private GameEngine() { }

    public static final int DIFF_EASY = 0, DIFF_NORMAL = 1, DIFF_HARD = 2;

    public static Card.Color[] colorsOf(Card.Side side) {
        return side == Card.Side.LIGHT
                ? new Card.Color[]{Card.Color.RED, Card.Color.YELLOW, Card.Color.GREEN, Card.Color.BLUE}
                : new Card.Color[]{Card.Color.PINK, Card.Color.TEAL, Card.Color.ORANGE, Card.Color.PURPLE};
    }

    // ---------------------------------------------------------------- baralho

    private static List<Card.Face> lightFaces() {
        List<Card.Face> faces = new ArrayList<Card.Face>(112);
        for (Card.Color c : colorsOf(Card.Side.LIGHT)) {
            for (int v = 1; v <= 9; v++) {
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.NUMBER, v));
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.NUMBER, v));
            }
            for (int i = 0; i < 2; i++) {
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.DRAW_ONE, -1));
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.REVERSE, -1));
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.SKIP, -1));
                faces.add(new Card.Face(Card.Side.LIGHT, c, Card.Kind.FLIP, -1));
            }
        }
        for (int i = 0; i < 4; i++) {
            faces.add(new Card.Face(Card.Side.LIGHT, null, Card.Kind.WILD, -1));
            faces.add(new Card.Face(Card.Side.LIGHT, null, Card.Kind.WILD_DRAW_TWO, -1));
        }
        return faces;
    }

    private static List<Card.Face> darkFaces() {
        List<Card.Face> faces = new ArrayList<Card.Face>(112);
        for (Card.Color c : colorsOf(Card.Side.DARK)) {
            for (int v = 1; v <= 9; v++) {
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.NUMBER, v));
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.NUMBER, v));
            }
            for (int i = 0; i < 2; i++) {
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.DRAW_FIVE, -1));
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.REVERSE, -1));
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.SKIP_ALL, -1));
                faces.add(new Card.Face(Card.Side.DARK, c, Card.Kind.FLIP, -1));
            }
        }
        for (int i = 0; i < 4; i++) {
            faces.add(new Card.Face(Card.Side.DARK, null, Card.Kind.WILD, -1));
            faces.add(new Card.Face(Card.Side.DARK, null, Card.Kind.WILD_DRAW_COLOR, -1));
        }
        return faces;
    }

    /**
     * Baralho de 112 cartas físicas de dupla face, com contagens exatas dos
     * dois lados. Nota: o emparelhamento exato claro/escuro do baralho físico
     * não é publicado nas regras consultadas; aqui as faces escuras são
     * emparelhadas às claras com uma seed fixa, de forma determinística e
     * equilibrada.
     */
    public static List<Card> buildDeck() {
        List<Card.Face> light = lightFaces();
        List<Card.Face> dark = darkFaces();
        Collections.shuffle(dark, new Random(20261213L));
        List<Card> deck = new ArrayList<Card>(112);
        for (int i = 0; i < 112; i++) deck.add(new Card(light.get(i), dark.get(i)));
        return deck;
    }

    public static void shuffle(List<Card> cards, Random random) {
        Collections.shuffle(cards, random);
    }

    /**
     * Monte de compra esgotado: baralha os descartes exceto a carta do topo.
     * O lado ativo mantém-se (as cartas físicas são as mesmas).
     */
    public static int reshuffleDiscards(List<Card> drawPile, List<Card> discardPile, Random random) {
        if (discardPile.size() <= 1) return 0;
        Card top = discardPile.remove(discardPile.size() - 1);
        List<Card> recycled = new ArrayList<Card>(discardPile);
        discardPile.clear();
        discardPile.add(top);
        Collections.shuffle(recycled, random);
        drawPile.addAll(recycled);
        return recycled.size();
    }

    /**
     * Viragem: inverte a ordem do monte de descarte (a Vira jogada fica no
     * fundo e o novo topo é a carta que estava no fundo, agora com a outra
     * face) e do monte de compra. As mãos passam a jogar a outra face —
     * basta trocar o lado ativo.
     */
    public static void flipPiles(List<Card> drawPile, List<Card> discardPile) {
        Collections.reverse(drawPile);
        Collections.reverse(discardPile);
    }

    // ---------------------------------------------------------------- regras base

    /**
     * Uma face é jogável se combinar por cor, número ou símbolo com o topo.
     * A carta Vira é especial: só por cor correspondente ou sobre outra Vira.
     * Muda de Cor joga-se sempre.
     */
    public static boolean isPlayable(Card.Face face, Card.Face top, Card.Color currentColor) {
        if (face.isWild()) return true;
        if (face.color == currentColor) return true;
        if (top == null) return true;
        if (face.kind == Card.Kind.FLIP) return top.kind == Card.Kind.FLIP;
        if (face.kind == Card.Kind.NUMBER && top.kind == Card.Kind.NUMBER) {
            return face.value == top.value;
        }
        return face.kind == top.kind && face.kind != Card.Kind.NUMBER;
    }

    public static boolean isPlayable(Card card, Card.Side side, Card.Face top, Card.Color currentColor) {
        return isPlayable(card.face(side), top, currentColor);
    }

    public static List<Card> playableCards(List<Card> hand, Card.Side side,
                                           Card.Face top, Card.Color currentColor) {
        List<Card> out = new ArrayList<Card>();
        for (Card c : hand) if (isPlayable(c, side, top, currentColor)) out.add(c);
        return out;
    }

    public static boolean hasColor(List<Card> hand, Card.Side side, Card.Color color) {
        for (Card c : hand) if (c.face(side).color == color) return true;
        return false;
    }

    /**
     * Muda de Cor +2 (claro) e Muda de Cor e Compra (escuro) só são legais
     * se o jogador não tiver nenhuma carta da cor em jogo no lado ativo.
     * {@code hand} deve ser a mão antes de jogar (pode incluir a própria).
     */
    public static boolean isLegalRestrictedWild(List<Card> hand, Card card,
                                                Card.Side side, Card.Color currentColor) {
        for (Card c : hand) {
            if (c.id != card.id && c.face(side).color == currentColor) return false;
        }
        return true;
    }

    public static int handPoints(List<Card> hand, Card.Side side) {
        int total = 0;
        for (Card c : hand) total += c.face(side).points();
        return total;
    }

    public static int nextIndex(int current, int direction, int steps, int players) {
        int idx = (current + direction * steps) % players;
        if (idx < 0) idx += players;
        return idx;
    }

    /** Resultado de jogar uma carta: quem joga a seguir e penalidades fixas. */
    public static final class Effect {
        public int nextPlayer;
        public int newDirection;
        public int victim = -1;     // quem compra, ou -1
        public int victimDraw = 0;  // quantas cartas compra (penalidade fixa)
        public boolean victimSkips = false;
    }

    public static Effect effectOf(Card.Face face, int current, int direction, int players) {
        Effect e = new Effect();
        e.newDirection = direction;
        switch (face.kind) {
            case SKIP:
                e.nextPlayer = nextIndex(current, direction, 2, players);
                break;
            case SKIP_ALL:
                // Todos os outros perdem a vez: joga outra vez.
                e.nextPlayer = current;
                break;
            case REVERSE:
                if (players == 2) {
                    // Convenção das outras apps: a dois, Inverter = Saltar.
                    e.nextPlayer = current;
                } else {
                    e.newDirection = -direction;
                    e.nextPlayer = nextIndex(current, e.newDirection, 1, players);
                }
                break;
            case DRAW_ONE:
            case DRAW_FIVE:
                e.victim = nextIndex(current, direction, 1, players);
                e.victimDraw = face.kind == Card.Kind.DRAW_ONE ? 1 : 5;
                e.victimSkips = true;
                e.nextPlayer = nextIndex(current, direction, 2, players);
                break;
            default:
                // NUMBER, WILD, FLIP e Muda de Cor com penalidade (desafio à parte)
                e.nextPlayer = nextIndex(current, direction, 1, players);
                break;
        }
        return e;
    }

    public static Card.Color dominantColor(List<Card> hand, Card.Side side) {
        Card.Color best = colorsOf(side)[0];
        int bestCount = -1;
        for (Card.Color c : colorsOf(side)) {
            int n = 0;
            for (Card card : hand) if (card.face(side).color == c) n++;
            if (n > bestCount) { bestCount = n; best = c; }
        }
        return best;
    }

    public static void sortHand(List<Card> hand, final Card.Side side) {
        Collections.sort(hand, new Comparator<Card>() {
            @Override public int compare(Card a, Card b) {
                Card.Face fa = a.face(side), fb = b.face(side);
                int ca = colorOrder(fa.color), cb = colorOrder(fb.color);
                if (ca != cb) return ca - cb;
                int ka = kindOrder(fa.kind), kb = kindOrder(fb.kind);
                if (ka != kb) return ka - kb;
                return fa.value - fb.value;
            }
        });
    }

    private static int colorOrder(Card.Color c) {
        if (c == null) return 8;
        return c.ordinal();
    }

    private static int kindOrder(Card.Kind k) {
        switch (k) {
            case NUMBER: return 0;
            case DRAW_ONE: return 1;
            case DRAW_FIVE: return 2;
            case SKIP: return 3;
            case SKIP_ALL: return 4;
            case REVERSE: return 5;
            case FLIP: return 6;
            case WILD: return 7;
            case WILD_DRAW_TWO: return 8;
            default: return 9;
        }
    }

    // ------------------------------------------------- informação pública

    /**
     * O que um jogador pode ver da mão de um adversário: nome, nº de cartas
     * e as faces do lado inativo (as que estão viradas para ele). Nunca
     * contém faces do lado ativo alheio nem da própria mão do observador.
     */
    public static final class PublicHand {
        public final String name;
        public final int handSize;
        public final List<Card.Face> visibleFaces;
        public final boolean nextToPlay;

        public PublicHand(String name, List<Card.Face> visibleFaces, boolean nextToPlay) {
            this.name = name;
            this.visibleFaces = Collections.unmodifiableList(
                    new ArrayList<Card.Face>(visibleFaces));
            this.handSize = visibleFaces.size();
            this.nextToPlay = nextToPlay;
        }
    }

    /** Faces do lado inativo de uma mão, tal como os adversários as veem. */
    public static List<Card.Face> inactiveFacesOf(List<Card> hand, Card.Side activeSide) {
        List<Card.Face> out = new ArrayList<Card.Face>(hand.size());
        for (Card c : hand) out.add(c.face(activeSide.other()));
        return out;
    }

    /**
     * Vista pública para {@code viewer}: uma {@link PublicHand} por cada
     * outro jogador, só com as faces inativas. O próprio observador fica de
     * fora — ele não vê o lado inativo das suas cartas.
     */
    public static List<PublicHand> publicView(List<List<Card>> hands, List<String> names,
                                              int viewer, Card.Side activeSide, int nextPlayer) {
        List<PublicHand> out = new ArrayList<PublicHand>();
        for (int i = 0; i < hands.size(); i++) {
            if (i == viewer) continue;
            out.add(new PublicHand(names.get(i),
                    inactiveFacesOf(hands.get(i), activeSide), i == nextPlayer));
        }
        return out;
    }

    /** Força de uma face se o jogo virar para o lado dela. */
    public static double facePower(Card.Face face) {
        switch (face.kind) {
            case NUMBER: return face.value * 0.7;
            case DRAW_ONE: return 20;
            case REVERSE:
            case SKIP: return 24;
            case FLIP: return 28;
            case WILD: return 38;
            case WILD_DRAW_TWO: return 48;
            case SKIP_ALL: return 54;
            case DRAW_FIVE: return 58;
            case WILD_DRAW_COLOR: return 64;
            default: return 0;
        }
    }

    /**
     * Força estimada de uma mão visível do outro lado: cartas fortes contam
     * muito e mãos pequenas com cartas fortes são especialmente perigosas
     * (ficam perto de ganhar logo após a viragem).
     */
    public static double inactivePower(List<Card.Face> faces) {
        if (faces == null || faces.isEmpty()) return 0;
        double sum = 0;
        for (Card.Face f : faces) sum += facePower(f);
        double power = sum / Math.sqrt(faces.size());
        if (faces.size() <= 2) power += 12;
        else if (faces.size() == 3) power += 6;
        return power;
    }

    /** Adversário cuja mão do outro lado é mais forte, ou null. */
    public static PublicHand strongestOpponent(List<PublicHand> opponents) {
        PublicHand best = null;
        double bestPower = -1;
        if (opponents != null) {
            for (PublicHand p : opponents) {
                double power = inactivePower(p.visibleFaces);
                if (power > bestPower) { bestPower = power; best = p; }
            }
        }
        return best;
    }

    /** Virar é perigoso se algum adversário ficar com mão forte do outro lado. */
    public static boolean flipIsDangerous(List<PublicHand> opponents) {
        PublicHand strongest = strongestOpponent(opponents);
        if (strongest == null) return false;
        double power = inactivePower(strongest.visibleFaces);
        return power >= 55 || (strongest.handSize <= 3 && power >= 45);
    }

    /** Quanto o jogador valoriza a informação do outro lado, por dificuldade. */
    private static double publicInfoFactor(int difficulty) {
        return difficulty == DIFF_EASY ? 0.15 : difficulty == DIFF_NORMAL ? 0.65 : 1.0;
    }

    /**
     * Ajuste à pontuação de jogar uma Vira conforme o que se vê do outro
     * lado das mãos adversárias: penaliza virar para mãos fortes e premeia
     * virar quando os adversários ficam fracos.
     */
    static double flipPublicAdjustment(List<PublicHand> opponents, int difficulty) {
        PublicHand strongest = strongestOpponent(opponents);
        if (strongest == null) return 0;
        double power = inactivePower(strongest.visibleFaces);
        double adj = (32 - power) * 1.5;
        if (adj < -95) adj = -95;
        if (adj > 35) adj = 35;
        return adj * publicInfoFactor(difficulty);
    }

    /** Descreve as cartas fortes visíveis de um adversário, ex. "um +5 Rosa e um Saltar Todos Roxo". */
    static String describeStrongFaces(PublicHand opponent) {
        List<Card.Face> strong = new ArrayList<Card.Face>();
        for (Card.Face f : opponent.visibleFaces) {
            if (facePower(f) >= 48) strong.add(f);
        }
        Collections.sort(strong, new Comparator<Card.Face>() {
            @Override public int compare(Card.Face a, Card.Face b) {
                return Double.compare(facePower(b), facePower(a));
            }
        });
        if (strong.isEmpty()) return "uma mão forte no outro lado";
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(2, strong.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append(" e ");
            sb.append("um ").append(strong.get(i).name());
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- sugestões / IA

    public static final class Suggestion {
        public Card card;        // null => comprar
        public String reason;
    }

    /**
     * Pontua uma carta jogável (maior = melhor) olhando para o lado ativo da
     * própria mão e informação pública: nº de cartas do seguinte e o lado
     * inativo visível das mãos adversárias ({@code opponents}, pode ser null).
     */
    static double scoreCard(Card card, List<Card> hand, Card.Side side, Card.Face top,
                            Card.Color currentColor, int nextHandSize, int difficulty,
                            List<PublicHand> opponents) {
        Card.Face face = card.face(side);
        double score = face.points(); // livrar-se de pontos altos
        int sameColor = 0;
        for (Card c : hand) if (c.face(side).color == face.color && c.id != card.id) sameColor++;
        if (!face.isWild()) score += sameColor * 4; // manter cor dominante

        boolean nextIsDangerous = nextHandSize <= 2;
        int playableCount = playableCards(hand, side, top, currentColor).size();
        switch (face.kind) {
            case SKIP:
            case REVERSE:
                score += nextIsDangerous ? 45 : 14;
                break;
            case SKIP_ALL:
                score += nextIsDangerous ? 65 : 34; // joga outra vez
                break;
            case DRAW_ONE:
                score += nextIsDangerous ? 40 : 18;
                break;
            case DRAW_FIVE:
                score += nextIsDangerous ? 75 : 40;
                break;
            case FLIP:
                // Virar vale mais com mão fraca neste lado ou adversário
                // perto de ganhar (muda-lhe a mão toda); guardar se a mão
                // está forte e há muitas jogáveis.
                if (playableCount <= 1) score += 38;
                else if (playableCount >= 4) score -= 26;
                if (nextIsDangerous) score += 42;
                if (hand.size() <= 2) score += 18;
                if (side == Card.Side.DARK) score += 6; // fugir do lado brutal
                // Informação pública do outro lado: não vires para dar uma
                // mão forte a um adversário; vira se eles ficam fracos.
                score += flipPublicAdjustment(opponents, difficulty);
                break;
            case WILD:
                score -= difficulty == DIFF_HARD ? 42 : 28;
                if (hand.size() <= 2) score += 30;
                break;
            case WILD_DRAW_TWO:
            case WILD_DRAW_COLOR:
                score -= difficulty == DIFF_HARD ? 55 : 36;
                if (nextIsDangerous) score += 60;
                if (hand.size() <= 2) score += 35;
                if (!isLegalRestrictedWild(hand, card, side, currentColor)) score -= 80;
                break;
            default:
                break;
        }
        if (hand.size() == 1) score += 1000; // ganhar já
        return score;
    }

    public static Suggestion suggest(List<Card> hand, Card.Side side, Card.Face top,
                                     Card.Color currentColor, int nextHandSize) {
        return suggest(hand, side, top, currentColor, nextHandSize, null);
    }

    /**
     * Sugestão para o humano, usando o lado inativo visível dos adversários
     * ({@code opponents}). Nunca usa o lado inativo das cartas dele.
     */
    public static Suggestion suggest(List<Card> hand, Card.Side side, Card.Face top,
                                     Card.Color currentColor, int nextHandSize,
                                     List<PublicHand> opponents) {
        Suggestion s = new Suggestion();
        List<Card> playable = playableCards(hand, side, top, currentColor);
        if (playable.isEmpty()) {
            s.card = null;
            s.reason = "Não tens carta jogável no " + side.label + ": compra uma carta do monte.";
            return s;
        }
        Card best = null;
        double bestScore = -1e9;
        for (Card c : playable) {
            double sc = scoreCard(c, hand, side, top, currentColor, nextHandSize,
                    DIFF_HARD, opponents);
            if (sc > bestScore) { bestScore = sc; best = c; }
        }
        boolean flipPlayable = false;
        for (Card c : playable) {
            if (c.face(side).kind == Card.Kind.FLIP) flipPlayable = true;
        }
        boolean dangerous = flipPlayable && flipIsDangerous(opponents) && hand.size() > 1;
        if (dangerous) {
            PublicHand strongest = strongestOpponent(opponents);
            String warning = "Não vires agora: " + strongest.name + " ficaria com "
                    + describeStrongFaces(strongest) + " no " + side.other().label + ".";
            if (best.face(side).kind == Card.Kind.FLIP) {
                // A Vira era a melhor jogada sem esta informação: escolhe a
                // melhor alternativa, ou compra se só houver a Vira.
                Card alt = null;
                double altScore = -1e9;
                for (Card c : playable) {
                    if (c.face(side).kind == Card.Kind.FLIP) continue;
                    double sc = scoreCard(c, hand, side, top, currentColor, nextHandSize,
                            DIFF_HARD, opponents);
                    if (sc > altScore) { altScore = sc; alt = c; }
                }
                if (alt == null) {
                    s.card = null;
                    s.reason = warning + " Compra uma carta e espera por melhor altura.";
                    return s;
                }
                s.card = alt;
                s.reason = warning + " Joga antes " + alt.face(side).name() + ".";
                return s;
            }
            s.card = best;
            s.reason = explain(best, hand, side, top, currentColor, nextHandSize, opponents)
                    + " " + warning;
            return s;
        }
        s.card = best;
        s.reason = explain(best, hand, side, top, currentColor, nextHandSize, opponents);
        return s;
    }

    private static String explain(Card card, List<Card> hand, Card.Side side, Card.Face top,
                                  Card.Color currentColor, int nextHandSize,
                                  List<PublicHand> opponents) {
        if (hand.size() == 1) return "É a tua última carta — joga e vence a ronda!";
        Card.Face face = card.face(side);
        switch (face.kind) {
            case DRAW_ONE:
                return nextHandSize <= 2
                        ? "O próximo tem poucas cartas: o +1 trava-o e faz-lhe comprar 1."
                        : "O +1 faz o próximo comprar 1 e perder a vez.";
            case DRAW_FIVE:
                return nextHandSize <= 2
                        ? "O próximo está quase a ganhar: o +5 enterra-o com 5 cartas!"
                        : "O +5 é a carta mais pesada do Lado Escuro: o próximo compra 5 e perde a vez.";
            case SKIP:
                return nextHandSize <= 2
                        ? "Salta a vez de quem está quase a ganhar."
                        : "Saltar tira a vez ao próximo e livra-te de 20 pontos.";
            case SKIP_ALL:
                return "Saltar Todos: ninguém joga a não seres tu — jogas outra vez já.";
            case REVERSE:
                return "Inverter muda o sentido e pode afastar o perigo de quem tem poucas cartas.";
            case FLIP: {
                int playableCount = playableCards(hand, side, top, currentColor).size();
                PublicHand strongest = strongestOpponent(opponents);
                if (strongest != null && inactivePower(strongest.visibleFaces) < 25) {
                    return "Vira: pelo que se vê do outro lado, os adversários ficam com "
                            + "mãos fracas no " + side.other().label + ".";
                }
                if (nextHandSize <= 2) {
                    return "Vira tudo! O próximo tem poucas cartas — ao virar, a mão dele muda "
                            + "completamente e pode ficar sem jogada.";
                }
                if (playableCount <= 1) {
                    return "A tua mão está fraca no " + side.label + ": vira para o "
                            + side.other().label + " e recomeça com outras cartas.";
                }
                return "Virar troca o lado de toda a gente. Guarda a Vira se a tua mão "
                        + "estiver forte neste lado; usa-a para baralhar o jogo.";
            }
            case WILD:
                return "Muda para " + dominantColor(hand, side).label
                        + ", a cor que mais tens neste lado da mão.";
            case WILD_DRAW_TWO:
            case WILD_DRAW_COLOR: {
                String nome = face.kind == Card.Kind.WILD_DRAW_TWO
                        ? "Muda de Cor +2" : "Muda de Cor e Compra";
                if (!isLegalRestrictedWild(hand, card, side, currentColor)) {
                    return "Cuidado: tens carta da cor em jogo, por isso esta " + nome
                            + " pode ser desafiada. Só a jogues se aceitares o risco.";
                }
                return face.kind == Card.Kind.WILD_DRAW_TWO
                        ? "É legal agora e o próximo compra 2. Escolhe "
                                + dominantColor(hand, side).label + "."
                        : "É legal agora: escolhe " + dominantColor(hand, side).label
                                + " e o próximo compra até sair essa cor!";
            }
            default:
                if (face.points() >= 8) {
                    return "Livra-te de uma carta de muitos pontos (" + face.points()
                            + ") enquanto podes jogá-la.";
                }
                return "Mantém a cor " + face.color.label + ", onde tens mais cartas para seguir.";
        }
    }

    public static Card botChoose(List<Card> hand, Card.Side side, Card.Face top,
                                 Card.Color currentColor, int nextHandSize,
                                 int difficulty, Random random) {
        return botChoose(hand, side, top, currentColor, nextHandSize, difficulty, random, null);
    }

    /**
     * Escolha do bot. Devolve null se decidir comprar. Vê o lado ativo da
     * própria mão e a informação pública do Flip: o lado inativo das mãos
     * dos outros ({@code opponents}). Fácil usa-a pouco, Difícil usa-a bem.
     */
    public static Card botChoose(List<Card> hand, Card.Side side, Card.Face top,
                                 Card.Color currentColor, int nextHandSize,
                                 int difficulty, Random random,
                                 List<PublicHand> opponents) {
        List<Card> playable = playableCards(hand, side, top, currentColor);
        if (playable.isEmpty()) return null;
        if (difficulty == DIFF_EASY && random.nextDouble() >= 0.15) {
            // Fácil joga quase ao acaso e raramente repara no outro lado.
            if (random.nextDouble() < 0.12 && hand.size() > 1) return null;
            return playable.get(random.nextInt(playable.size()));
        }
        Card best = null;
        double bestScore = -1e9;
        for (Card c : playable) {
            double sc = scoreCard(c, hand, side, top, currentColor, nextHandSize,
                    difficulty, opponents);
            sc += random.nextDouble() * (difficulty == DIFF_HARD ? 4 : 12);
            if (c.face(side).isRestrictedWild()
                    && !isLegalRestrictedWild(hand, c, side, currentColor)
                    && playable.size() > 1) {
                sc -= 220; // evita desafio salvo desespero
            }
            if (sc > bestScore) { bestScore = sc; best = c; }
        }
        return best;
    }

    public static Card.Color botChooseColor(List<Card> handAfterPlay, Card.Side side,
                                            int difficulty, Random random) {
        return botChooseColor(handAfterPlay, side, difficulty, random, null);
    }

    /**
     * Escolha de cor do bot. {@code knownOpponentFaces} são faces adversárias
     * que o bot viu legitimamente e que pertencem a este lado — na prática,
     * as que estavam visíveis do outro lado antes de uma viragem e que agora
     * são o lado ativo deles. O bot evita cores que o seguinte tem muitas.
     * Faces de outro lado são ignoradas (não dizem nada sobre este lado).
     */
    public static Card.Color botChooseColor(List<Card> handAfterPlay, Card.Side side,
                                            int difficulty, Random random,
                                            List<PublicHand> knownOpponentFaces) {
        if (difficulty == DIFF_EASY && random.nextDouble() < 0.4) {
            Card.Color[] colors = colorsOf(side);
            return colors[random.nextInt(colors.length)];
        }
        double factor = publicInfoFactor(difficulty);
        Card.Color best = colorsOf(side)[0];
        double bestScore = -1e9;
        for (Card.Color candidate : colorsOf(side)) {
            int own = 0;
            for (Card c : handAfterPlay) if (c.face(side).color == candidate) own++;
            double score = own * 14;
            if (knownOpponentFaces != null) {
                for (PublicHand opponent : knownOpponentFaces) {
                    int matches = 0;
                    for (Card.Face f : opponent.visibleFaces) {
                        if (f.color == candidate) matches++;
                    }
                    score -= matches * (opponent.nextToPlay ? 10 : 4) * factor;
                }
            }
            if (score > bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }

    /** Probabilidade de o bot desafiar, conforme dificuldade e suspeita pública (0..1). */
    public static boolean botShouldChallenge(int difficulty, double publicSuspicion, Random random) {
        double base = difficulty == DIFF_EASY ? 0.20 : difficulty == DIFF_NORMAL ? 0.45 : 0.65;
        double p = Math.min(0.95, base + publicSuspicion * 0.35);
        return random.nextDouble() < p;
    }

    public static boolean botCatchesUno(int difficulty, Random random) {
        double p = difficulty == DIFF_EASY ? 0.25 : difficulty == DIFF_NORMAL ? 0.60 : 0.90;
        return random.nextDouble() < p;
    }

    public static boolean botForgetsUno(int difficulty, Random random) {
        double p = difficulty == DIFF_EASY ? 0.35 : difficulty == DIFF_NORMAL ? 0.15 : 0.05;
        return random.nextDouble() < p;
    }
}
