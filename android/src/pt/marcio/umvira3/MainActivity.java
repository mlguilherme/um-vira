package pt.marcio.umvira3;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Um! Vira — jogo de cartas de dupla face (Lado Claro / Lado Escuro).
 * Como no jogo físico, o jogador vê o lado ativo das suas cartas e o lado
 * inativo das cartas dos adversários (em pequeno, sem lhes poder mexer);
 * os bots veem o lado inativo das cartas dele.
 */
public class MainActivity extends Activity {

    private static final int SCR_MENU = 0, SCR_RULES = 1, SCR_GAME = 2,
            SCR_ROUND_END = 3, SCR_GAME_END = 4;
    private static final int OV_NONE = 0, OV_COLOR = 1, OV_CHALLENGE = 2,
            OV_DRAW_CHOICE = 3, OV_PAUSE = 4, OV_REVEAL = 5, OV_PEEK = 6;

    private static final int NAVY = 0xFF0B1D3A;
    private static final int TEAL = 0xFF0E3B2E;
    private static final int GOLD = 0xFFFFC94D;
    private static final int CREAM = 0xFFFFF6E0;
    private static final int INK = 0xFF14213D;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private GameView view;
    private SharedPreferences prefs;
    private ToneGenerator tone;

    // definições
    private int opponents = 3;
    private int difficulty = GameEngine.DIFF_NORMAL;
    private boolean quickMode = false;
    private boolean soundOn = true;

    // estatísticas
    private int statMatches = 0, statWins = 0, statRoundsWon = 0;

    // estado da partida
    private int screen = SCR_MENU;
    private int overlay = OV_NONE;
    private final List<Player> players = new ArrayList<Player>();
    private final List<Card> drawPile = new ArrayList<Card>();
    private final List<Card> discardPile = new ArrayList<Card>();
    private Card.Side side = Card.Side.LIGHT;
    private Card.Color currentColor = Card.Color.RED;
    private long flipStart = 0;
    private int direction = 1;
    private int currentPlayer = 0;
    private int round = 1;
    private int dealer = 0;
    private String message = "";
    private int generation = 0;
    private boolean botScheduled = false;
    private boolean roundOver = false;

    // interações pendentes
    private Card pendingWildCard = null;      // carta de cor à espera de escolha
    private boolean pendingStarterColor = false;
    private boolean pendingFlipColor = false;
    private Card drawnCard = null;            // carta comprada à espera de decisão
    private int challengeAttacker = -1;       // quem jogou o +4 contra o humano
    private Card.Color challengeColor = null;
    private boolean challengeWasLegal = true;
    private Card.Kind challengeKind = Card.Kind.WILD_DRAW_TWO;
    private final List<Card> revealCards = new ArrayList<Card>();
    private String revealTitle = "";
    private Runnable revealContinuation = null;
    private int suggestedCardId = -1;
    private boolean preCalledUno = false;
    private boolean humanUnoPending = false;
    private int unoCatchBot = -1;
    private Runnable pendingContinuation = null;
    private double suspicionAgainstHuman = 0.0;
    private int peekPlayer = -1;             // adversário ampliado (só leitura)
    private int roundWinner = -1;
    private int roundPoints = 0;
    private boolean matchCounted = false;

    // animação
    private Card animCard = null;
    private boolean animBack = false;
    private float animFromX, animFromY, animToX, animToY;
    private long animStart = 0;
    private static final long ANIM_MS = 380;

    private float handScroll = 0f;
    private float rulesScroll = 0f;
    private float peekScroll = 0f;      // rolagem do diálogo do outro lado
    private float peekMaxScroll = 0f;   // calculado ao desenhar o diálogo

