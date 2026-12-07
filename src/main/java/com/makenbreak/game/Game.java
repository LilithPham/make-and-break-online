package com.makenbreak.game;

import com.makenbreak.model.Board;
import com.makenbreak.model.Block;
import com.makenbreak.model.Card;
import com.makenbreak.model.Orientation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.LongSupplier;

/**
 * One game of Make 'N' Break, with the official rules, run on the server.
 * The browser only sends wishes ("place block 3 here"); this class decides what really happens,
 * so nobody can cheat. Not thread-safe on its own: the {@code Room} calls it under a lock.
 *
 * <pre>
 *   INTRO (roll the die, start the timer) → BUILD (against the clock) → SCORE → next builder …
 *   … after every player was the builder {@code rounds} times → OVER
 * </pre>
 */
public final class Game {

    /** If nobody rolls within this time (e.g. the builder lost the connection), the server rolls. */
    public static final long INTRO_TIMEOUT_MS = 30_000;
    /** The score screen moves on by itself after this time. */
    public static final long SCORE_TIMEOUT_MS = 15_000;
    /** The die shows 1, 2 and 3, twice each. */
    private static final int[] DIE = {1, 2, 3, 1, 2, 3};

    private final List<GamePlayer> players;
    private final GameSettings settings;
    private final ScoringRule scoring;
    private final CardSupply supply;
    private final LongSupplier clock;
    private final Random random;
    private final List<GameListener> listeners = new ArrayList<>();
    private final long startedAt;

    private Phase phase = Phase.INTRO;
    private int round = 1;
    private int builder = 0;
    private Turn turn;
    private long deadline;           // when INTRO or SCORE move on by themselves
    private Map<String, Object> lastResult;

    public Game(List<GamePlayer> players, GameSettings settings, List<Card> cards, LongSupplier clock, Random random) {
        if (players.isEmpty() || players.size() > 4) throw new IllegalArgumentException("1–4 players");
        this.players = List.copyOf(players);
        this.settings = settings;
        this.scoring = settings.kids() ? new ScoringRule.OnePointEach() : new ScoringRule.PrintedPoints();
        this.supply = CardSupply.create(settings.kids(), cards, random);
        this.clock = clock;
        this.random = random;
        this.startedAt = clock.getAsLong();
        startIntro();
    }

    /* ============================ queries ============================ */

    public Phase phase() { return phase; }

    public int round() { return round; }

    public GameSettings settings() { return settings; }

    public List<GamePlayer> players() { return players; }

    public Turn turn() { return turn; }

    public long startedAt() { return startedAt; }

    public GamePlayer builder() { return players.get(builder); }

    public boolean isOver() { return phase == Phase.OVER; }

    /** The left neighbour of the builder operates the timer (the builder in a solo game). */
    public GamePlayer timerKeeper() { return players.get(nextActive(builder)); }

    public void addListener(GameListener l) { listeners.add(l); }

    private void emit(GameEvent e) { for (GameListener l : listeners) l.onEvent(this, e); }

    /** Players ranked by points, then by completed cards. */
    public List<GamePlayer> ranking() {
        return players.stream()
                .sorted(Comparator.comparingInt(GamePlayer::score).reversed()
                        .thenComparing(Comparator.comparingInt(GamePlayer::cardsBuilt).reversed()))
                .toList();
    }

    /** Everyone still at the table with the top score. */
    public List<GamePlayer> winners() {
        int top = players.stream().filter(p -> !p.hasLeft()).mapToInt(GamePlayer::score).max().orElse(0);
        return players.stream().filter(p -> !p.hasLeft() && p.score() == top).toList();
    }

    /* ============================ moves ============================ */

    /** Step 1 of a turn: roll the die. Allowed for the builder and the timer keeper. */
    public void roll(String userId) {
        requirePhase(Phase.INTRO);
        requireIntroActor(userId);
        if (turn.isRolled()) throw new GameException("alreadyRolled");
        doRoll();
    }

    /** Step 2 of a turn: press START on the timer. The first card is turned up. */
    public void startTimer(String userId) {
        requirePhase(Phase.INTRO);
        requireIntroActor(userId);
        if (!turn.isRolled()) throw new GameException("rollFirst");
        beginBuilding();
    }

