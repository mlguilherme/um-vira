package pt.marcio.umvira3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Testes JVM do motor do Um! Vira. Sai com erro se algo falhar. */
public final class TestMain {
    private static int checks = 0;

    private static void check(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError("FALHOU: " + msg);
    }

    private static Card card(Card.Face light, Card.Face dark) {
        return new Card(light, dark);
    }

    private static Card.Face lf(Card.Color c, Card.Kind k, int v) {
        return new Card.Face(Card.Side.LIGHT, c, k, v);
    }

    private static Card.Face df(Card.Color c, Card.Kind k, int v) {
        return new Card.Face(Card.Side.DARK, c, k, v);
    }

    private static Card filler() {
        return card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(Card.Color.PINK, Card.Kind.NUMBER, 3));
    }

    public static void main(String[] args) {
        testDeck();
        testMatching();
        testFlipPiles();
        testEffects();
        testRestrictedWilds();
        testDrawUntilColorLogic();
        testPoints();
        testReshuffle();
        testSuggestionsAndBots();
        testPublicVisibility();
        testLayout();
        System.out.println("Testes Um! Vira: TODOS PASSARAM (" + checks + " verificações).");
    }

    private static void testDeck() {
        List<Card> deck = GameEngine.buildDeck();
        check(deck.size() == 112, "baralho tem 112 cartas físicas");
        // contagens exatas dos dois lados
        for (Card.Side side : Card.Side.values()) {
            int numbers = 0, wild = 0;
            for (Card c : deck) {
                Card.Face f = c.face(side);
                check(f.side == side, "face pertence ao lado certo");
                if (f.kind == Card.Kind.NUMBER) {
                    numbers++;
                    check(f.value >= 1 && f.value <= 9, "sem zeros, números 1-9");
                }
                if (f.kind == Card.Kind.WILD) wild++;
                check(f.color == null || f.color.side == side, "cor pertence ao lado");
            }
            check(numbers == 72, side + ": 72 números");
            check(wild == 4, side + ": 4 Muda de Cor");
            for (Card.Color col : GameEngine.colorsOf(side)) {
                int[] byValue = new int[10];
                int draw = 0, rev = 0, skipKind = 0, flip = 0;
                for (Card c : deck) {
                    Card.Face f = c.face(side);
                    if (f.color != col) continue;
                    switch (f.kind) {
                        case NUMBER: byValue[f.value]++; break;
                        case DRAW_ONE: case DRAW_FIVE: draw++; break;
                        case REVERSE: rev++; break;
                        case SKIP: case SKIP_ALL: skipKind++; break;
                        case FLIP: flip++; break;
                        default: break;
                    }
                }
                for (int v = 1; v <= 9; v++) {
                    check(byValue[v] == 2, side + " " + col + " número " + v + " x2");
                }
                check(draw == 2, side + " " + col + " comprar x2");
                check(rev == 2, side + " " + col + " Inverter x2");
                check(skipKind == 2, side + " " + col + " Saltar(/Todos) x2");
                check(flip == 2, side + " " + col + " Vira x2");
            }
        }
        int wd2 = 0, wdc = 0, d1 = 0, d5 = 0, skip = 0, skipAll = 0;
        for (Card c : deck) {
            if (c.light.kind == Card.Kind.WILD_DRAW_TWO) wd2++;
            if (c.dark.kind == Card.Kind.WILD_DRAW_COLOR) wdc++;
            if (c.light.kind == Card.Kind.DRAW_ONE) d1++;
            if (c.dark.kind == Card.Kind.DRAW_FIVE) d5++;
            if (c.light.kind == Card.Kind.SKIP) skip++;
            if (c.dark.kind == Card.Kind.SKIP_ALL) skipAll++;
            // tipos exclusivos não vazam para o outro lado
            check(c.light.kind != Card.Kind.DRAW_FIVE
                    && c.light.kind != Card.Kind.SKIP_ALL
                    && c.light.kind != Card.Kind.WILD_DRAW_COLOR, "claro sem tipos escuros");
            check(c.dark.kind != Card.Kind.DRAW_ONE
                    && c.dark.kind != Card.Kind.SKIP
                    && c.dark.kind != Card.Kind.WILD_DRAW_TWO, "escuro sem tipos claros");
        }
        check(wd2 == 4 && wdc == 4, "4 Muda de Cor +2 e 4 e Compra");
        check(d1 == 8 && d5 == 8, "8x +1 e 8x +5");
        check(skip == 8 && skipAll == 8, "8x Saltar e 8x Saltar Todos");
        // emparelhamento determinístico
        List<Card> deck2 = GameEngine.buildDeck();
        for (int i = 0; i < 112; i++) {
            check(deck.get(i).light.name().equals(deck2.get(i).light.name())
                    && deck.get(i).dark.name().equals(deck2.get(i).dark.name()),
                    "emparelhamento determinístico");
        }
    }

    private static void testMatching() {
        // Lado Claro
        Card.Face top = lf(Card.Color.BLUE, Card.Kind.NUMBER, 5);
        check(GameEngine.isPlayable(lf(Card.Color.BLUE, Card.Kind.NUMBER, 9), top, Card.Color.BLUE),
                "cor igual joga");
        check(GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.NUMBER, 5), top, Card.Color.BLUE),
                "número igual joga");
        check(!GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.NUMBER, 9), top, Card.Color.BLUE),
                "sem combinação não joga");
        check(GameEngine.isPlayable(lf(null, Card.Kind.WILD, -1), top, Card.Color.BLUE),
                "Muda de Cor joga sempre");
        check(GameEngine.isPlayable(lf(null, Card.Kind.WILD_DRAW_TWO, -1), top, Card.Color.BLUE),
                "Muda de Cor +2 joga sempre (legalidade à parte)");
        // símbolo igual
        Card.Face topSkip = lf(Card.Color.GREEN, Card.Kind.SKIP, -1);
        check(GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.SKIP, -1), topSkip, Card.Color.GREEN),
                "símbolo Saltar combina");
        check(!GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.REVERSE, -1), topSkip, Card.Color.GREEN),
                "símbolo diferente não combina");
        // Vira: só cor ou sobre Vira
        check(GameEngine.isPlayable(lf(Card.Color.BLUE, Card.Kind.FLIP, -1), top, Card.Color.BLUE),
                "Vira da cor em jogo joga");
        check(!GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.FLIP, -1), top, Card.Color.BLUE),
                "Vira de outra cor não joga sobre número");
        Card.Face topFlip = lf(Card.Color.GREEN, Card.Kind.FLIP, -1);
        check(GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.FLIP, -1), topFlip, Card.Color.GREEN),
                "Vira sobre Vira joga");
        check(!GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.SKIP, -1), topFlip, Card.Color.GREEN),
                "Saltar não combina com Vira por símbolo");
        check(GameEngine.isPlayable(lf(Card.Color.GREEN, Card.Kind.SKIP, -1), topFlip, Card.Color.GREEN),
                "cor combina sobre Vira");
        // cor escolhida manda sobre a cor impressa do topo wild
        Card.Face topWild = lf(null, Card.Kind.WILD, -1);
        check(GameEngine.isPlayable(lf(Card.Color.YELLOW, Card.Kind.NUMBER, 2), topWild, Card.Color.YELLOW),
                "cor escolhida joga");
        check(!GameEngine.isPlayable(lf(Card.Color.RED, Card.Kind.NUMBER, 2), topWild, Card.Color.YELLOW),
                "outra cor não joga sobre wild");
        // Lado Escuro
        Card.Face dTop = df(Card.Color.PURPLE, Card.Kind.DRAW_FIVE, -1);
        check(GameEngine.isPlayable(df(Card.Color.PINK, Card.Kind.DRAW_FIVE, -1), dTop, Card.Color.PURPLE),
                "+5 combina com +5");
        check(GameEngine.isPlayable(df(Card.Color.PURPLE, Card.Kind.NUMBER, 1), dTop, Card.Color.PURPLE),
                "roxo combina");
        check(!GameEngine.isPlayable(df(Card.Color.TEAL, Card.Kind.SKIP_ALL, -1), dTop, Card.Color.PURPLE),
                "Saltar Todos turquesa não combina com +5 roxo");
        check(GameEngine.isPlayable(df(null, Card.Kind.WILD_DRAW_COLOR, -1), dTop, Card.Color.PURPLE),
                "Muda de Cor e Compra joga sempre");
        check(GameEngine.isPlayable(df(Card.Color.PURPLE, Card.Kind.FLIP, -1), dTop, Card.Color.PURPLE),
                "Vira escura da cor joga");
        check(!GameEngine.isPlayable(df(Card.Color.ORANGE, Card.Kind.FLIP, -1), dTop, Card.Color.PURPLE),
                "Vira escura de outra cor não joga");
    }

    private static void testFlipPiles() {
        List<Card> draw = new ArrayList<Card>();
        List<Card> discard = new ArrayList<Card>();
        Card a = filler(), b = filler(), c = filler(), d = filler(), e = filler();
        draw.add(a); draw.add(b); draw.add(c);       // topo de compra = c
        discard.add(d); discard.add(e);              // fundo d, topo e (a Vira)
        GameEngine.flipPiles(draw, discard);
        check(discard.get(discard.size() - 1) == d, "novo topo do descarte é o antigo fundo");
        check(discard.get(0) == e, "Vira jogada fica no fundo");
        check(draw.get(draw.size() - 1) == a, "topo de compra passa a ser o antigo fundo");
        check(draw.get(0) == c, "ordem de compra invertida");
        // virar outra vez repõe
        GameEngine.flipPiles(draw, discard);
        check(discard.get(discard.size() - 1) == e && draw.get(draw.size() - 1) == c,
                "dupla viragem repõe montes");
        // faces das mãos trocam com o lado
        Card dual = card(lf(Card.Color.RED, Card.Kind.NUMBER, 7),
                df(Card.Color.PURPLE, Card.Kind.DRAW_FIVE, -1));
        check(dual.face(Card.Side.LIGHT).kind == Card.Kind.NUMBER, "face clara");
        check(dual.face(Card.Side.DARK).kind == Card.Kind.DRAW_FIVE, "face escura");
        check(Card.Side.LIGHT.other() == Card.Side.DARK
                && Card.Side.DARK.other() == Card.Side.LIGHT, "other()");
    }

    private static void testEffects() {
        // 4 jogadores, sentido +1, atual 0
        GameEngine.Effect e;
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.SKIP, -1), 0, 1, 4);
        check(e.nextPlayer == 2, "Saltar salta o seguinte");
        e = GameEngine.effectOf(df(Card.Color.PINK, Card.Kind.SKIP_ALL, -1), 0, 1, 4);
        check(e.nextPlayer == 0, "Saltar Todos joga outra vez");
        e = GameEngine.effectOf(df(Card.Color.PINK, Card.Kind.SKIP_ALL, -1), 2, -1, 6);
        check(e.nextPlayer == 2, "Saltar Todos em qualquer sentido");
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.REVERSE, -1), 0, 1, 4);
        check(e.newDirection == -1 && e.nextPlayer == 3, "Inverter muda sentido");
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.REVERSE, -1), 0, 1, 2);
        check(e.nextPlayer == 0, "Inverter a 2 = Saltar");
        e = GameEngine.effectOf(df(Card.Color.TEAL, Card.Kind.REVERSE, -1), 1, -1, 2);
        check(e.nextPlayer == 1, "Inverter escuro a 2 = Saltar");
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.DRAW_ONE, -1), 0, 1, 4);
        check(e.victim == 1 && e.victimDraw == 1 && e.nextPlayer == 2, "+1 vítima compra 1 e perde vez");
        e = GameEngine.effectOf(df(Card.Color.ORANGE, Card.Kind.DRAW_FIVE, -1), 3, 1, 4);
        check(e.victim == 0 && e.victimDraw == 5 && e.nextPlayer == 1, "+5 vítima compra 5 e perde vez");
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.NUMBER, 4), 0, -1, 4);
        check(e.nextPlayer == 3 && e.victim == -1, "número avança no sentido");
        e = GameEngine.effectOf(lf(Card.Color.RED, Card.Kind.FLIP, -1), 1, 1, 4);
        check(e.nextPlayer == 2, "Vira passa ao seguinte");
    }

    private static void testRestrictedWilds() {
        Card wd2 = card(lf(null, Card.Kind.WILD_DRAW_TWO, -1),
                df(Card.Color.PINK, Card.Kind.NUMBER, 2));
        List<Card> hand = new ArrayList<Card>();
        hand.add(wd2);
        hand.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 5),
                df(Card.Color.TEAL, Card.Kind.NUMBER, 5)));
        check(GameEngine.isLegalRestrictedWild(hand, wd2, Card.Side.LIGHT, Card.Color.BLUE),
                "+2 legal sem azul na mão");
        check(!GameEngine.isLegalRestrictedWild(hand, wd2, Card.Side.LIGHT, Card.Color.RED),
                "+2 ilegal com vermelho na mão");
        // combinar por número de outra cor não impede
        check(GameEngine.isLegalRestrictedWild(hand, wd2, Card.Side.LIGHT, Card.Color.GREEN),
                "número igual de outra cor não torna ilegal");
        Card wdc = card(lf(Card.Color.BLUE, Card.Kind.NUMBER, 1),
                df(null, Card.Kind.WILD_DRAW_COLOR, -1));
        List<Card> hand2 = new ArrayList<Card>();
        hand2.add(wdc);
        hand2.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 5),
                df(Card.Color.PURPLE, Card.Kind.SKIP_ALL, -1)));
        check(!GameEngine.isLegalRestrictedWild(hand2, wdc, Card.Side.DARK, Card.Color.PURPLE),
                "e Compra ilegal com roxo na mão escura");
        check(GameEngine.isLegalRestrictedWild(hand2, wdc, Card.Side.DARK, Card.Color.PINK),
                "e Compra legal sem rosa");
        // a face inativa não conta para a legalidade
        check(GameEngine.isLegalRestrictedWild(hand2, wdc, Card.Side.DARK, Card.Color.RED),
                "cor do outro lado não conta");
    }

    private static void testDrawUntilColorLogic() {
        // Simula a compra até à cor: especiais não contam, para na cor.
        List<Card> pile = new ArrayList<Card>();
        // topo = fim da lista; ordem de compra: wild, rosa, turquesa
        pile.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 1),
                df(Card.Color.TEAL, Card.Kind.NUMBER, 1)));
        pile.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 2),
                df(Card.Color.PINK, Card.Kind.NUMBER, 2)));
        pile.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(null, Card.Kind.WILD, -1)));
        int drawn = 0;
        while (!pile.isEmpty()) {
            Card c = pile.remove(pile.size() - 1);
            drawn++;
            if (c.face(Card.Side.DARK).color == Card.Color.TEAL) break;
        }
        check(drawn == 3, "compra até turquesa: wild e rosa não param");
        check(pile.isEmpty(), "monte consumido como esperado");
    }

    private static void testPoints() {
        check(lf(Card.Color.RED, Card.Kind.NUMBER, 9).points() == 9, "número facial claro");
        check(df(Card.Color.PINK, Card.Kind.NUMBER, 4).points() == 4, "número facial escuro");
        check(lf(Card.Color.RED, Card.Kind.DRAW_ONE, -1).points() == 10, "+1 = 10");
        check(df(Card.Color.PINK, Card.Kind.DRAW_FIVE, -1).points() == 20, "+5 = 20");
        check(lf(Card.Color.RED, Card.Kind.REVERSE, -1).points() == 20, "Inverter = 20");
        check(lf(Card.Color.RED, Card.Kind.SKIP, -1).points() == 20, "Saltar = 20");
        check(lf(Card.Color.RED, Card.Kind.FLIP, -1).points() == 20, "Vira clara = 20");
        check(df(Card.Color.PINK, Card.Kind.FLIP, -1).points() == 20, "Vira escura = 20");
        check(df(Card.Color.PINK, Card.Kind.SKIP_ALL, -1).points() == 30, "Saltar Todos = 30");
        check(lf(null, Card.Kind.WILD, -1).points() == 40, "Muda de Cor = 40");
        check(lf(null, Card.Kind.WILD_DRAW_TWO, -1).points() == 50, "Muda de Cor +2 = 50");
        check(df(null, Card.Kind.WILD_DRAW_COLOR, -1).points() == 60, "e Compra = 60");
        // pontuação depende do lado em que a ronda termina
        List<Card> hand = new ArrayList<Card>();
        hand.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 9),
                df(Card.Color.PINK, Card.Kind.DRAW_FIVE, -1)));
        hand.add(card(lf(null, Card.Kind.WILD_DRAW_TWO, -1),
                df(Card.Color.TEAL, Card.Kind.NUMBER, 2)));
        check(GameEngine.handPoints(hand, Card.Side.LIGHT) == 59, "pontos lado claro");
        check(GameEngine.handPoints(hand, Card.Side.DARK) == 22, "pontos lado escuro");
    }

    private static void testReshuffle() {
        List<Card> draw = new ArrayList<Card>();
        List<Card> discard = new ArrayList<Card>();
        for (int i = 0; i < 10; i++) discard.add(filler());
        Card top = discard.get(9);
        int moved = GameEngine.reshuffleDiscards(draw, discard, new Random(7));
        check(moved == 9 && draw.size() == 9, "rebaralha descartes exceto topo");
        check(discard.size() == 1 && discard.get(0) == top, "topo fica");
        check(GameEngine.reshuffleDiscards(draw, discard, new Random(7)) == 0,
                "sem descartes suficientes não move");
    }

    private static void testSuggestionsAndBots() {
        Random random = new Random(42);
        // sugestão: sem jogável => comprar
        List<Card> hand = new ArrayList<Card>();
        hand.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(Card.Color.PINK, Card.Kind.NUMBER, 3)));
        GameEngine.Suggestion s = GameEngine.suggest(hand, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 5);
        check(s.card == null && s.reason.contains("compra"), "sugestão comprar sem jogável");
        // sugestão: última carta
        s = GameEngine.suggest(hand, Card.Side.LIGHT,
                lf(Card.Color.RED, Card.Kind.NUMBER, 5), Card.Color.RED, 5);
        check(s.card != null && s.reason.contains("última"), "sugestão última carta");
        // sugestão de viragem com mão fraca
        List<Card> weak = new ArrayList<Card>();
        weak.add(card(lf(Card.Color.BLUE, Card.Kind.FLIP, -1),
                df(Card.Color.PINK, Card.Kind.NUMBER, 3)));
        weak.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(Card.Color.PINK, Card.Kind.NUMBER, 4)));
        weak.add(card(lf(Card.Color.GREEN, Card.Kind.NUMBER, 4),
                df(Card.Color.PINK, Card.Kind.NUMBER, 5)));
        s = GameEngine.suggest(weak, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 6);
        check(s.card != null && s.card.face(Card.Side.LIGHT).kind == Card.Kind.FLIP,
                "sugestão vira com mão fraca");
        check(s.reason.toLowerCase().contains("vira"), "razão da viragem explicada");
        // bots: legalidade em simulações nos dois lados
        for (int diff = 0; diff <= 2; diff++) {
            for (int sim = 0; sim < 300; sim++) {
                List<Card> deck = GameEngine.buildDeck();
                GameEngine.shuffle(deck, random);
                Card.Side side = sim % 2 == 0 ? Card.Side.LIGHT : Card.Side.DARK;
                List<Card> botHand = new ArrayList<Card>(deck.subList(0, 7));
                Card.Face top = deck.get(20).face(side);
                Card.Color current = top.color != null ? top.color
                        : GameEngine.colorsOf(side)[random.nextInt(4)];
                Card choice = GameEngine.botChoose(botHand, side, top, current,
                        1 + random.nextInt(8), diff, random);
                List<Card> playable = GameEngine.playableCards(botHand, side, top, current);
                if (playable.isEmpty()) {
                    check(choice == null, "bot compra sem jogável");
                } else if (choice != null) {
                    check(GameEngine.isPlayable(choice, side, top, current),
                            "bot só joga cartas jogáveis no lado ativo");
                    check(botHand.contains(choice), "bot joga da própria mão");
                }
                Card.Color chosen = GameEngine.botChooseColor(botHand, side, diff, random);
                check(chosen.side == side, "bot escolhe cor do lado ativo");
                GameEngine.Suggestion sug = GameEngine.suggest(botHand, side, top, current, 3);
                check(sug.reason != null && sug.reason.length() > 5, "sugestão tem razão");
                if (sug.card != null) {
                    check(GameEngine.isPlayable(sug.card, side, top, current),
                            "sugestão é jogável");
                }
            }
        }
        // ordenar mão por lado não rebenta e agrupa cores
        List<Card> deck = GameEngine.buildDeck();
        List<Card> h = new ArrayList<Card>(deck.subList(0, 15));
        GameEngine.sortHand(h, Card.Side.DARK);
        check(h.size() == 15, "sortHand mantém cartas");
    }

    private static void testPublicVisibility() {
        // Três mãos com faces reconhecíveis dos dois lados.
        List<Card> human = new ArrayList<Card>();
        human.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 7),
                df(Card.Color.PINK, Card.Kind.NUMBER, 2)));
        List<Card> marta = new ArrayList<Card>();
        marta.add(card(lf(Card.Color.BLUE, Card.Kind.NUMBER, 4),
                df(Card.Color.PURPLE, Card.Kind.DRAW_FIVE, -1)));
        marta.add(card(lf(Card.Color.GREEN, Card.Kind.NUMBER, 6),
                df(Card.Color.PINK, Card.Kind.SKIP_ALL, -1)));
        List<Card> tiago = new ArrayList<Card>();
        tiago.add(card(lf(Card.Color.YELLOW, Card.Kind.SKIP, -1),
                df(Card.Color.TEAL, Card.Kind.NUMBER, 3)));
        List<List<Card>> hands = new ArrayList<List<Card>>();
        hands.add(human); hands.add(marta); hands.add(tiago);
        List<String> names = new ArrayList<String>();
        names.add("Tu"); names.add("Marta"); names.add("Tiago");

        // Vista do humano no Lado Claro: só adversários, só faces escuras.
        List<GameEngine.PublicHand> view =
                GameEngine.publicView(hands, names, 0, Card.Side.LIGHT, 1);
        check(view.size() == 2, "vista pública exclui o observador");
        check(view.get(0).name.equals("Marta") && view.get(0).nextToPlay,
                "seguinte assinalado na vista pública");
        check(!view.get(1).nextToPlay, "quem não é o seguinte não está assinalado");
        for (GameEngine.PublicHand p : view) {
            for (Card.Face f : p.visibleFaces) {
                check(f.side == Card.Side.DARK,
                        "humano só vê o lado inativo (escuro) dos adversários");
            }
        }
        check(view.get(0).visibleFaces.get(0).kind == Card.Kind.DRAW_FIVE
                && view.get(0).visibleFaces.get(1).kind == Card.Kind.SKIP_ALL,
                "faces inativas da Marta são as reais");
        // Vista de um bot: vê o inativo do humano e do outro bot, não o seu.
        List<GameEngine.PublicHand> botView =
                GameEngine.publicView(hands, names, 1, Card.Side.LIGHT, 2);
        check(botView.size() == 2 && botView.get(0).name.equals("Tu"),
                "bot vê os outros, não a si próprio");
        check(botView.get(0).visibleFaces.get(0).kind == Card.Kind.NUMBER
                && botView.get(0).visibleFaces.get(0).color == Card.Color.PINK,
                "bot vê o lado inativo do humano");
        for (GameEngine.PublicHand p : botView) {
            check(!p.name.equals("Marta"), "bot nunca recebe o inativo da própria mão");
            for (Card.Face f : p.visibleFaces) {
                check(f.side == Card.Side.DARK, "bot só vê faces inativas alheias");
            }
        }
        // No Lado Escuro inverte: veem-se as faces claras.
        List<GameEngine.PublicHand> darkView =
                GameEngine.publicView(hands, names, 0, Card.Side.DARK, 1);
        for (GameEngine.PublicHand p : darkView) {
            for (Card.Face f : p.visibleFaces) {
                check(f.side == Card.Side.LIGHT, "no escuro veem-se faces claras inativas");
            }
        }

        // Força do outro lado: +5 + Saltar Todos em 2 cartas é perigoso.
        check(GameEngine.flipIsDangerous(view), "virar para +5/Saltar Todos é perigoso");
        List<Card.Face> weakFaces = new ArrayList<Card.Face>();
        for (int v = 1; v <= 7; v++) weakFaces.add(df(Card.Color.TEAL, Card.Kind.NUMBER, v % 9 + 1));
        List<GameEngine.PublicHand> weak = new ArrayList<GameEngine.PublicHand>();
        weak.add(new GameEngine.PublicHand("Marta", weakFaces, true));
        check(!GameEngine.flipIsDangerous(weak), "mão fraca do outro lado não é perigosa");
        check(GameEngine.inactivePower(view.get(0).visibleFaces)
                > GameEngine.inactivePower(weakFaces), "poder inativo ordena mãos");

        // Sugestão desaconselha virar quando a Marta ficaria forte.
        List<Card> myHand = new ArrayList<Card>();
        Card flip = card(lf(Card.Color.BLUE, Card.Kind.FLIP, -1),
                df(Card.Color.PINK, Card.Kind.NUMBER, 3));
        Card nine = card(lf(Card.Color.BLUE, Card.Kind.NUMBER, 9),
                df(Card.Color.PINK, Card.Kind.NUMBER, 4));
        myHand.add(flip); myHand.add(nine);
        myHand.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(Card.Color.PINK, Card.Kind.NUMBER, 5)));
        GameEngine.Suggestion s = GameEngine.suggest(myHand, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 2, view);
        check(s.card != null && s.card.face(Card.Side.LIGHT).kind != Card.Kind.FLIP,
                "sugestão não manda virar para mão forte adversária");
        check(s.reason.contains("Não vires") && s.reason.contains("Marta")
                && s.reason.contains("+5"), "sugestão explica o perigo com as cartas visíveis");
        // Só com a Vira jogável, sugere comprar em vez de virar.
        List<Card> onlyFlip = new ArrayList<Card>();
        onlyFlip.add(flip);
        onlyFlip.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, 3),
                df(Card.Color.PINK, Card.Kind.NUMBER, 5)));
        s = GameEngine.suggest(onlyFlip, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 2, view);
        check(s.card == null && s.reason.contains("Não vires"),
                "só com Vira jogável e perigo, sugestão é comprar");
        // Adversários fracos do outro lado: sugestão pode mandar virar.
        s = GameEngine.suggest(onlyFlip, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 7, weak);
        check(s.card != null && s.card.face(Card.Side.LIGHT).kind == Card.Kind.FLIP,
                "adversários fracos: sugestão vira");
        check(s.reason.contains("fracas"), "sugestão refere mãos fracas do outro lado");

        // Bot Difícil evita virar para a mão forte; com adversários fracos vira.
        Card choice = GameEngine.botChoose(myHand, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 2,
                GameEngine.DIFF_HARD, new Random(1), view);
        check(choice != null && choice.face(Card.Side.LIGHT).kind != Card.Kind.FLIP,
                "bot Difícil evita virar para +5/Saltar Todos da Marta");
        choice = GameEngine.botChoose(myHand, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 7,
                GameEngine.DIFF_HARD, new Random(1), weak);
        check(choice != null && choice.face(Card.Side.LIGHT).kind == Card.Kind.FLIP,
                "bot Difícil vira quando adversários ficam fracos");
        // Normal também evita (fator intermédio, mas penalização chega).
        choice = GameEngine.botChoose(myHand, Card.Side.LIGHT,
                lf(Card.Color.BLUE, Card.Kind.NUMBER, 5), Card.Color.BLUE, 2,
                GameEngine.DIFF_NORMAL, new Random(1), view);
        check(choice != null && choice.face(Card.Side.LIGHT).kind != Card.Kind.FLIP,
                "bot Normal evita virar para mão forte");

        // Escolha de cor após viragem usa faces conhecidas: seguinte tem
        // muitos rosa visíveis, bot prefere turquesa apesar de ter mais rosa.
        List<Card> botHand = new ArrayList<Card>();
        for (int i = 0; i < 3; i++) {
            botHand.add(card(lf(Card.Color.RED, Card.Kind.NUMBER, i + 1),
                    df(Card.Color.PINK, Card.Kind.NUMBER, i + 1)));
        }
        for (int i = 0; i < 2; i++) {
            botHand.add(card(lf(Card.Color.BLUE, Card.Kind.NUMBER, i + 1),
                    df(Card.Color.TEAL, Card.Kind.NUMBER, i + 1)));
        }
        List<Card.Face> nextFaces = new ArrayList<Card.Face>();
        for (int i = 0; i < 4; i++) nextFaces.add(df(Card.Color.PINK, Card.Kind.NUMBER, i + 2));
        List<GameEngine.PublicHand> known = new ArrayList<GameEngine.PublicHand>();
        known.add(new GameEngine.PublicHand("Tu", nextFaces, true));
        Card.Color chosen = GameEngine.botChooseColor(botHand, Card.Side.DARK,
                GameEngine.DIFF_HARD, new Random(3), known);
        check(chosen == Card.Color.TEAL,
                "bot evita cor que o seguinte tem muitas (faces vistas antes da viragem)");
        // Faces de outro lado não influenciam a escolha neste lado.
        List<Card.Face> lightFaces = new ArrayList<Card.Face>();
        for (int i = 0; i < 4; i++) lightFaces.add(lf(Card.Color.RED, Card.Kind.NUMBER, i + 2));
        List<GameEngine.PublicHand> knownLight = new ArrayList<GameEngine.PublicHand>();
        knownLight.add(new GameEngine.PublicHand("Tu", lightFaces, true));
        chosen = GameEngine.botChooseColor(botHand, Card.Side.DARK,
                GameEngine.DIFF_HARD, new Random(3), knownLight);
        check(chosen == Card.Color.PINK, "faces do outro lado ignoradas na escolha de cor");
    }

    /**
     * Layout do diálogo do outro lado e da zona dos adversários, a partir
     * de uma captura real: mão de 6 cartas só mostrava 4 no diálogo e as
     * etiquetas sobrepunham-se às pontuações.
     */
    private static void testLayout() {
        float panelW = 357f;   // ecrã de ~393 dp de largura
        float maxPanelH = 760f;
        int[] sizes = {1, 4, 6, 10, 15, 20, 30};
        for (int n : sizes) {
            LayoutMath.PeekGrid g = LayoutMath.peekGrid(n, panelW, maxPanelH);
            check(g.rows * g.perRow >= n, "grelha comporta " + n + " cartas");
            check(g.cardW > 30f, "cartas legíveis com " + n + " na mão");
            // todas as cartas cabem na área visível ou são alcançáveis a rolar
            float visible = g.panelH - LayoutMath.PEEK_HEADER_DP - LayoutMath.PEEK_FOOTER_DP;
            check(visible + g.maxScroll >= g.gridH - 0.01f,
                    "nenhuma carta escondida com " + n + " na mão");
            check(g.panelH <= maxPanelH + 0.01f, "painel dentro do ecrã com " + n);
        }
        // o caso da captura: 6 cartas, 2 filas, sem rolar e sem espaço morto
        LayoutMath.PeekGrid six = LayoutMath.peekGrid(6, panelW, maxPanelH);
        check(six.perRow == 4 && six.rows == 2, "6 cartas: 4 por fila, 2 filas");
        check(six.maxScroll == 0f, "6 cartas cabem sem rolar");
        float sixVisible = six.panelH - LayoutMath.PEEK_HEADER_DP - LayoutMath.PEEK_FOOTER_DP;
        check(Math.abs(sixVisible - six.gridH) < 0.01f,
                "6 cartas: painel justo ao conteúdo, sem espaço morto");
        // mãos grandes rolam em vez de cortar cartas
        LayoutMath.PeekGrid many = LayoutMath.peekGrid(40, panelW, 500f);
        check(many.maxScroll > 0f, "mão enorme rola em vez de cortar");
        check(many.panelH <= 500f + 0.01f, "mão enorme: painel limitado ao ecrã");

        // zona dos adversários: abaixo das pontuações e da legenda,
        // e sem invadir os montes (topo ~0.47*h - 68dp; h=700 -> 261dp)
        check(LayoutMath.OPPONENTS_TOP_DP > LayoutMath.SCORE_CHIPS_BOTTOM_DP,
                "adversários começam abaixo das pontuações");
        check(LayoutMath.LEGEND_Y_DP > LayoutMath.SCORE_CHIPS_BOTTOM_DP
                        && LayoutMath.LEGEND_Y_DP < LayoutMath.OPPONENTS_TOP_DP,
                "legenda entre pontuações e avatares, sem sobreposição");
        for (int bots = 1; bots <= 5; bots++) {
            for (int hand : new int[]{1, 6, 7, 10, 15, 20}) {
                float bottom = LayoutMath.opponentZoneBottomDp(bots, hand);
                check(bottom > LayoutMath.OPPONENTS_TOP_DP,
                        "zona tem altura: " + bots + " bots, " + hand + " cartas");
                check(bottom < 290f,
                        "zona não invade os montes: " + bots + " bots, " + hand
                                + " cartas (fundo=" + bottom + "dp)");
            }
        }
    }
}