    private static final class Player {
        final String name;
        final boolean isBot;
        final int avatarColor;
        final List<Card> hand = new ArrayList<Card>();
        int totalScore = 0;
        boolean saidUno = false;
        Player(String name, boolean isBot, int avatarColor) {
            this.name = name; this.isBot = isBot; this.avatarColor = avatarColor;
        }
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("um_vira", MODE_PRIVATE);
        opponents = Math.max(1, Math.min(5, prefs.getInt("opponents", 3)));
        difficulty = prefs.getInt("difficulty", GameEngine.DIFF_NORMAL);
        quickMode = prefs.getBoolean("quickMode", false);
        soundOn = prefs.getBoolean("soundOn", true);
        statMatches = prefs.getInt("statMatches", 0);
        statWins = prefs.getInt("statWins", 0);
        statRoundsWon = prefs.getInt("statRoundsWon", 0);
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 55); } catch (Exception ignored) { }
        view = new GameView();
        setContentView(view);
    }

    @Override protected void onResume() {
        super.onResume();
        view.startTicker();
        if (screen == SCR_GAME && !roundOver && overlay == OV_NONE
                && !players.isEmpty() && players.get(currentPlayer).isBot && !botScheduled
                && pendingContinuation == null) {
            scheduleTurn();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        view.stopTicker();
        savePrefs();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (tone != null) tone.release();
        super.onDestroy();
    }

    private void savePrefs() {
        if (prefs == null) return;
        prefs.edit()
                .putInt("opponents", opponents)
                .putInt("difficulty", difficulty)
                .putBoolean("quickMode", quickMode)
                .putBoolean("soundOn", soundOn)
                .putInt("statMatches", statMatches)
                .putInt("statWins", statWins)
                .putInt("statRoundsWon", statRoundsWon)
                .apply();
    }

    private void beep(int toneType, int ms) {
        if (!soundOn || tone == null) return;
        try { tone.startTone(toneType, ms); } catch (Exception ignored) { }
    }

    private void soundPlay() { beep(ToneGenerator.TONE_PROP_ACK, 90); }
    private void soundDraw() { beep(ToneGenerator.TONE_PROP_BEEP, 70); }
    private void soundAction() { beep(ToneGenerator.TONE_PROP_NACK, 130); }
    private void soundWin() { beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 260); }

    // ---------------------------------------------------------------- fluxo

    private void scheduleDelayed(final Runnable r, long ms) {
        final int gen = generation;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (gen != generation) return;
                if ((overlay == OV_PAUSE || overlay == OV_PEEK) && screen == SCR_GAME) {
                    scheduleDelayed(r, 400);
                    return;
                }
                r.run();
            }
        }, ms);
    }

    private void startMatch() {
        generation++;
        players.clear();
        players.add(new Player("Tu", false, 0xFF1E6EC8));
        String[] names = {"Marta", "Tiago", "Inês", "Rui", "Sofia"};
        int[] avatarColors = {0xFFD62839, 0xFF20A054, 0xFFF5B000, 0xFF7B1FA2, 0xFFEC407A};
        for (int i = 0; i < opponents; i++) {
            players.add(new Player(names[i], true, avatarColors[i]));
        }
        round = 1;
        matchCounted = false;
        screen = SCR_GAME;
        startRound();
    }

    private void startRound() {
        generation++;
        overlay = OV_NONE;
        roundOver = false;
        botScheduled = false;
        pendingContinuation = null;
        pendingWildCard = null;
        pendingStarterColor = false;
        pendingFlipColor = false;
        drawnCard = null;
        unoCatchBot = -1;
        humanUnoPending = false;
        preCalledUno = false;
        suggestedCardId = -1;
        suspicionAgainstHuman = 0;
        direction = 1;
        side = Card.Side.LIGHT;
        handScroll = 0;
        dealer = (round - 1) % players.size();

        drawPile.clear();
        discardPile.clear();
        drawPile.addAll(GameEngine.buildDeck());
        GameEngine.shuffle(drawPile, random);
        for (Player p : players) {
            p.hand.clear();
            p.saidUno = false;
            for (int i = 0; i < 7; i++) p.hand.add(drawPile.remove(drawPile.size() - 1));
        }
        GameEngine.sortHand(players.get(0).hand, side);

        // Primeira carta: Muda de Cor +2 volta ao baralho e vira-se outra.
        Card starter = drawPile.remove(drawPile.size() - 1);
        while (starter.light.kind == Card.Kind.WILD_DRAW_TWO) {
            drawPile.add(0, starter);
            GameEngine.shuffle(drawPile, random);
            starter = drawPile.remove(drawPile.size() - 1);
        }
        discardPile.add(starter);
        currentPlayer = GameEngine.nextIndex(dealer, direction, 1, players.size());
        Card.Face face = starter.light;
        message = "Ronda " + round + " — Lado Claro. Primeira carta: " + face.name() + ".";

        if (face.kind == Card.Kind.FLIP) {
            // Começa logo no Lado Escuro: vira montes e mãos.
            GameEngine.flipPiles(drawPile, discardPile);
            side = Card.Side.DARK;
            flipStart = System.currentTimeMillis();
            GameEngine.sortHand(players.get(0).hand, side);
            Card.Face topFace = starter.dark;
            message = "Ronda " + round + " — saiu Vira: começa no Lado Escuro! Topo: "
                    + topFace.name() + ".";
            if (topFace.isWild()) {
                starterColorChoice();
            } else {
                currentColor = topFace.color;
            }
        } else if (face.isWild()) {
            starterColorChoice();
        } else {
            currentColor = face.color;
            if (face.kind == Card.Kind.SKIP) {
                message += " " + players.get(currentPlayer).name + " perde a primeira vez.";
                currentPlayer = GameEngine.nextIndex(currentPlayer, direction, 1, players.size());
            } else if (face.kind == Card.Kind.DRAW_ONE) {
                drawCards(currentPlayer, 1, false);
                message += " " + players.get(currentPlayer).name + " compra 1 e perde a vez.";
                currentPlayer = GameEngine.nextIndex(currentPlayer, direction, 1, players.size());
            } else if (face.kind == Card.Kind.REVERSE) {
                direction = -1;
                currentPlayer = dealer;
                message += " Sentido invertido: começa quem distribuiu.";
            }
        }
        screen = SCR_GAME;
        view.invalidate();
        if (overlay == OV_NONE) scheduleTurn();
    }

    /** Quem começa escolhe a cor (Muda de Cor inicial ou topo wild após Vira). */
    private void starterColorChoice() {
        if (currentPlayer == 0) {
            currentColor = GameEngine.colorsOf(side)[0];
            pendingStarterColor = true;
            overlay = OV_COLOR;
            message += " Escolhe a cor para começar.";
        } else {
            currentColor = GameEngine.botChooseColor(
                    players.get(currentPlayer).hand, side, difficulty, random);
            message += " " + players.get(currentPlayer).name + " escolhe " + currentColor.label + ".";
        }
    }

    private Card.Face topFace() {
        Card t = topCard();
        return t == null ? null : t.face(side);
    }

    private Card topCard() {
        return discardPile.isEmpty() ? null : discardPile.get(discardPile.size() - 1);
    }

    /**
     * Informação pública para um observador: o lado inativo das mãos dos
     * outros jogadores. É só isto que bots e sugestões recebem sobre mãos
     * alheias — nunca o lado ativo delas nem o inativo da própria mão.
     */
    private List<GameEngine.PublicHand> buildPublicHands(int viewer) {
        List<List<Card>> hands = new ArrayList<List<Card>>();
        List<String> names = new ArrayList<String>();
        for (Player p : players) {
            hands.add(p.hand);
            names.add(p.name);
        }
        int next = GameEngine.nextIndex(viewer, direction, 1, players.size());
        return GameEngine.publicView(hands, names, viewer, side, next);
    }

    private void scheduleTurn() {
        if (roundOver || screen != SCR_GAME || overlay != OV_NONE) return;
        view.invalidate();
        if (players.get(currentPlayer).isBot) {
            if (botScheduled) return;
            botScheduled = true;
            long delay = 950 + random.nextInt(750);
            scheduleDelayed(new Runnable() {
                @Override public void run() {
                    botScheduled = false;
                    if (screen == SCR_GAME && !roundOver && overlay == OV_NONE
                            && players.get(currentPlayer).isBot) {
                        botTurn();
                    }
                }
            }, delay);
        } else {
            List<Card> playable = GameEngine.playableCards(players.get(0).hand, side, topFace(), currentColor);
            if (playable.isEmpty()) {
                message = "A tua vez — sem carta jogável. Toca em Comprar.";
            } else if (!message.startsWith("Sugestão")) {
                message = "A tua vez. Joga uma carta destacada ou compra.";
            }
            view.invalidate();
        }
    }

    private List<Card> drawCards(int playerIdx, int n, boolean animate) {
        List<Card> drawn = new ArrayList<Card>();
        for (int i = 0; i < n; i++) {
            if (drawPile.isEmpty()) {
                GameEngine.reshuffleDiscards(drawPile, discardPile, random);
            }
            if (drawPile.isEmpty()) break;
            Card c = drawPile.remove(drawPile.size() - 1);
            players.get(playerIdx).hand.add(c);
            drawn.add(c);
        }
        if (playerIdx == 0) GameEngine.sortHand(players.get(0).hand, side);
        if (players.get(playerIdx).hand.size() != 1) players.get(playerIdx).saidUno = false;
        if (animate && !drawn.isEmpty()) {
            float[] from = pileAnchor(true);
            float[] to = playerAnchor(playerIdx);
            startAnim(null, true, from[0], from[1], to[0], to[1]);
            soundDraw();
        }
        return drawn;
    }

    private void humanPlay(Card card) {
        if (screen != SCR_GAME || overlay != OV_NONE || currentPlayer != 0 || roundOver) return;
        if (!GameEngine.isPlayable(card, side, topFace(), currentColor)) {
            message = card.face(side).kind == Card.Kind.FLIP
                    ? "A carta Vira só se joga sobre a cor " + currentColor.label + " ou sobre outra Vira."
                    : "Essa carta não combina. Precisas de " + currentColor.label
                    + ", do mesmo número ou do mesmo símbolo.";
            soundAction();
            view.invalidate();
            return;
        }
        if (card.face(side).isWild()) {
            pendingWildCard = card;
            overlay = OV_COLOR;
            view.invalidate();
            return;
        }
        executePlay(0, card, null);
    }

    private void executePlay(final int playerIdx, final Card card, Card.Color chosenColor) {
        Player player = players.get(playerIdx);
        final Card.Face face = card.face(side);
        final boolean wasLegal = !face.isRestrictedWild()
                || GameEngine.isLegalRestrictedWild(player.hand, card, side, currentColor);
        player.hand.remove(card);
        discardPile.add(card);
        currentColor = face.isWild() && chosenColor != null ? chosenColor : face.color;
        suggestedCardId = -1;
        if (playerIdx == 0) suspicionAgainstHuman = 0;

        float[] from = playerAnchor(playerIdx);
        float[] to = pileAnchor(false);
        startAnim(card, false, from[0], from[1], to[0], to[1]);
        if (face.isAction()) soundAction(); else soundPlay();

        String who = playerIdx == 0 ? "Jogaste" : player.name + " jogou";
        message = who + " " + face.name() + ".";
        if (face.isWild()) message += " Cor: " + currentColor.label + ".";
        view.invalidate();

        if (player.hand.isEmpty()) {
            if (face.kind == Card.Kind.FLIP) {
                // Última carta Vira: vira tudo e a pontuação é do novo lado.
                GameEngine.flipPiles(drawPile, discardPile);
                side = side.other();
                flipStart = System.currentTimeMillis();
                GameEngine.sortHand(players.get(0).hand, side);
                message += " ⟳ Vira final: a ronda termina no " + side.label + "!";
            }
            finishRound(playerIdx, face);
            return;
        }

        final Runnable continuation = new Runnable() {
            @Override public void run() { continueAfterPlay(playerIdx, card, face, wasLegal); }
        };

        if (player.hand.size() == 1) {
            handleUnoMoment(playerIdx, continuation);
        } else {
            player.saidUno = false;
            scheduleDelayed(continuation, 650);
        }
    }

    /** Janela do “UM!” antes de o jogo avançar. */
    private void handleUnoMoment(final int playerIdx, final Runnable continuation) {
        Player player = players.get(playerIdx);
        if (playerIdx == 0) {
            if (preCalledUno) {
                player.saidUno = true;
                preCalledUno = false;
                message += " Disseste UM! a tempo. 🎉";
                scheduleDelayed(continuation, 650);
                return;
            }
            humanUnoPending = true;
            pendingContinuation = continuation;
            message += " Ficaste com 1 carta — toca em UM! depressa!";
            view.invalidate();
            scheduleDelayed(new Runnable() {
                @Override public void run() {
                    if (!humanUnoPending) return;
                    humanUnoPending = false;
                    pendingContinuation = null;
                    if (GameEngine.botCatchesUno(difficulty, random)) {
                        drawCards(0, 2, true);
                        message = "Esqueceste-te de dizer UM! e apanharam-te: compras 2 cartas. 😅";
                        soundAction();
                    } else {
                        message = "Ninguém reparou que não disseste UM!… desta vez escapaste.";
                    }
                    view.invalidate();
                    scheduleDelayed(continuation, 900);
                }
            }, 3500);
        } else {
            if (GameEngine.botForgetsUno(difficulty, random)) {
                player.saidUno = false;
                unoCatchBot = playerIdx;
                pendingContinuation = continuation;
                message += " " + player.name + " ficou com 1 carta…";
                view.invalidate();
                scheduleDelayed(new Runnable() {
                    @Override public void run() {
                        if (unoCatchBot != playerIdx) return;
                        unoCatchBot = -1;
                        pendingContinuation = null;
                        scheduleDelayed(continuation, 250);
                    }
                }, 4000);
            } else {
                player.saidUno = true;
                message += " " + player.name + " diz: UM! 🎉";
                scheduleDelayed(continuation, 800);
            }
        }
        view.invalidate();
    }

    private void continueAfterPlay(int playerIdx, Card card, Card.Face face, boolean wasLegal) {
        if (roundOver) return;

        if (face.kind == Card.Kind.FLIP) {
            // Faces que estavam visíveis do outro lado: depois da viragem
            // são o lado ativo dos adversários, e quem virou viu-as.
            List<GameEngine.PublicHand> remembered = buildPublicHands(playerIdx);
            GameEngine.flipPiles(drawPile, discardPile);
            side = side.other();
            flipStart = System.currentTimeMillis();
            GameEngine.sortHand(players.get(0).hand, side);
            suggestedCardId = -1;
            soundAction();
            Card.Face newTop = topFace();
            currentPlayer = GameEngine.nextIndex(playerIdx, direction, 1, players.size());
            message = "⟳ VIROU tudo! Agora é o " + side.label + ". Novo topo: "
                    + newTop.name() + ".";
            if (newTop.isWild()) {
                // Quem jogou a Vira escolhe a cor do novo lado.
                if (playerIdx == 0) {
                    currentColor = GameEngine.colorsOf(side)[0];
                    pendingFlipColor = true;
                    overlay = OV_COLOR;
                    message += " Escolhe a cor do " + side.label + ".";
                    view.invalidate();
                    return;
                }
                currentColor = GameEngine.botChooseColor(
                        players.get(playerIdx).hand, side, difficulty, random, remembered);
                message += " " + players.get(playerIdx).name + " escolhe "
                        + currentColor.label + ".";
            } else {
                currentColor = newTop.color;
            }
            view.invalidate();
            scheduleDelayed(new Runnable() {
                @Override public void run() { scheduleTurn(); }
            }, 1200);
            return;
        }

        GameEngine.Effect effect = GameEngine.effectOf(face, playerIdx, direction, players.size());
        direction = effect.newDirection;

        if (face.isRestrictedWild()) {
            final int victim = GameEngine.nextIndex(playerIdx, direction, 1, players.size());
            challengeKind = face.kind;
            if (victim == 0) {
                challengeAttacker = playerIdx;
                challengeColor = currentColor;
                challengeWasLegal = wasLegal;
                overlay = OV_CHALLENGE;
                message = players.get(playerIdx).name + " jogou " + face.name() + " contra ti. "
                        + "Aceitas ou desafias?";
                view.invalidate();
                return;
            }
            double suspicion = playerIdx == 0
                    ? suspicionAgainstHuman
                    : Math.min(0.8, players.get(playerIdx).hand.size() / 12.0);
            if (GameEngine.botShouldChallenge(difficulty, suspicion, random)) {
                message = players.get(victim).name + " desafia a " + face.name() + " de "
                        + (playerIdx == 0 ? "ti" : players.get(playerIdx).name) + "!";
                view.invalidate();
                final int atk = playerIdx;
                final boolean legal = wasLegal;
                scheduleDelayed(new Runnable() {
                    @Override public void run() { resolveChallenge(atk, victim, legal); }
                }, 1300);
            } else {
                acceptPenalty(playerIdx, victim);
            }
            return;
        }

        if (effect.victim >= 0 && effect.victimDraw > 0) {
            drawCards(effect.victim, effect.victimDraw, true);
            message += " " + (effect.victim == 0 ? "Compras" : players.get(effect.victim).name + " compra")
                    + " " + effect.victimDraw + " e perde a vez.";
        } else if (face.kind == Card.Kind.SKIP) {
            int skipped = GameEngine.nextIndex(playerIdx, direction, 1, players.size());
            message += " " + (skipped == 0 ? "Perdes" : players.get(skipped).name + " perde") + " a vez.";
        } else if (face.kind == Card.Kind.SKIP_ALL) {
            message += " Todos os outros perdem a vez"
                    + (playerIdx == 0 ? " — jogas outra vez!" : " — " + players.get(playerIdx).name + " joga outra vez!");
        } else if (face.kind == Card.Kind.REVERSE) {
            message += players.size() == 2 ? " Joga outra vez." : " Sentido invertido.";
            if (playerIdx != 0 && players.size() == 2) {
                message = players.get(playerIdx).name + " jogou Inverter e joga outra vez.";
            }
        }
        currentPlayer = effect.nextPlayer;
        view.invalidate();
        scheduleDelayed(new Runnable() {
            @Override public void run() { scheduleTurn(); }
        }, 550);
    }

    /** Penalidade aceite (sem desafio) de Muda de Cor +2 / e Compra. */
    private void acceptPenalty(final int attacker, final int victim) {
        final int after = GameEngine.nextIndex(victim, direction, 1, players.size());
        if (challengeKind == Card.Kind.WILD_DRAW_TWO) {
            drawCards(victim, 2, true);
            message = (victim == 0 ? "Aceitaste: compras 2" : players.get(victim).name + " aceita e compra 2")
                    + " cartas e perde a vez.";
            currentPlayer = after;
            view.invalidate();
            scheduleDelayed(new Runnable() {
                @Override public void run() { scheduleTurn(); }
            }, 1000);
        } else {
            message = (victim == 0 ? "Aceitaste: compras" : players.get(victim).name + " aceita e compra")
                    + " até sair " + currentColor.label + "…";
            view.invalidate();
            scheduleDelayed(new Runnable() {
                @Override public void run() {
                    performDrawUntilColor(victim, currentColor, 0,
                            "Compra até sair " + currentColor.label,
                            new Runnable() {
                                @Override public void run() {
                                    currentPlayer = after;
                                    scheduleTurn();
                                }
                            });
                }
            }, 900);
        }
    }

    private void resolveChallenge(final int attacker, final int victim, boolean wasLegal) {
        overlay = OV_NONE;
        final int afterVictim = GameEngine.nextIndex(victim, direction, 1, players.size());
        soundAction();
        if (challengeKind == Card.Kind.WILD_DRAW_TWO) {
            if (wasLegal) {
                drawCards(victim, 4, true);
                message = "Desafio falhado: era legal. "
                        + (victim == 0 ? "Compras 4" : players.get(victim).name + " compra 4")
                        + " cartas e perde a vez.";
                currentPlayer = afterVictim;
            } else {
                drawCards(attacker, 2, true);
                message = "Desafio ganho: era ilegal! "
                        + (attacker == 0 ? "Compras 2" : players.get(attacker).name + " compra 2")
                        + " cartas em vez do desafiante.";
                currentPlayer = victim;
            }
            view.invalidate();
            scheduleDelayed(new Runnable() {
                @Override public void run() { scheduleTurn(); }
            }, 1300);
        } else {
            // Muda de Cor e Compra
            if (wasLegal) {
                message = "Desafio falhado: era legal. "
                        + (victim == 0 ? "Compras" : players.get(victim).name + " compra")
                        + " até sair " + currentColor.label + ", mais 2 extra, e perde a vez.";
                view.invalidate();
                scheduleDelayed(new Runnable() {
                    @Override public void run() {
                        performDrawUntilColor(victim, currentColor, 2,
                                "Compra até sair " + currentColor.label + " (+2 extra)",
                                new Runnable() {
                                    @Override public void run() {
                                        currentPlayer = afterVictim;
                                        scheduleTurn();
                                    }
                                });
                    }
                }, 1100);
            } else {
                message = "Desafio ganho: era ilegal! "
                        + (attacker == 0 ? "Compras" : players.get(attacker).name + " compra")
                        + " até sair " + currentColor.label + " em vez do desafiante.";
                view.invalidate();
                scheduleDelayed(new Runnable() {
                    @Override public void run() {
                        performDrawUntilColor(attacker, currentColor, 0,
                                "Compra até sair " + currentColor.label,
                                new Runnable() {
                                    @Override public void run() {
                                        currentPlayer = victim;
                                        scheduleTurn();
                                    }
                                });
                    }
                }, 1100);
            }
        }
    }

    /**
     * Compra cartas até sair uma da cor indicada no lado ativo (especiais
     * não contam). As cartas reveladas são públicas: mostra-as em overlay.
     */
    private void performDrawUntilColor(int playerIdx, Card.Color color, int extra,
                                       String title, Runnable continuation) {
        revealCards.clear();
        for (int guard = 0; guard < 220; guard++) {
            List<Card> drawn = drawCards(playerIdx, 1, false);
            if (drawn.isEmpty()) break;
            Card c = drawn.get(0);
            revealCards.add(c);
            if (c.face(side).color == color) break;
        }
        if (extra > 0) drawCards(playerIdx, extra, true);
        revealTitle = (playerIdx == 0 ? "Compraste " : players.get(playerIdx).name + " comprou ")
                + revealCards.size() + (revealCards.size() == 1 ? " carta" : " cartas")
                + " até sair " + color.label
                + (extra > 0 ? ", mais " + extra + " extra" : "") + ".";
        revealContinuation = continuation;
        overlay = OV_REVEAL;
        soundDraw();
        view.invalidate();
        if (revealCards.isEmpty()) {
            overlay = OV_NONE;
            revealContinuation = null;
            if (continuation != null) continuation.run();
        }
    }

    /** Versão silenciosa para penalidade final (sem overlay). */
    private void drawUntilColorSilent(int playerIdx, Card.Color color) {
        for (int guard = 0; guard < 220; guard++) {
            List<Card> drawn = drawCards(playerIdx, 1, false);
            if (drawn.isEmpty()) break;
            if (drawn.get(0).face(side).color == color) break;
        }
    }

    private void humanDraw() {
        if (screen != SCR_GAME || overlay != OV_NONE || currentPlayer != 0 || roundOver) return;
        preCalledUno = false;
        List<Card> drawn = drawCards(0, 1, true);
        if (drawn.isEmpty()) {
            message = "Não há cartas para comprar. Passas a vez.";
            currentPlayer = GameEngine.nextIndex(0, direction, 1, players.size());
            scheduleDelayed(new Runnable() {
                @Override public void run() { scheduleTurn(); }
            }, 800);
            view.invalidate();
            return;
        }
        drawnCard = drawn.get(0);
        if (GameEngine.isPlayable(drawnCard, side, topFace(), currentColor)) {
            overlay = OV_DRAW_CHOICE;
            message = "Compraste " + drawnCard.face(side).name() + ", que podes jogar já.";
        } else {
            message = "Compraste " + drawnCard.face(side).name() + ", que não serve. Passas a vez.";
            suspicionAgainstHuman = Math.min(1.0, suspicionAgainstHuman + 0.45);
            drawnCard = null;
            currentPlayer = GameEngine.nextIndex(0, direction, 1, players.size());
            scheduleDelayed(new Runnable() {
                @Override public void run() { scheduleTurn(); }
            }, 1000);
        }
        view.invalidate();
    }

    private void botTurn() {
        if (roundOver || screen != SCR_GAME) return;
        final int idx = currentPlayer;
        Player bot = players.get(idx);
        int nextIdx = GameEngine.nextIndex(idx, direction, 1, players.size());
        Card choice = GameEngine.botChoose(bot.hand, side, topFace(), currentColor,
                players.get(nextIdx).hand.size(), difficulty, random,
                buildPublicHands(idx));
        if (choice == null) {
            List<Card> drawn = drawCards(idx, 1, true);
            if (drawn.isEmpty()) {
                message = bot.name + " não tem carta nem monte para comprar: passa.";
                currentPlayer = nextIdx;
                scheduleDelayed(new Runnable() {
                    @Override public void run() { scheduleTurn(); }
                }, 800);
                view.invalidate();
                return;
            }
            Card d = drawn.get(0);
            double playProb = difficulty == GameEngine.DIFF_EASY ? 0.6 : 0.88;
            if (GameEngine.isPlayable(d, side, topFace(), currentColor) && random.nextDouble() < playProb) {
                message = bot.name + " comprou e joga a carta comprada.";
                view.invalidate();
                scheduleDelayed(new Runnable() {
                    @Override public void run() {
                        if (currentPlayer == idx && !roundOver) playBotCard(idx, d);
                    }
                }, 750);
            } else {
                message = bot.name + " comprou uma carta e passa a vez.";
                currentPlayer = nextIdx;
                view.invalidate();
                scheduleDelayed(new Runnable() {
                    @Override public void run() { scheduleTurn(); }
                }, 850);
            }
            return;
        }
        playBotCard(idx, choice);
    }

    private void playBotCard(int idx, Card card) {
        Card.Color chosen = null;
        if (card.face(side).isWild()) {
            List<Card> rest = new ArrayList<Card>(players.get(idx).hand);
            rest.remove(card);
            chosen = GameEngine.botChooseColor(rest, side, difficulty, random,
                    buildPublicHands(idx));
        }
        executePlay(idx, card, chosen);
    }

    private void finishRound(final int winner, Card.Face lastFace) {
        roundOver = true;
        // Penalidade final ainda se aplica e conta para os pontos.
        int victim = GameEngine.nextIndex(winner, direction, 1, players.size());
        switch (lastFace.kind) {
            case DRAW_ONE: drawCards(victim, 1, true); break;
            case DRAW_FIVE: drawCards(victim, 5, true); break;
            case WILD_DRAW_TWO: drawCards(victim, 2, true); break;
            case WILD_DRAW_COLOR: drawUntilColorSilent(victim, currentColor); break;
            default: break;
        }
        int points = 0;
        for (int i = 0; i < players.size(); i++) {
            if (i != winner) points += GameEngine.handPoints(players.get(i).hand, side);
        }
        roundWinner = winner;
        roundPoints = points;
        players.get(winner).totalScore += points;
        if (winner == 0) statRoundsWon++;
        boolean matchEnds = quickMode || players.get(winner).totalScore >= 500;
        if (matchEnds && !matchCounted) {
            matchCounted = true;
            statMatches++;
            int champion = 0;
            for (int i = 1; i < players.size(); i++) {
                if (players.get(i).totalScore > players.get(champion).totalScore) champion = i;
            }
            if (champion == 0) statWins++;
        }
        savePrefs();
        message = (winner == 0 ? "Venceste a ronda" : players.get(winner).name + " venceu a ronda")
                + " no " + side.label + " e soma " + points + " pontos!";
        if (winner == 0) soundWin(); else soundAction();
        view.invalidate();
        final boolean ends = matchEnds;
        scheduleDelayed(new Runnable() {
            @Override public void run() {
                screen = ends ? SCR_GAME_END : SCR_ROUND_END;
                view.invalidate();
            }
        }, 1400);
    }

    private void doSuggestion() {
        if (screen != SCR_GAME || currentPlayer != 0 || overlay != OV_NONE) return;
        int nextIdx = GameEngine.nextIndex(0, direction, 1, players.size());
        GameEngine.Suggestion s = GameEngine.suggest(players.get(0).hand, side, topFace(), currentColor,
                players.get(nextIdx).hand.size(), buildPublicHands(0));
        suggestedCardId = s.card != null ? s.card.id : -1;
        message = "Sugestão: " + s.reason;
        beep(ToneGenerator.TONE_PROP_BEEP, 80);
        view.invalidate();
    }

    private void startAnim(Card card, boolean back, float fx, float fy, float tx, float ty) {
        animCard = card;
        animBack = back;
        animFromX = fx; animFromY = fy; animToX = tx; animToY = ty;
        animStart = System.currentTimeMillis();
        view.invalidate();
    }

    // âncoras em coordenadas do ecrã (preenchidas pela View)
    private float viewW = 400, viewH = 800;
    private float[] pileAnchor(boolean drawPileAnchor) {
        float cx = viewW / 2f;
        float cy = viewH * 0.47f;
        float offset = Math.min(viewW * 0.19f, 86f * viewDensity());
        return new float[]{cx + (drawPileAnchor ? -offset : offset), cy};
    }

    private float viewDensity() {
        return getResources().getDisplayMetrics().density;
    }

    private float[] playerAnchor(int idx) {
        if (idx == 0) return new float[]{viewW / 2f, viewH * 0.88f};
        float[][] pos = opponentPositions();
        int oi = Math.min(idx - 1, pos.length - 1);
        return new float[]{pos[oi][0] * viewW, pos[oi][1] * viewH};
    }

    /**
     * Posições relativas (x,y) dos adversários: colunas iguais por baixo
     * das pílulas de pontuação, todas à mesma altura, para nada se
     * sobrepor (antes o adversário do meio subia até às pontuações).
     * O y aponta para o centro do leque de mini-cartas (âncora de animação).
     */
    private float[][] opponentPositions() {
        int n = Math.max(1, players.size() - 1);
        float[][] pos = new float[n][2];
        float density = viewDensity();
        float fanCenterY = (LayoutMath.OPPONENTS_TOP_DP
                + LayoutMath.avatarRadiusDp(n) * 2f + 5f + 24f + 6f
                + LayoutMath.miniCardWDp(n) * 1.45f / 2f) * density;
        for (int i = 0; i < n; i++) {
            pos[i][0] = (i + 0.5f) / n;
            pos[i][1] = viewH > 0 ? fanCenterY / viewH : 0.25f;
        }
        return pos;
    }

    private int championIndex() {
        int best = 0;
        for (int i = 1; i < players.size(); i++) {
            if (players.get(i).totalScore > players.get(best).totalScore) best = i;
        }
        return best;
    }

    // ==================================================================== View

    private final class Btn {
        final String id, label;
        final RectF rect;
        final boolean enabled;
        final int style; // 0 normal, 1 primário dourado, 2 perigo, 3 selecionado
        Btn(String id, String label, RectF rect, boolean enabled, int style) {
            this.id = id; this.label = label; this.rect = rect;
            this.enabled = enabled; this.style = style;
        }
    }

    private final class GameView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Btn> buttons = new ArrayList<Btn>();
        private final List<RectF> handRects = new ArrayList<RectF>();
        private final List<RectF> opponentTapRects = new ArrayList<RectF>();
        private float downX, downY, lastTouchX, lastTouchY;
        private boolean downInHand = false, dragged = false;
        private final Runnable ticker = new Runnable() {
            @Override public void run() {
                invalidate();
                handler.postDelayed(this, 60);
            }
        };

        GameView() { super(MainActivity.this); }

        void startTicker() {
            handler.removeCallbacks(ticker);
            handler.post(ticker);
        }

        void stopTicker() { handler.removeCallbacks(ticker); }

        private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
        private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }

        // ------------------------------------------------------------ desenho geral

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            viewW = getWidth();
            viewH = getHeight();
            drawBackground(canvas);
            buttons.clear();
            switch (screen) {
                case SCR_MENU: drawMenu(canvas); break;
                case SCR_RULES: drawRules(canvas); break;
                case SCR_GAME: drawGame(canvas); break;
                case SCR_ROUND_END: drawRoundEnd(canvas, false); break;
                case SCR_GAME_END: drawRoundEnd(canvas, true); break;
            }
            if (screen == SCR_GAME && overlay != OV_NONE) drawOverlay(canvas);
            for (Btn b : buttons) drawButton(canvas, b);
        }

        private void drawBackground(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            boolean dark = screen != SCR_MENU && screen != SCR_RULES && side == Card.Side.DARK;
            int[] stops = dark
                    ? new int[]{0xFF07030F, 0xFF160A2E, 0xFF2A0A1E}
                    : new int[]{0xFF14507E, 0xFF176B8A, 0xFF0E5B43};
            LinearGradient grad = new LinearGradient(0, 0, 0, h, stops, null, Shader.TileMode.CLAMP);
            paint.setShader(grad);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            paint.setColor(dark ? 0x55FF7AC0 : 0x33FFD678);
            for (int i = 0; i < 42; i++) {
                float x = (i * 173.3f) % w;
                float y = (i * 311.7f) % h;
                canvas.drawCircle(x, y, dp(1.6f), paint);
            }
            if (screen == SCR_MENU) {
                // metade clara / metade escura, identidade dos dois lados
                paint.setColor(0xAA07030F);
                canvas.drawRect(w / 2f, 0, w, h, paint);
                paint.setColor(0x88FFC94D);
                canvas.drawRect(w / 2f - dp(1.2f), 0, w / 2f + dp(1.2f), h, paint);
            }
        }

        private void text(Canvas canvas, String s, float x, float y, float sizeSp, int color,
                          Paint.Align align, boolean bold) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setTextSize(sp(sizeSp));
            paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            paint.setTextAlign(align);
            canvas.drawText(s, x, y, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }

        private int drawWrapped(Canvas canvas, String s, float x, float y, float maxW,
                                float sizeSp, int color, boolean bold, float lineH) {
            paint.setTextSize(sp(sizeSp));
            paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            String[] words = s.split(" ");
            StringBuilder line = new StringBuilder();
            int lines = 0;
            for (String word : words) {
                String trial = line.length() == 0 ? word : line + " " + word;
                if (paint.measureText(trial) > maxW && line.length() > 0) {
                    text(canvas, line.toString(), x, y + lines * lineH, sizeSp, color,
                            Paint.Align.LEFT, bold);
                    lines++;
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(trial);
                }
            }
            if (line.length() > 0) {
                text(canvas, line.toString(), x, y + lines * lineH, sizeSp, color,
                        Paint.Align.LEFT, bold);
                lines++;
            }
            return lines;
        }

        private void pill(Canvas canvas, RectF r, int fill, int stroke) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
            if (stroke != 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                paint.setColor(stroke);
                canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private void addBtn(String id, String label, float x, float y, float w, float h,
                            boolean enabled, int style) {
            buttons.add(new Btn(id, label, new RectF(x, y, x + w, y + h), enabled, style));
        }

        private void drawButton(Canvas canvas, Btn b) {
            RectF r = b.rect;
            // sombra
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x55000000);
            canvas.drawRoundRect(new RectF(r.left, r.top + dp(3), r.right, r.bottom + dp(3)),
                    dp(16), dp(16), paint);
            int fill, txt;
            if (b.style >= 10) {
                Card.Color[] cols = GameEngine.colorsOf(side);
                fill = colorValue(cols[b.style - 10]);
                txt = isLightText(cols[b.style - 10]) ? INK : Color.WHITE;
            }
            else if (!b.enabled) { fill = 0xFF3A4763; txt = 0xFF9FB0CC; }
            else if (b.style == 1) { fill = GOLD; txt = INK; }
            else if (b.style == 2) { fill = 0xFFD62839; txt = Color.WHITE; }
            else if (b.style == 3) { fill = 0xFF1E6EC8; txt = Color.WHITE; }
            else { fill = 0xEEFFFFFF; txt = INK; }
            paint.setColor(fill);
            canvas.drawRoundRect(r, dp(16), dp(16), paint);
            if (b.style == 3 && b.enabled) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2.4f));
                paint.setColor(GOLD);
                canvas.drawRoundRect(r, dp(16), dp(16), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float size = r.height() > dp(52) ? 19 : 15.5f;
            // encolher texto se não couber
            paint.setTextSize(sp(size));
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            while (paint.measureText(b.label) > r.width() - dp(14) && size > 11) {
                size -= 1;
                paint.setTextSize(sp(size));
            }
            text(canvas, b.label, r.centerX(), r.centerY() + sp(size) * 0.36f, size, txt,
                    Paint.Align.CENTER, true);
        }

        // ------------------------------------------------------------ menu

        private void drawMenu(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            // leque: duas cartas do Lado Claro, duas do Lado Escuro
            Card[] logoCards = {
                    new Card(new Card.Face(Card.Side.LIGHT, Card.Color.RED, Card.Kind.NUMBER, 7),
                             new Card.Face(Card.Side.DARK, Card.Color.PINK, Card.Kind.NUMBER, 7)),
                    new Card(new Card.Face(Card.Side.LIGHT, Card.Color.YELLOW, Card.Kind.FLIP, -1),
                             new Card.Face(Card.Side.DARK, Card.Color.TEAL, Card.Kind.FLIP, -1)),
                    new Card(new Card.Face(Card.Side.LIGHT, Card.Color.GREEN, Card.Kind.REVERSE, -1),
                             new Card.Face(Card.Side.DARK, Card.Color.ORANGE, Card.Kind.DRAW_FIVE, -1)),
                    new Card(new Card.Face(Card.Side.LIGHT, Card.Color.BLUE, Card.Kind.DRAW_ONE, -1),
                             new Card.Face(Card.Side.DARK, Card.Color.PURPLE, Card.Kind.SKIP_ALL, -1))};
            float cw = Math.min(dp(92), w * 0.24f), ch = cw * 1.45f;
            float cy = h * 0.185f;
            float[] angles = {-21, -7, 7, 21};
            for (int i = 0; i < 4; i++) {
                float cx = w / 2f + (i - 1.5f) * cw * 0.62f;
                canvas.save();
                canvas.rotate(angles[i], cx, cy + ch * 0.55f);
                drawCardSide(canvas, logoCards[i], i < 2 ? Card.Side.LIGHT : Card.Side.DARK,
                        cx - cw / 2, cy - ch / 2, cw, ch, false, false);
                canvas.restore();
            }
            text(canvas, "UM! VIRA", w / 2, h * 0.345f, 42, CREAM, Paint.Align.CENTER, true);
            text(canvas, "Dois lados, um só baralho — vira tudo!", w / 2, h * 0.378f, 15,
                    0xFFC9D6F2, Paint.Align.CENTER, false);

            float x = dp(22), bw = w - dp(44);
            float y = h * 0.405f;
            y = segmented(canvas, "Adversários", new String[]{"1", "2", "3", "4", "5"},
                    opponents - 1, x, y, bw, "opp");
            y = segmented(canvas, "Dificuldade", new String[]{"Fácil", "Normal", "Difícil"},
                    difficulty, x, y, bw, "diff");
            y = segmented(canvas, "Modo", new String[]{"Ronda rápida", "Até 500"},
                    quickMode ? 0 : 1, x, y, bw, "mode");
            y = segmented(canvas, "Som", new String[]{"Ligado", "Desligado"},
                    soundOn ? 0 : 1, x, y, bw, "sound");

            addBtn("play", "▶  JOGAR", x, y + dp(8), bw, dp(60), true, 1);
            addBtn("rules", "Como jogar", x, y + dp(78), bw, dp(50), true, 0);
            text(canvas, "Partidas: " + statMatches + "  ·  Vitórias: " + statWins
                            + "  ·  Rondas vencidas: " + statRoundsWon,
                    w / 2, y + dp(158), 13.5f, 0xFF9FB0CC, Paint.Align.CENTER, false);
        }

        private float segmented(Canvas canvas, String label, String[] options, int selected,
                                float x, float y, float totalW, String idPrefix) {
            text(canvas, label, x, y + dp(15), 14.5f, 0xFFC9D6F2, Paint.Align.LEFT, true);
            float bw = (totalW - dp(8) * (options.length - 1)) / options.length;
            for (int i = 0; i < options.length; i++) {
                addBtn(idPrefix + i, options[i], x + i * (bw + dp(8)), y + dp(22), bw, dp(42),
                        true, i == selected ? 3 : 0);
            }
            return y + dp(76);
        }

        // ------------------------------------------------------------ regras

        private void drawRules(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            text(canvas, "Como jogar", w / 2, dp(52), 28, CREAM, Paint.Align.CENTER, true);
            String[] lines = {
                    "🎯 Objetivo: ser o primeiro a ficar sem cartas.",
                    "🃏 Baralho de 112 cartas de dupla face. Começa no",
                    "     Lado Claro (moldura branca): vermelho, amarelo,",
                    "     verde e azul, números 1-9 (sem zeros).",
                    "🌙 O Lado Escuro (moldura negra) tem rosa,",
                    "     turquesa, laranja e roxo — e cartas mais",
                    "     pesadas.",
                    "👀 Como no jogo físico, vês o OUTRO LADO das",
                    "     cartas dos adversários, em pequeno junto a",
                    "     cada um — sem lhes poderes mexer. Toca num",
                    "     adversário para veres esse lado ampliado.",
                    "     Eles também veem o outro lado das tuas",
                    "     cartas (tu não o vês), por isso pensa bem",
                    "     antes de virar: podes dar uma mão forte a",
                    "     quem está ao teu lado!",
                    "🎨 Joga carta da mesma cor, número ou símbolo.",
                    "     Sem jogável, compras 1 e podes jogá-la ou",
                    "     guardá-la. Também podes comprar de propósito:",
                    "     nesse turno só podes jogar a carta comprada.",
                    "⟳ VIRA: só sobre a cor em jogo ou outra Vira.",
                    "     Vira tudo — montes e mãos passam para o outro",
                    "     lado, e o novo topo é a carta que estava no",
                    "     fundo do descarte. Se esse topo for Muda de",
                    "     Cor, quem jogou a Vira escolhe a cor nova.",
                    "☀ Lado Claro: +1 compra 1; Saltar; Inverter;",
                    "     Muda de Cor; Muda de Cor +2 (só sem carta da",
                    "     cor em jogo; desafia-se: ilegal = quem jogou",
                    "     compra 2; legal = desafiante compra 4).",
                    "🌙 Lado Escuro: +5 compra 5; Saltar Todos (jogas",
                    "     outra vez); Inverter; Muda de Cor; Muda de",
                    "     Cor e Compra (escolhe a cor e o próximo",
                    "     compra até sair essa cor; desafio: ilegal =",
                    "     quem jogou sofre a compra; legal = desafiante",
                    "     compra até à cor mais 2 extra).",
                    "⇄ Inverter a 2 jogadores funciona como Saltar.",
                    "📣 Ao ficares com 1 carta, toca em UM! Se te",
                    "     esqueceres e te apanharem, compras 2.",
                    "🏆 Pontos pelo lado em que a ronda terminar:",
                    "     números = valor; +1 = 10; +5/Inverter/Saltar/",
                    "     Vira = 20; Saltar Todos = 30; Muda de Cor =",
                    "     40; Muda de Cor +2 = 50; e Compra = 60.",
                    "     Primeiro a 500 vence (ou a ronda rápida).",
                    "💡 Sugestão usa o outro lado visível dos",
                    "     adversários e avisa-te quando virar lhes",
                    "     daria uma mão forte.",
                    "     Formas: ●▲■◆ claro · ♥★✚☾ escuro.",
            };
            float y = dp(86) - rulesScroll;
            for (String line : lines) {
                if (y > dp(60) && y < h - dp(84)) {
                    text(canvas, line, dp(24), y, 15, CREAM, Paint.Align.LEFT, false);
                }
                y += dp(25);
            }
            addBtn("back", "← Voltar", dp(22), h - dp(72), w - dp(44), dp(52), true, 1);
        }

        // ------------------------------------------------------------ mesa

        private void drawGame(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            // barra superior
            text(canvas, side == Card.Side.LIGHT ? "☀ LADO CLARO" : "🌙 LADO ESCURO", dp(16), dp(34), 16,
                    side == Card.Side.LIGHT ? GOLD : 0xFFFF7AC0, Paint.Align.LEFT, true);
            String modeLabel = quickMode ? "Ronda rápida" : "Até 500 · Ronda " + round;
            text(canvas, modeLabel, w / 2, dp(34), 13.5f, 0xFFC9D6F2, Paint.Align.CENTER, false);
            addBtn("pause", "⏸", w - dp(58), dp(12), dp(44), dp(40), overlay == OV_NONE, 0);

            // pontuações
            float chipY = dp(58);
            float chipW = (w - dp(24) - dp(6) * (players.size() - 1)) / players.size();
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                RectF chip = new RectF(dp(12) + i * (chipW + dp(6)), chipY,
                        dp(12) + i * (chipW + dp(6)) + chipW, chipY + dp(30));
                boolean turn = i == currentPlayer && !roundOver;
                pill(canvas, chip, turn ? 0xFFFFC94D : 0x553A4763, turn ? 0 : 0xFF5A6B8C);
                text(canvas, p.name + "  " + p.totalScore, chip.centerX(),
                        chip.centerY() + dp(5), 13, turn ? INK : CREAM, Paint.Align.CENTER, true);
            }

            drawOpponents(canvas);
            drawTable(canvas);
            drawFlipBanner(canvas);
            drawMessage(canvas);
            drawActionButtons(canvas);
            drawHand(canvas);
            drawAnimation(canvas);
        }

        /**
         * Adversários em colunas iguais por baixo das pontuações, cada um
         * com avatar, pílula nome+contagem e leque do lado INATIVO das
         * cartas em miniatura, como no jogo físico: dá para ver cor e
         * símbolo, sem lhes mexer. A legenda "outro lado" aparece uma
         * única vez, centrada, sem se sobrepor a nada. Tocar num
         * adversário amplia a mão dele (só leitura).
         */
        private void drawOpponents(Canvas canvas) {
            float w = getWidth();
            int bots = players.size() - 1;
            opponentTapRects.clear();
            text(canvas, "⟳ outro lado das cartas deles · toca para ampliar",
                    w / 2, dp(LayoutMath.LEGEND_Y_DP), 11, 0xFF9FB0CC,
                    Paint.Align.CENTER, false);
            float slotW = w / bots;
            for (int i = 1; i < players.size(); i++) {
                Player p = players.get(i);
                float cx = slotW * (i - 0.5f);
                boolean turn = i == currentPlayer && !roundOver;

                // avatar
                float ar = dp(LayoutMath.avatarRadiusDp(bots));
                float ay = dp(LayoutMath.OPPONENTS_TOP_DP) + ar;
                if (turn) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(3.5f));
                    paint.setColor(GOLD);
                    canvas.drawCircle(cx, ay, ar + dp(4) + (float) Math.sin(System.currentTimeMillis() / 220.0) * dp(1.6f), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(p.avatarColor);
                canvas.drawCircle(cx, ay, ar, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2.4f));
                paint.setColor(Color.WHITE);
                canvas.drawCircle(cx, ay, ar, paint);
                paint.setStyle(Paint.Style.FILL);
                text(canvas, p.name.substring(0, 1), cx, ay + dp(7),
                        bots >= 5 ? 15 : 17, Color.WHITE, Paint.Align.CENTER, true);
                if (p.hand.size() == 1 && p.saidUno) {
                    float bw = dp(46);
                    float bx = Math.max(dp(2), Math.min(w - bw - dp(2), cx + ar - dp(6)));
                    RectF bubble = new RectF(bx, ay - ar - dp(4), bx + bw, ay - ar + dp(18));
                    pill(canvas, bubble, GOLD, 0);
                    text(canvas, "UM!", bubble.centerX(), bubble.centerY() + dp(5.5f),
                            13.5f, INK, Paint.Align.CENTER, true);
                }

                // pílula nome + contagem (sempre visível, nunca cortada)
                float pillW = Math.min(slotW - dp(8), dp(128));
                float pillTop = ay + ar + dp(5);
                RectF namePill = new RectF(cx - pillW / 2f, pillTop,
                        cx + pillW / 2f, pillTop + dp(24));
                boolean thinking = turn && botScheduled;
                pill(canvas, namePill,
                        p.hand.size() == 1 ? 0xFFD62839 : 0xAA14213D, 0xFF5A6B8C);
                String dots = (System.currentTimeMillis() / 350) % 3 == 0 ? "."
                        : (System.currentTimeMillis() / 350) % 3 == 1 ? ".." : "...";
                String label = slotW >= dp(104)
                        ? p.name + " · " + p.hand.size()
                                + (p.hand.size() == 1 ? " carta" : " cartas")
                        : p.name + " · " + p.hand.size();
                if (thinking) label += " " + dots;
                text(canvas, label, cx, namePill.centerY() + dp(4.5f),
                        bots >= 5 ? 11.5f : 12.5f, Color.WHITE,
                        Paint.Align.CENTER, true);

                // leque do outro lado, ordenado para agrupar cores visíveis
                List<Card> shown = new ArrayList<Card>(p.hand);
                GameEngine.sortHand(shown, side.other());
                int n = Math.max(1, shown.size());
                float cardW = dp(LayoutMath.miniCardWDp(bots));
                int rows = LayoutMath.miniRows(bots, shown.size());
                if (rows > 1) cardW *= 0.88f;
                int perRow = (n + rows - 1) / rows;
                float fanAvail = slotW - dp(8);
                float step = cardW * 0.58f;
                if (perRow > 1 && cardW + step * (perRow - 1) > fanAvail) {
                    step = Math.max(dp(8), (fanAvail - cardW) / (perRow - 1));
                }
                if (perRow > 1 && cardW + step * (perRow - 1) > fanAvail) {
                    cardW = Math.max(dp(17), fanAvail - step * (perRow - 1));
                }
                float cardH = cardW * 1.45f;
                float rowGap = cardH * 0.55f;
                float fanTop = namePill.bottom + dp(6);
                for (int b = 0; b < shown.size(); b++) {
                    int row = b / perRow;
                    int col = b % perRow;
                    int inRow = Math.min(perRow, shown.size() - row * perRow);
                    float fanW = cardW + step * Math.max(0, inRow - 1);
                    float bx = cx - fanW / 2f + col * step;
                    float by = fanTop + row * rowGap;
                    drawMiniFace(canvas, shown.get(b).face(side.other()),
                            bx, by, cardW, cardH);
                }
                float fanBottom = fanTop + cardH + (rows - 1) * rowGap;
                // área de toque para ampliar (só leitura)
                opponentTapRects.add(new RectF(cx - slotW / 2f,
                        dp(LayoutMath.OPPONENTS_TOP_DP), cx + slotW / 2f, fanBottom));
            }
        }

        /**
         * Mini-carta do lado inativo: moldura do lado dela, cor cheia e
         * símbolo grande encostado à esquerda, para continuar legível
         * mesmo com sobreposição forte.
         */
        private void drawMiniFace(Canvas canvas, Card.Face face,
                                  float x, float y, float w, float h) {
            boolean dark = face.side == Card.Side.DARK;
            float radius = w * 0.16f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x55000000);
            canvas.drawRoundRect(new RectF(x + dp(1), y + dp(2), x + w + dp(1), y + h + dp(2)),
                    radius, radius, paint);
            paint.setColor(dark ? 0xFF101018 : Color.WHITE);
            canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
            if (dark) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.1f));
                paint.setColor(0xFF8E6BC8);
                canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float inset = Math.max(dp(2), w * 0.08f);
            RectF inner = new RectF(x + inset, y + inset, x + w - inset, y + h - inset);
            if (face.isWild()) {
                canvas.save();
                Path clip = new Path();
                clip.addRoundRect(inner, radius * 0.8f, radius * 0.8f, Path.Direction.CW);
                canvas.clipPath(clip);
                Card.Color[] cols = GameEngine.colorsOf(face.side);
                canvas.drawRect(inner.left, inner.top, inner.centerX(), inner.centerY(),
                        fillPaint(colorValue(cols[0])));
                canvas.drawRect(inner.centerX(), inner.top, inner.right, inner.centerY(),
                        fillPaint(colorValue(cols[1])));
                canvas.drawRect(inner.left, inner.centerY(), inner.centerX(), inner.bottom,
                        fillPaint(colorValue(cols[2])));
                canvas.drawRect(inner.centerX(), inner.centerY(), inner.right, inner.bottom,
                        fillPaint(colorValue(cols[3])));
                canvas.restore();
            } else {
                paint.setColor(colorValue(face.color));
                canvas.drawRoundRect(inner, radius * 0.8f, radius * 0.8f, paint);
            }
            int symbolColor = face.isWild() ? Color.WHITE
                    : isLightText(face.color) ? INK : Color.WHITE;
            // símbolo na faixa esquerda visível + forma da cor por baixo
            float symSize = face.symbol().length() == 1 ? 13.5f : 11f;
            if (w < dp(24)) symSize -= 1.5f;
            text(canvas, face.symbol(), x + w * 0.30f, y + h * 0.34f, symSize,
                    symbolColor, Paint.Align.CENTER, true);
            if (!face.isWild()) {
                text(canvas, shapeFor(face.color), x + w * 0.30f, y + h * 0.62f, 9.5f,
                        symbolColor, Paint.Align.CENTER, true);
            }
        }

        private void drawTable(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h * 0.47f;
            // mesa oval
            RectF table = new RectF(dp(14), cy - h * 0.135f, w - dp(14), cy + h * 0.135f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x2EFFFFFF);
            canvas.drawOval(table, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(0x66FFC94D);
            canvas.drawOval(table, paint);
            paint.setStyle(Paint.Style.FILL);

            float cardW = Math.min(dp(94), w * 0.245f);
            float cardH = cardW * 1.45f;
            float[] drawA = pileAnchor(true);
            float[] discA = pileAnchor(false);

            // monte de compra
            boolean canDraw = currentPlayer == 0 && overlay == OV_NONE && !roundOver;
            if (canDraw) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(3));
                paint.setColor(GOLD);
                canvas.drawRoundRect(new RectF(drawA[0] - cardW / 2 - dp(5), cy - cardH / 2 - dp(5),
                        drawA[0] + cardW / 2 + dp(5), cy + cardH / 2 + dp(5)), dp(16), dp(16), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            drawCardBack(canvas, drawA[0] - cardW / 2, cy - cardH / 2, cardW, cardH);
            text(canvas, "Comprar · " + drawPile.size(), drawA[0], cy + cardH / 2 + dp(22),
                    12.5f, 0xFFC9D6F2, Paint.Align.CENTER, false);

            // descarte (esconde o topo enquanto ele voa)
            Card top = topCard();
            Card shown = top;
            if (animCard != null && top != null && animCard.id == top.id
                    && System.currentTimeMillis() - animStart < ANIM_MS) {
                shown = discardPile.size() >= 2 ? discardPile.get(discardPile.size() - 2) : null;
            }
            if (shown != null) {
                canvas.save();
                canvas.rotate(-4, discA[0], cy);
                drawCard(canvas, shown, discA[0] - cardW / 2, cy - cardH / 2, cardW, cardH, false, false);
                canvas.restore();
            }
            text(canvas, "Descarte", discA[0], cy + cardH / 2 + dp(22), 12.5f,
                    0xFFC9D6F2, Paint.Align.CENTER, false);

            // direção + cor atual, entre os montes
            text(canvas, direction == 1 ? "↻" : "↺", cx, cy - dp(6), 34, GOLD,
                    Paint.Align.CENTER, true);
            RectF chip = new RectF(cx - dp(58), cy + dp(14), cx + dp(58), cy + dp(46));
            pill(canvas, chip, colorValue(currentColor), Color.WHITE);
            int chipText = isLightText(currentColor) ? INK : Color.WHITE;
            text(canvas, shapeFor(currentColor) + " " + currentColor.label, cx,
                    chip.centerY() + dp(6), 14, chipText, Paint.Align.CENTER, true);
        }

        private void drawFlipBanner(Canvas canvas) {
            long elapsed = System.currentTimeMillis() - flipStart;
            if (flipStart == 0 || elapsed > 1100) return;
            float w = getWidth(), h = getHeight();
            float alpha = elapsed < 200 ? elapsed / 200f
                    : elapsed > 800 ? (1100 - elapsed) / 300f : 1f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((int) (alpha * 0x99) << 24);
            canvas.drawRect(0, h * 0.40f, w, h * 0.545f, paint);
            int col = side == Card.Side.LIGHT ? GOLD : 0xFFFF7AC0;
            paint.setAlpha((int) (alpha * 255));
            text(canvas, "⟳ " + side.label.toUpperCase() + "!",
                    w / 2, h * 0.49f, 34, col, Paint.Align.CENTER, true);
            paint.setAlpha(255);
        }

        private void drawMessage(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            RectF box = new RectF(dp(14), h * 0.615f, w - dp(14), h * 0.615f + dp(58));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC14213D);
            canvas.drawRoundRect(box, dp(16), dp(16), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.4f));
            paint.setColor(0xFF5A6B8C);
            canvas.drawRoundRect(box, dp(16), dp(16), paint);
            paint.setStyle(Paint.Style.FILL);
            drawWrapped(canvas, message, box.left + dp(14), box.top + dp(24),
                    box.width() - dp(28), 14.5f, CREAM, false, dp(20));
        }

        private void drawActionButtons(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float y = h * 0.615f + dp(68);
            float bh = dp(50);
            boolean myTurn = currentPlayer == 0 && overlay == OV_NONE && !roundOver;
            float x = dp(14);
            float totalW = w - dp(28);
            float gap = dp(8);
            float bw = (totalW - gap * 2) / 3f;
            addBtn("draw", "🛒 Comprar", x, y, bw, bh, myTurn, 0);
            addBtn("suggest", "💡 Sugestão", x + bw + gap, y, bw, bh, myTurn, 0);
            if (unoCatchBot >= 0) {
                addBtn("catch", "📣 Apanhar!", x + (bw + gap) * 2, y, bw, bh, true, 2);
            } else {
                boolean unoEnabled = humanUnoPending
                        || (myTurn && players.get(0).hand.size() <= 2);
                addBtn("uno", "UM!", x + (bw + gap) * 2, y, bw, bh, unoEnabled,
                        humanUnoPending ? 2 : 1);
            }
        }

        private List<RectF> computeHandRects() {
            float w = getWidth(), h = getHeight();
            List<Card> hand = players.get(0).hand;
            List<RectF> rects = new ArrayList<RectF>();
            float cardW = Math.min(Math.min(dp(82), w * 0.22f), h * 0.165f);
            float cardH = cardW * 1.45f;
            float bottom = h - dp(12);
            float top = bottom - cardH;
            int n = hand.size();
            if (n == 0) return rects;
            float avail = w - dp(24);
            float step = n == 1 ? 0 : Math.min(dp(52), (avail - cardW) / (n - 1));
            step = Math.max(dp(30), step);
            float totalW = cardW + step * (n - 1);
            float maxScroll = Math.max(0, totalW - avail);
            handScroll = Math.max(0, Math.min(maxScroll, handScroll));
            float startX = totalW <= avail ? (w - totalW) / 2f : dp(12) - handScroll;
            boolean myTurn = currentPlayer == 0 && overlay == OV_NONE && !roundOver;
            for (int i = 0; i < n; i++) {
                Card c = hand.get(i);
                boolean playable = myTurn && GameEngine.isPlayable(c, side, topFace(), currentColor);
                float lift = playable ? dp(16) : 0;
                if (c.id == suggestedCardId) lift += dp(10);
                float x = startX + i * step;
                rects.add(new RectF(x, top - lift, x + cardW, bottom - lift));
            }
            return rects;
        }

        private void drawHand(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            List<Card> hand = players.get(0).hand;
            boolean myTurn = currentPlayer == 0 && overlay == OV_NONE && !roundOver;
            text(canvas, myTurn ? "As tuas cartas — toca numa destacada para jogar"
                            : "As tuas cartas (" + hand.size() + ")",
                    w / 2, h * 0.615f + dp(132), 13.5f,
                    myTurn ? GOLD : 0xFFC9D6F2, Paint.Align.CENTER, true);
            handRects.clear();
            handRects.addAll(computeHandRects());
            for (int i = 0; i < hand.size(); i++) {
                Card c = hand.get(i);
                RectF r = handRects.get(i);
                boolean playable = myTurn && GameEngine.isPlayable(c, side, topFace(), currentColor);
                boolean dim = myTurn && !playable;
                boolean highlighted = c.id == suggestedCardId
                        || (drawnCard != null && c.id == drawnCard.id);
                drawCard(canvas, c, r.left, r.top, r.width(), r.height(), dim, highlighted);
            }
        }

        private void drawAnimation(Canvas canvas) {
            long elapsed = System.currentTimeMillis() - animStart;
            if (elapsed >= ANIM_MS || (animCard == null && !animBack)) return;
            float t = Math.min(1f, elapsed / (float) ANIM_MS);
            float eased = 1f - (1f - t) * (1f - t);
            float x = animFromX + (animToX - animFromX) * eased;
            float y = animFromY + (animToY - animFromY) * eased
                    - (float) Math.sin(t * Math.PI) * dp(26);
            float cw = Math.min(dp(88), getWidth() * 0.23f);
            float ch = cw * 1.45f;
            canvas.save();
            canvas.rotate((t - 0.5f) * 14, x, y);
            if (animBack) drawCardBack(canvas, x - cw / 2, y - ch / 2, cw, ch);
            else if (animCard != null) drawCard(canvas, animCard, x - cw / 2, y - ch / 2, cw, ch, false, false);
            canvas.restore();
        }

        // ------------------------------------------------------------ fim de ronda/jogo

        private void drawRoundEnd(Canvas canvas, boolean gameEnd) {
            float w = getWidth(), h = getHeight();
            int champion = championIndex();
            String title = gameEnd
                    ? (champion == 0 ? "🏆 Ganhaste a partida!" : "🏆 " + players.get(champion).name + " ganhou a partida")
                    : (roundWinner == 0 ? "🎉 Venceste a ronda " + round + "!"
                            : players.get(roundWinner).name + " venceu a ronda " + round);
            drawWrapped(canvas, title, dp(24), h * 0.14f, w - dp(48), 27, CREAM, true, dp(34));
            text(canvas, "+" + roundPoints + " pontos nesta ronda", w / 2, h * 0.14f + dp(76),
                    16, GOLD, Paint.Align.CENTER, true);

            float y = h * 0.30f;
            RectF panel = new RectF(dp(22), y, w - dp(22), y + dp(56) * players.size() + dp(24));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC14213D);
            canvas.drawRoundRect(panel, dp(20), dp(20), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(0xFF5A6B8C);
            canvas.drawRoundRect(panel, dp(20), dp(20), paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                float rowY = y + dp(20) + i * dp(56);
                paint.setColor(p.avatarColor);
                canvas.drawCircle(dp(58), rowY + dp(18), dp(17), paint);
                text(canvas, p.name.substring(0, 1), dp(58), rowY + dp(25), 15, Color.WHITE,
                        Paint.Align.CENTER, true);
                String suffix = i == roundWinner ? "  👑" : "";
                text(canvas, p.name + suffix, dp(88), rowY + dp(25), 17, CREAM,
                        Paint.Align.LEFT, true);
                text(canvas, String.valueOf(p.totalScore), w - dp(48), rowY + dp(25), 19,
                        GOLD, Paint.Align.RIGHT, true);
            }
            float by = panel.bottom + dp(26);
            if (gameEnd) {
                addBtn("again", "▶ Nova partida", dp(22), by, w - dp(44), dp(58), true, 1);
                addBtn("menu", "Menu", dp(22), by + dp(70), w - dp(44), dp(50), true, 0);
                text(canvas, "Partidas: " + statMatches + "  ·  Vitórias: " + statWins
                                + "  ·  Rondas vencidas: " + statRoundsWon,
                        w / 2, by + dp(152), 13.5f, 0xFF9FB0CC, Paint.Align.CENTER, false);
            } else {
                addBtn("nextRound", "▶ Ronda " + (round + 1), dp(22), by, w - dp(44), dp(58), true, 1);
                addBtn("menu", "Menu", dp(22), by + dp(70), w - dp(44), dp(50), true, 0);
            }
        }

        // ------------------------------------------------------------ overlays

        private void drawOverlay(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xAA060D1F);
            canvas.drawRect(0, 0, w, h, paint);
            float pw = Math.min(w - dp(36), dp(380));
            float px = (w - pw) / 2f;

            if (overlay == OV_COLOR) {
                float ph = dp(320);
                float py = (h - ph) / 2f;
                panel(canvas, px, py, pw, ph);
                text(canvas, "Escolhe a cor (" + side.label + ")", w / 2, py + dp(48), 22, CREAM,
                        Paint.Align.CENTER, true);
                Card.Color[] colors = GameEngine.colorsOf(side);
                float bw = (pw - dp(48)) / 2f, bh = dp(92);
                for (int i = 0; i < 4; i++) {
                    float bx = px + dp(16) + (i % 2) * (bw + dp(16));
                    float by = py + dp(72) + (i / 2) * (bh + dp(16));
                    buttons.add(new Btn("color" + i, shapeFor(colors[i]) + " " + colors[i].label,
                            new RectF(bx, by, bx + bw, by + bh), true, 10 + i));
                }
                addBtn("colorCancel", "Cancelar", px + dp(16), py + ph - dp(58), pw - dp(32), dp(44),
                        !pendingStarterColor && !pendingFlipColor, 0);
            } else if (overlay == OV_CHALLENGE) {
                float ph = dp(320);
                float py = (h - ph) / 2f;
                panel(canvas, px, py, pw, ph);
                boolean drawTwo = challengeKind == Card.Kind.WILD_DRAW_TWO;
                text(canvas, drawTwo ? "Muda de Cor +2!" : "Muda de Cor e Compra!",
                        w / 2, py + dp(48), 23, CREAM, Paint.Align.CENTER, true);
                String body = players.get(challengeAttacker).name
                        + " jogou contra ti e escolheu " + challengeColor.label + ". "
                        + (drawTwo
                            ? "Se desafiares e for ilegal, quem jogou compra 2. "
                              + "Se for legal, compras 4 e perdes a vez."
                            : "Se desafiares e for ilegal, quem jogou compra até sair "
                              + challengeColor.label + ". Se for legal, compras até sair "
                              + challengeColor.label + ", mais 2 extra, e perdes a vez.");
                drawWrapped(canvas, body, px + dp(22), py + dp(86), pw - dp(44), 15,
                        0xFFC9D6F2, false, dp(21));
                addBtn("challenge", "⚔ Desafiar", px + dp(16), py + ph - dp(124), pw - dp(32), dp(52), true, 2);
                addBtn("accept", drawTwo ? "Aceitar e comprar 2"
                                : "Aceitar: comprar até " + challengeColor.label,
                        px + dp(16), py + ph - dp(62), pw - dp(32), dp(52), true, 1);
            } else if (overlay == OV_REVEAL) {
                float ph = dp(430);
                float py = (h - ph) / 2f;
                panel(canvas, px, py, pw, ph);
                text(canvas, "◎ Compra até à cor", w / 2, py + dp(46), 22, CREAM,
                        Paint.Align.CENTER, true);
                drawWrapped(canvas, revealTitle, px + dp(22), py + dp(76), pw - dp(44), 14.5f,
                        0xFFC9D6F2, false, dp(20));
                int shown = Math.min(revealCards.size(), 18);
                float cw2 = dp(46), ch2 = cw2 * 1.45f;
                int perRow = 6;
                for (int i = 0; i < shown; i++) {
                    float bx = px + dp(18) + (i % perRow) * (cw2 + dp(8));
                    float by = py + dp(128) + (i / perRow) * (ch2 + dp(8));
                    drawCard(canvas, revealCards.get(i), bx, by, cw2, ch2, false,
                            i == revealCards.size() - 1);
                }
                if (revealCards.size() > shown) {
                    text(canvas, "+ " + (revealCards.size() - shown) + " cartas…",
                            w / 2, py + ph - dp(78), 14, GOLD, Paint.Align.CENTER, true);
                }
                addBtn("revealContinue", "▶ Continuar", px + dp(16), py + ph - dp(62),
                        pw - dp(32), dp(50), true, 1);
            } else if (overlay == OV_DRAW_CHOICE) {
                float ph = dp(380);
                float py = (h - ph) / 2f;
                panel(canvas, px, py, pw, ph);
                text(canvas, "Carta comprada", w / 2, py + dp(46), 23, CREAM,
                        Paint.Align.CENTER, true);
                if (drawnCard != null) {
                    float cw = dp(104), ch = cw * 1.45f;
                    drawCard(canvas, drawnCard, w / 2 - cw / 2, py + dp(62), cw, ch, false, true);
                }
                addBtn("drawPlay", "▶ Jogar esta carta", px + dp(16), py + ph - dp(124), pw - dp(32), dp(52), true, 1);
                addBtn("drawPass", "Guardar e passar", px + dp(16), py + ph - dp(62), pw - dp(32), dp(52), true, 0);
            } else if (overlay == OV_PEEK && peekPlayer >= 1 && peekPlayer < players.size()) {
                Player p = players.get(peekPlayer);
                List<Card> shown = new ArrayList<Card>(p.hand);
                GameEngine.sortHand(shown, side.other());
                float density = getResources().getDisplayMetrics().density;
                LayoutMath.PeekGrid grid = LayoutMath.peekGrid(shown.size(),
                        pw / density, (h - dp(56)) / density);
                float ph = dp(grid.panelH);
                float py = (h - ph) / 2f;
                peekMaxScroll = dp(grid.maxScroll);
                peekScroll = Math.max(0f, Math.min(peekMaxScroll, peekScroll));
                panel(canvas, px, py, pw, ph);
                text(canvas, "👀 Cartas de " + p.name + " (" + shown.size() + ")",
                        w / 2, py + dp(44), 22, CREAM, Paint.Align.CENTER, true);
                drawWrapped(canvas, "É o outro lado das cartas (" + side.other().label
                                + "): o lado que passaria a jogar se o jogo virar. "
                                + "Só para veres — não lhes podes mexer."
                                + (peekMaxScroll > 0 ? " Desliza para veres todas." : ""),
                        px + dp(22), py + dp(72), pw - dp(44), 14,
                        0xFFC9D6F2, false, dp(19));
                // grelha com TODAS as cartas; rola só se a mão não couber
                float gridTop = py + dp(LayoutMath.PEEK_HEADER_DP);
                float gridBottom = py + ph - dp(LayoutMath.PEEK_FOOTER_DP);
                float cw2 = dp(grid.cardW), ch2 = dp(grid.cardH), gap = dp(LayoutMath.PEEK_GAP_DP);
                canvas.save();
                canvas.clipRect(px + dp(6), gridTop - dp(4), px + pw - dp(6), gridBottom + dp(4));
                for (int i = 0; i < shown.size(); i++) {
                    int row = i / grid.perRow;
                    int col = i % grid.perRow;
                    int inRow = Math.min(grid.perRow, shown.size() - row * grid.perRow);
                    float rowW = inRow * cw2 + (inRow - 1) * gap;
                    float bx = px + (pw - rowW) / 2f + col * (cw2 + gap);
                    float by = gridTop + row * (ch2 + gap) - peekScroll;
                    if (by + ch2 < gridTop - dp(4) || by > gridBottom + dp(4)) continue;
                    drawCardSide(canvas, shown.get(i), side.other(), bx, by, cw2, ch2,
                            false, false);
                }
                canvas.restore();
                if (peekMaxScroll > 0) {
                    // barra de rolagem discreta
                    float trackH = gridBottom - gridTop;
                    float thumbH = Math.max(dp(28),
                            trackH * trackH / (trackH + peekMaxScroll));
                    float thumbY = gridTop + (trackH - thumbH)
                            * (peekMaxScroll == 0 ? 0 : peekScroll / peekMaxScroll);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFF5A6B8C);
                    canvas.drawRoundRect(new RectF(px + pw - dp(10), thumbY,
                            px + pw - dp(6), thumbY + thumbH), dp(2), dp(2), paint);
                }
                addBtn("peekClose", "Fechar", px + dp(16), py + ph - dp(60),
                        pw - dp(32), dp(48), true, 1);
            } else if (overlay == OV_PAUSE) {
                float ph = dp(360);
                float py = (h - ph) / 2f;
                panel(canvas, px, py, pw, ph);
                text(canvas, "Pausa", w / 2, py + dp(50), 26, CREAM, Paint.Align.CENTER, true);
                addBtn("resume", "▶ Continuar", px + dp(16), py + dp(76), pw - dp(32), dp(54), true, 1);
                addBtn("restart", "↻ Reiniciar partida", px + dp(16), py + dp(142), pw - dp(32), dp(54), true, 0);
                addBtn("pauseSound", soundOn ? "🔊 Som: ligado" : "🔇 Som: desligado",
                        px + dp(16), py + dp(208), pw - dp(32), dp(54), true, 0);
                addBtn("menu", "Menu principal", px + dp(16), py + dp(274), pw - dp(32), dp(54), true, 0);
            }
        }

        private void panel(Canvas canvas, float x, float y, float w, float h) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xF214213D);
            canvas.drawRoundRect(new RectF(x, y, x + w, y + h), dp(24), dp(24), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(GOLD);
            canvas.drawRoundRect(new RectF(x, y, x + w, y + h), dp(24), dp(24), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // ------------------------------------------------------------ cartas

        private int colorValue(Card.Color c) {
            switch (c) {
                case RED: return 0xFFD62839;
                case YELLOW: return 0xFFF5B000;
                case GREEN: return 0xFF20A054;
                case BLUE: return 0xFF1E6EC8;
                case PINK: return 0xFFEC407A;
                case TEAL: return 0xFF00A8A8;
                case ORANGE: return 0xFFF57C00;
                case PURPLE: return 0xFF7B1FA2;
                default: return 0xFF14213D;
            }
        }

        private boolean isLightText(Card.Color c) {
            return c == Card.Color.YELLOW || c == Card.Color.ORANGE || c == Card.Color.PINK;
        }

        private String shapeFor(Card.Color c) {
            switch (c) {
                case RED: return "●";
                case YELLOW: return "▲";
                case GREEN: return "■";
                case BLUE: return "◆";
                case PINK: return "♥";
                case TEAL: return "★";
                case ORANGE: return "✚";
                case PURPLE: return "☾";
                default: return "✦";
            }
        }

        private void drawCard(Canvas canvas, Card card, float x, float y, float w, float h,
                              boolean dim, boolean highlighted) {
            drawCardSide(canvas, card, side, x, y, w, h, dim, highlighted);
        }

        private void drawCardSide(Canvas canvas, Card card, Card.Side cardSide,
                                  float x, float y, float w, float h,
                                  boolean dim, boolean highlighted) {
            Card.Face face = card.face(cardSide);
            boolean dark = cardSide == Card.Side.DARK;
            float radius = w * 0.14f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66000000);
            canvas.drawRoundRect(new RectF(x + dp(2), y + dp(4), x + w + dp(2), y + h + dp(4)),
                    radius, radius, paint);
            // moldura branca no claro, negra no escuro
            paint.setColor(dark ? 0xFF101018 : Color.WHITE);
            canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
            if (dark) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setColor(0xFF8E6BC8);
                canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float inset = w * 0.07f;
            RectF inner = new RectF(x + inset, y + inset, x + w - inset, y + h - inset);
            if (face.isWild()) {
                canvas.save();
                Path clip = new Path();
                clip.addRoundRect(inner, radius * 0.8f, radius * 0.8f, Path.Direction.CW);
                canvas.clipPath(clip);
                Card.Color[] cols = GameEngine.colorsOf(cardSide);
                canvas.drawRect(inner.left, inner.top, inner.centerX(), inner.centerY(),
                        fillPaint(colorValue(cols[0])));
                canvas.drawRect(inner.centerX(), inner.top, inner.right, inner.centerY(),
                        fillPaint(colorValue(cols[1])));
                canvas.drawRect(inner.left, inner.centerY(), inner.centerX(), inner.bottom,
                        fillPaint(colorValue(cols[2])));
                canvas.drawRect(inner.centerX(), inner.centerY(), inner.right, inner.bottom,
                        fillPaint(colorValue(cols[3])));
                canvas.restore();
            } else {
                paint.setColor(colorValue(face.color));
                canvas.drawRoundRect(inner, radius * 0.8f, radius * 0.8f, paint);
            }
            // oval diagonal: branca no claro, negra no escuro
            canvas.save();
            canvas.rotate(-24, x + w / 2, y + h / 2);
            paint.setColor(dark ? 0xFF101018 : Color.WHITE);
            canvas.drawOval(new RectF(x + w * 0.10f, y + h * 0.22f, x + w * 0.90f, y + h * 0.78f), paint);
            canvas.restore();

            int symbolColor = face.isWild()
                    ? (dark ? Color.WHITE : INK) : colorValue(face.color);
            drawSymbol(canvas, face, x + w / 2, y + h / 2, w * 0.52f, symbolColor);
            int cornerColor = face.isWild() ? Color.WHITE
                    : isLightText(face.color) ? INK : Color.WHITE;
            text(canvas, face.symbol(), x + w * 0.20f, y + h * 0.16f, Math.max(11, w / dp(4.6f)),
                    cornerColor, Paint.Align.CENTER, true);
            canvas.save();
            canvas.rotate(180, x + w / 2, y + h / 2);
            text(canvas, face.symbol(), x + w * 0.20f, y + h * 0.16f, Math.max(11, w / dp(4.6f)),
                    cornerColor, Paint.Align.CENTER, true);
            canvas.restore();
            if (!face.isWild()) {
                text(canvas, shapeFor(face.color), x + w * 0.82f, y + h * 0.15f,
                        Math.max(9, w / dp(6.5f)), cornerColor, Paint.Align.CENTER, true);
            }
            if (dim) {
                paint.setColor(0x7A0B1D3A);
                canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
            }
            if (highlighted) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(3.4f));
                paint.setColor(GOLD);
                canvas.drawRoundRect(new RectF(x - dp(2), y - dp(2), x + w + dp(2), y + h + dp(2)),
                        radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        private Paint fillPaint(int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            return p;
        }

        private void drawSymbol(Canvas canvas, Card.Face face, float cx, float cy,
                                float size, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            switch (face.kind) {
                case SKIP:
                case SKIP_ALL: {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(size * 0.15f);
                    int n = face.kind == Card.Kind.SKIP_ALL ? 2 : 1;
                    for (int i = 0; i < n; i++) {
                        float ox = n == 1 ? cx : cx + (i == 0 ? -size * 0.30f : size * 0.30f);
                        float r = n == 1 ? size * 0.42f : size * 0.30f;
                        canvas.drawCircle(ox, cy, r, paint);
                        float d = r * 0.72f;
                        canvas.drawLine(ox - d, cy + d, ox + d, cy - d, paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case REVERSE: {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(size * 0.13f);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    float aw = size * 0.44f, ah = size * 0.24f;
                    canvas.drawLine(cx - aw, cy - ah, cx + aw, cy - ah, paint);
                    canvas.drawLine(cx + aw, cy - ah, cx + aw - size * 0.20f, cy - ah - size * 0.16f, paint);
                    canvas.drawLine(cx + aw, cy - ah, cx + aw - size * 0.20f, cy - ah + size * 0.16f, paint);
                    canvas.drawLine(cx + aw, cy + ah, cx - aw, cy + ah, paint);
                    canvas.drawLine(cx - aw, cy + ah, cx - aw + size * 0.20f, cy + ah - size * 0.16f, paint);
                    canvas.drawLine(cx - aw, cy + ah, cx - aw + size * 0.20f, cy + ah + size * 0.16f, paint);
                    paint.setStrokeCap(Paint.Cap.BUTT);
                    paint.setStyle(Paint.Style.FILL);
                    break;
                }
                case FLIP: {
                    // duas setas circulares a virar
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(size * 0.14f);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    RectF arc = new RectF(cx - size * 0.42f, cy - size * 0.42f,
                            cx + size * 0.42f, cy + size * 0.42f);
                    canvas.drawArc(arc, -30, 230, false, paint);
                    canvas.drawArc(arc, 150, 230, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    // pontas das setas
                    float r = size * 0.42f;
                    double a1 = Math.toRadians(200), a2 = Math.toRadians(20);
                    drawArrowHead(canvas, cx + (float) Math.cos(a1) * r,
                            cy + (float) Math.sin(a1) * r, size * 0.20f, 200 + 90);
                    drawArrowHead(canvas, cx + (float) Math.cos(a2) * r,
                            cy + (float) Math.sin(a2) * r, size * 0.20f, 20 + 90);
                    paint.setStrokeCap(Paint.Cap.BUTT);
                    break;
                }
                case WILD:
                case WILD_DRAW_COLOR: {
                    // estrela/roda com os segmentos de cor do lado
                    Card.Color[] cols = GameEngine.colorsOf(face.side);
                    for (int i = 0; i < 4; i++) {
                        paint.setColor(colorValue(cols[i]));
                        Path p = new Path();
                        double a = Math.toRadians(i * 90 - 90);
                        double a1 = a - Math.toRadians(24), a2 = a + Math.toRadians(24);
                        float len = face.kind == Card.Kind.WILD ? size * 0.62f : size * 0.52f;
                        p.moveTo(cx, cy);
                        p.lineTo(cx + (float) Math.cos(a1) * size * 0.30f,
                                cy + (float) Math.sin(a1) * size * 0.30f);
                        p.lineTo(cx + (float) Math.cos(a) * len,
                                cy + (float) Math.sin(a) * len);
                        p.lineTo(cx + (float) Math.cos(a2) * size * 0.30f,
                                cy + (float) Math.sin(a2) * size * 0.30f);
                        p.close();
                        canvas.drawPath(p, paint);
                    }
                    if (face.kind == Card.Kind.WILD_DRAW_COLOR) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(size * 0.10f);
                        paint.setColor(color);
                        canvas.drawCircle(cx, cy, size * 0.60f, paint);
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(color);
                        canvas.drawCircle(cx, cy, size * 0.13f, paint);
                    }
                    break;
                }
                default: {
                    String sym = face.symbol();
                    float textSize = size * (sym.length() == 1 ? 1.05f : 0.82f);
                    paint.setTextSize(textSize);
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setColor(color);
                    canvas.drawText(sym, cx, cy + textSize * 0.36f, paint);
                    paint.setTextAlign(Paint.Align.LEFT);
                    break;
                }
            }
        }

        private void drawArrowHead(Canvas canvas, float x, float y, float size, double angleDeg) {
            double a = Math.toRadians(angleDeg);
            Path p = new Path();
            p.moveTo(x + (float) Math.cos(a) * size, y + (float) Math.sin(a) * size);
            p.lineTo(x + (float) Math.cos(a + 2.5) * size, y + (float) Math.sin(a + 2.5) * size);
            p.lineTo(x + (float) Math.cos(a - 2.5) * size, y + (float) Math.sin(a - 2.5) * size);
            p.close();
            canvas.drawPath(p, paint);
        }

        private void drawCardBack(Canvas canvas, float x, float y, float w, float h) {
            boolean dark = side == Card.Side.DARK && screen == SCR_GAME;
            float radius = w * 0.14f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66000000);
            canvas.drawRoundRect(new RectF(x + dp(2), y + dp(3), x + w + dp(2), y + h + dp(3)),
                    radius, radius, paint);
            paint.setColor(dark ? 0xFF101018 : Color.WHITE);
            canvas.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, paint);
            float inset = w * 0.07f;
            RectF inner = new RectF(x + inset, y + inset, x + w - inset, y + h - inset);
            LinearGradient grad = new LinearGradient(inner.left, inner.top, inner.right, inner.bottom,
                    dark ? new int[]{0xFF2A0A3E, 0xFF0A1E2E}
                         : new int[]{0xFF176B8A, 0xFF0E5B43},
                    null, Shader.TileMode.CLAMP);
            paint.setShader(grad);
            canvas.drawRoundRect(inner, radius * 0.8f, radius * 0.8f, paint);
            paint.setShader(null);
            canvas.save();
            canvas.rotate(-24, x + w / 2, y + h / 2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(dp(1.6f), w * 0.035f));
            paint.setColor(dark ? 0xFFFF7AC0 : GOLD);
            canvas.drawOval(new RectF(x + w * 0.14f, y + h * 0.26f, x + w * 0.86f, y + h * 0.74f), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.restore();
            if (w > dp(44)) {
                text(canvas, "VIRA", x + w / 2, y + h / 2 + dp(7), Math.max(12, w / dp(3.8f)),
                        dark ? 0xFFFF7AC0 : GOLD, Paint.Align.CENTER, true);
            }
        }

        // ------------------------------------------------------------ toque

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX(), y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastTouchX = x;
                    downY = lastTouchY = y;
                    dragged = false;
                    downInHand = screen == SCR_GAME && overlay == OV_NONE
                            && y > getHeight() - dp(170);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (screen == SCR_GAME && overlay == OV_PEEK) {
                        if (Math.abs(y - downY) > dp(6)) dragged = true;
                        peekScroll = Math.max(0f, Math.min(peekMaxScroll,
                                peekScroll - (y - lastTouchY)));
                        invalidate();
                    } else if (screen == SCR_RULES) {
                        if (Math.abs(y - downY) > dp(6)) dragged = true;
                        rulesScroll = Math.max(0, Math.min(dp(980),
                                rulesScroll - (y - lastTouchY)));
                        invalidate();
                    } else if (downInHand) {
                        float dx = x - lastTouchX;
                        if (Math.abs(x - downX) > dp(10)) dragged = true;
                        if (dragged) {
                            handScroll -= dx;
                            computeHandRects(); // aplica limites
                            invalidate();
                        }
                    }
                    lastTouchX = x;
                    lastTouchY = y;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragged) { dragged = false; return true; }
                    handleTap(x, y);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void handleTap(float x, float y) {
            // botões primeiro (os últimos desenhados estão por cima)
            for (int i = buttons.size() - 1; i >= 0; i--) {
                Btn b = buttons.get(i);
                if (b.enabled && b.rect.contains(x, y)) {
                    onButton(b.id);
                    invalidate();
                    return;
                }
            }
            if (screen != SCR_GAME || overlay != OV_NONE || roundOver) return;
            // adversários: tocar amplia o outro lado das cartas (só leitura)
            for (int i = 0; i < opponentTapRects.size(); i++) {
                if (opponentTapRects.get(i).contains(x, y)) {
                    peekPlayer = i + 1;
                    peekScroll = 0f;
                    overlay = OV_PEEK;
                    invalidate();
                    return;
                }
            }
            // monte de compra
            float[] drawA = pileAnchor(true);
            float cardW = Math.min(dp(94), getWidth() * 0.245f);
            float cardH = cardW * 1.45f;
            if (Math.abs(x - drawA[0]) < cardW / 2 + dp(8)
                    && Math.abs(y - getHeight() * 0.47f) < cardH / 2 + dp(8)) {
                humanDraw();
                return;
            }
            // cartas da mão (a da direita está por cima)
            List<RectF> rects = computeHandRects();
            List<Card> hand = players.get(0).hand;
            for (int i = Math.min(rects.size(), hand.size()) - 1; i >= 0; i--) {
                if (rects.get(i).contains(x, y)) {
                    humanPlay(hand.get(i));
                    return;
                }
            }
        }

        private void onButton(String id) {
            if (id.startsWith("opp")) {
                opponents = Integer.parseInt(id.substring(3)) + 1;
                savePrefs();
            } else if (id.startsWith("diff")) {
                difficulty = Integer.parseInt(id.substring(4));
                savePrefs();
            } else if (id.equals("mode0")) { quickMode = true; savePrefs(); }
            else if (id.equals("mode1")) { quickMode = false; savePrefs(); }
            else if (id.equals("sound0")) { soundOn = true; savePrefs(); soundPlay(); }
            else if (id.equals("sound1")) { soundOn = false; savePrefs(); }
            else if (id.equals("play") || id.equals("again") || id.equals("restart")) {
                overlay = OV_NONE;
                startMatch();
            } else if (id.equals("rules")) { screen = SCR_RULES; rulesScroll = 0; }
            else if (id.equals("back")) { screen = SCR_MENU; }
            else if (id.equals("menu")) {
                generation++;
                overlay = OV_NONE;
                screen = SCR_MENU;
            } else if (id.equals("nextRound")) {
                round++;
                startRound();
            } else if (id.equals("peekClose")) {
                overlay = OV_NONE;
                peekPlayer = -1;
                scheduleTurn();
            } else if (id.equals("pause")) { overlay = OV_PAUSE; }
            else if (id.equals("resume")) { overlay = OV_NONE; scheduleTurn(); }
            else if (id.equals("pauseSound")) { soundOn = !soundOn; savePrefs(); }
            else if (id.equals("draw")) { humanDraw(); }
            else if (id.equals("suggest")) { doSuggestion(); }
            else if (id.equals("uno")) { onUnoButton(); }
            else if (id.equals("catch")) { onCatchButton(); }
            else if (id.startsWith("color") && !id.equals("colorCancel")) {
                int idx = Integer.parseInt(id.substring(5));
                onColorChosen(GameEngine.colorsOf(side)[idx]);
            } else if (id.equals("colorCancel")) {
                if (pendingStarterColor || pendingFlipColor) return;
                overlay = OV_NONE;
                pendingWildCard = null;
            } else if (id.equals("challenge")) {
                resolveChallenge(challengeAttacker, 0, challengeWasLegal);
            } else if (id.equals("accept")) {
                overlay = OV_NONE;
                acceptPenalty(challengeAttacker, 0);
            } else if (id.equals("revealContinue")) {
                overlay = OV_NONE;
                Runnable cont = revealContinuation;
                revealContinuation = null;
                if (cont != null) scheduleDelayed(cont, 350);
            } else if (id.equals("drawPlay")) {
                overlay = OV_NONE;
                Card c = drawnCard;
                drawnCard = null;
                if (c != null) humanPlay(c);
            } else if (id.equals("drawPass")) {
                overlay = OV_NONE;
                drawnCard = null;
                suspicionAgainstHuman = Math.min(1.0, suspicionAgainstHuman + 0.3);
                message = "Guardaste a carta comprada e passas a vez.";
                currentPlayer = GameEngine.nextIndex(0, direction, 1, players.size());
                scheduleDelayed(new Runnable() {
                    @Override public void run() { scheduleTurn(); }
                }, 800);
            }
            invalidate();
        }

        private void onColorChosen(Card.Color color) {
            overlay = OV_NONE;
            if (pendingStarterColor) {
                pendingStarterColor = false;
                currentColor = color;
                message = "Escolheste " + color.label + " para começar.";
                scheduleTurn();
                return;
            }
            if (pendingFlipColor) {
                pendingFlipColor = false;
                currentColor = color;
                message = "⟳ " + side.label + " — escolheste " + color.label + ".";
                scheduleTurn();
                return;
            }
            Card card = pendingWildCard;
            pendingWildCard = null;
            if (card != null) executePlay(0, card, color);
        }

        private void onUnoButton() {
            if (humanUnoPending) {
                humanUnoPending = false;
                players.get(0).saidUno = true;
                message = "UM! 🎉 Disseste a tempo.";
                soundPlay();
                Runnable cont = pendingContinuation;
                pendingContinuation = null;
                if (cont != null) scheduleDelayed(cont, 500);
                invalidate();
                return;
            }
            if (currentPlayer == 0 && players.get(0).hand.size() == 2) {
                preCalledUno = true;
                message = "UM! preparado — joga a penúltima carta. 🎉";
                soundPlay();
                invalidate();
            }
        }

        private void onCatchButton() {
            if (unoCatchBot < 0) return;
            int bot = unoCatchBot;
            unoCatchBot = -1;
            drawCards(bot, 2, true);
            message = "Apanhaste " + players.get(bot).name
                    + " sem dizer UM!: compra 2 cartas. 😄";
            soundAction();
            Runnable cont = pendingContinuation;
            pendingContinuation = null;
            if (cont != null) scheduleDelayed(cont, 900);
            invalidate();
        }
    }
}