    /** The builder drops block {@code id} with its centre at (cx, cy). */
    public Board.PlaceResult place(String userId, int id, Orientation o, int cx, int cy) {
        requireBuilder(userId);
        Board.PlaceResult r = turn.board().place(id, o, cx, cy);
        if (!r.placement().ok()) throw new GameException("noRoom");
        if (r.placed()) {
            emit(new GameEvent.Placed(id));
            checkCard();
        } else {
            emit(new GameEvent.Toppled(id));
        }
        return r;
    }

    /** The builder lifts a block; whatever loses its balance falls back to the tray too. */
    public List<Block> lift(String userId, int id) {
        requireBuilder(userId);
        List<Block> fallen = turn.board().lift(id);
        emit(new GameEvent.Lifted(id, fallen.size()));
        checkCard();
        return fallen;
    }

    public void clearBoard(String userId) {
        requireBuilder(userId);
        turn.board().clear();
        emit(new GameEvent.Cleared());
    }

    /** "Crafty builders" variant: pass the card to the left neighbour, who gets a 1-point chip. */
    public void reject(String userId) {
        requireBuilder(userId);
        if (!settings.reject()) throw new GameException("variantOff");
        if (turn.from() != null) throw new GameException("cannotRejectPassed");
        GamePlayer from = builder();
        int recIndex = nextActive(builder);
        if (recIndex == builder) throw new GameException("variantOff");
        GamePlayer rec = players.get(recIndex);
        boolean recPlaysAgain = recIndex > builder || round < settings.rounds();
        rec.addChip(1);
        if (recPlaysAgain) rec.pending().add(new PendingCard(turn.card(), from.name()));
        else supply.discard(turn.card());
        emit(new GameEvent.CardRejected(from.name(), rec.name(), !recPlaysAgain));
        nextCard();
    }

    /** Leave the score screen and hand over to the next builder. Any player may press it. */
    public void next(String userId) {
        requirePhase(Phase.SCORE);
        if (indexOf(userId) < 0) throw new GameException("notInGame");
        advance();
    }

    /** A player left the room for good: their future turns are skipped. */
    public void playerLeft(String userId) {
        int i = indexOf(userId);
        if (i < 0 || players.get(i).hasLeft()) return;
        players.get(i).markLeft();
        long stillHere = players.stream().filter(p -> !p.hasLeft()).count();
        if (stillHere < (players.size() > 1 ? 2 : 1)) { finish(); return; }   // nobody left to play against
        if (i == builder) {
            if (phase == Phase.BUILD) endTurn();
            else if (phase == Phase.INTRO) advance();
        }
    }

    /**
     * Called by the room's clock several times a second.
     *
     * @return true if something changed and the browsers should get a new state
     */
    public boolean tick() {
        long now = clock.getAsLong();
        switch (phase) {
            case BUILD -> {
                if (now >= turn.endsAt()) { endTurn(); return true; }
            }
            case INTRO -> {
                if (now >= deadline) {
                    if (!turn.isRolled()) doRoll();
                    beginBuilding();
                    return true;
                }
            }
            case SCORE -> {
                if (now >= deadline) { advance(); return true; }
            }
            default -> { }
        }
        return false;
    }

    /* ============================ flow ============================ */

    private void startIntro() {
        phase = Phase.INTRO;
        turn = new Turn(builder);
        deadline = clock.getAsLong() + INTRO_TIMEOUT_MS;
        // "If the deck runs low before the builder starts, shuffle the discards"
        if (supply.topUp(builder(), Board.BLOCK_COUNT)) emit(new GameEvent.Reshuffled());
    }

    private void doRoll() {
        int value = DIE[random.nextInt(DIE.length)];
        turn.setRoll(value, settings.secondsFor(value));
        emit(new GameEvent.Rolled(value, turn.seconds()));
    }

    private void beginBuilding() {
        phase = Phase.BUILD;
        turn.startClock(clock.getAsLong());
        emit(new GameEvent.TimerStarted());
        nextCard();
    }

    private void nextCard() {
        GamePlayer p = builder();
        if (!p.pending().isEmpty()) {
            PendingCard pc = p.pending().remove(0);
            turn.showCard(pc.card(), pc.fromName());
        } else {
            turn.showCard(supply.draw(p), null);
        }
    }

    /** "If the building is correct and time is left, turn up the next card." */
    private void checkCard() {
        if (!turn.board().matches(turn.card())) return;
        turn.complete();
        emit(new GameEvent.CardCompleted(scoring.valueOf(turn.card())));
        nextCard();
    }

    private void endTurn() {
        GamePlayer p = builder();
        phase = Phase.SCORE;
        deadline = clock.getAsLong() + SCORE_TIMEOUT_MS;
        List<PendingCard> lost = new ArrayList<>();
        Card current = turn.card();
        if (current != null && !turn.completed().contains(current)) lost.add(new PendingCard(current, turn.from()));
        lost.addAll(p.pending());                       // unfulfilled rejected cards go to the discards
        p.pending().clear();
        turn.completed().forEach(supply::discard);
        lost.forEach(l -> supply.discard(l.card()));
        int sum = turn.completed().stream().mapToInt(scoring::valueOf).sum();
        p.recordTurn(sum, turn.completed().size());
        turn.board().clear();

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("player", builder);
        r.put("name", p.name());
        r.put("sum", sum);
        r.put("completed", turn.completed().stream().map(Card::toJson).toList());
        r.put("lost", lost.stream().map(PendingCard::toJson).toList());
        lastResult = r;
        emit(new GameEvent.TimeUp(p.name(), sum));
    }

    private void advance() {
        int next = builder;
        int nextRound = round;
        do {
            next++;
            if (next >= players.size()) { next = 0; nextRound++; }
        } while (players.get(next).hasLeft() && nextRound <= settings.rounds());
        if (nextRound > settings.rounds()) { finish(); return; }
        builder = next;
        round = nextRound;
        startIntro();
    }

    private void finish() {
        if (phase == Phase.OVER) return;
        phase = Phase.OVER;
        turn = null;
        emit(new GameEvent.GameOver());
    }

    /* ============================ checks ============================ */

    private void requirePhase(Phase p) {
        if (phase != p) throw new GameException("wrongPhase");
    }

    private void requireBuilder(String userId) {
        requirePhase(Phase.BUILD);
        if (!builder().userId().equals(userId)) throw new GameException("notYourTurn");
        if (clock.getAsLong() >= turn.endsAt()) throw new GameException("timeIsUp");
    }

    private void requireIntroActor(String userId) {
        if (!builder().userId().equals(userId) && !timerKeeper().userId().equals(userId)) {
            throw new GameException("notYourTurn");
        }
    }

    private int indexOf(String userId) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).userId().equals(userId)) return i;
        return -1;
    }

    /** The next seat clockwise whose player is still here (the same seat if nobody else is). */
    private int nextActive(int from) {
        for (int k = 1; k <= players.size(); k++) {
            int i = (from + k) % players.size();
            if (!players.get(i).hasLeft()) return i;
        }
        return from;
    }

    /* ============================ state for the browser ============================ */

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("phase", phase.code());
        m.put("round", Math.min(round, settings.rounds()));
        m.put("rounds", settings.rounds());
        m.put("turn", phase == Phase.OVER ? -1 : builder);
        m.put("timerKeeper", phase == Phase.OVER ? -1 : nextActive(builder));
        m.put("settings", settings.toJson());
        m.put("players", players.stream().map(GamePlayer::toJson).toList());
        m.put("tn", turn == null ? null : turn.toJson(scoring));
        m.put("board", turn == null ? List.of() : turn.board().toJson());
        m.put("decks", supply.counts());
        m.put("deadline", phase == Phase.INTRO || phase == Phase.SCORE ? deadline : 0);
        m.put("last", lastResult);
        if (phase == Phase.OVER) {
            m.put("ranking", ranking().stream().map(p -> players.indexOf(p)).toList());
            m.put("winners", winners().stream().map(p -> players.indexOf(p)).toList());
        }
        return m;
    }
}
