package com.makenbreak;

import com.makenbreak.TestRunner.Test;
import com.makenbreak.game.Game;
import com.makenbreak.game.GameEvent;
import com.makenbreak.game.GameException;
import com.makenbreak.game.GamePlayer;
import com.makenbreak.game.GameSettings;
import com.makenbreak.game.Phase;
import com.makenbreak.game.PlayerLevel;
import com.makenbreak.model.Block;
import com.makenbreak.model.BlockColor;
import com.makenbreak.model.Card;
import com.makenbreak.model.CardGenerator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static com.makenbreak.TestRunner.check;
import static com.makenbreak.TestRunner.equal;
import static com.makenbreak.TestRunner.throwsA;

/** The rules engine, driven by a fake clock so no test has to wait. */
public class GameTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<GameEvent> events = new ArrayList<>();

    private Game newGame(GameSettings settings, String... ids) {
        List<GamePlayer> players = new ArrayList<>();
        for (String id : ids) players.add(new GamePlayer(id, id.toUpperCase(), PlayerLevel.PRO, "#000"));
        Game g = new Game(players, settings, CardGenerator.standardDeck(), now::get, new Random(7));
        g.addListener((game, e) -> events.add(e));
        return g;
    }

    /** Builds the current card on the table, block by block, the way a player would. */
    private static void buildCurrentCard(Game g, String userId) {
        Card card = g.turn().card();
        Set<Integer> used = new HashSet<>();
        List<Block> order = card.blocks().stream().sorted(Comparator.comparingInt(Block::y).thenComparingInt(Block::x)).toList();
        for (Block b : order) {
            int id = 0;
            for (int i = 0; i < 10; i++) {
                boolean colourOk = !card.colored() || BlockColor.PHYSICAL.get(i) == b.color();
                if (!used.contains(i) && colourOk) { id = i; break; }
            }
            used.add(id);
            g.place(userId, id, b.orientation(), b.x() + 3 + b.width() / 2, b.y() + b.height() / 2);
        }
    }

    @Test
    public void aWholeTwoPlayerGame() {
        Game g = newGame(new GameSettings(1, List.of(30, 30, 30), false, false, false), "ann", "ben");
        equal(Phase.INTRO, g.phase(), "starts with the die");
        equal("ann", g.builder().userId(), "first seat builds first");
        equal("ben", g.timerKeeper().userId(), "left neighbour keeps the timer");

        throwsA(GameException.class, () -> g.startTimer("ann"));          // roll first
        g.roll("ben");
        throwsA(GameException.class, () -> g.roll("ann"));                // only once
        g.startTimer("ann");
        equal(Phase.BUILD, g.phase(), "building");
        throwsA(GameException.class, () -> g.place("ben", 0, com.makenbreak.model.Orientation.H, 5, 0));   // not ben's turn

        Card first = g.turn().card();
        buildCurrentCard(g, "ann");
        equal(List.of(first), g.turn().completed(), "card completed");
        check(g.turn().card() != first, "next card turned up");
        check(events.stream().anyMatch(e -> e instanceof GameEvent.CardCompleted), "event sent");

        now.addAndGet(31_000);
        check(g.tick(), "time is up");
        equal(Phase.SCORE, g.phase(), "scoring");
        equal(first.points(), g.players().get(0).score(), "ann scored the printed points");

        g.next("ben");
        equal(Phase.INTRO, g.phase(), "ben's turn");
        equal("ben", g.builder().userId(), "ben builds now");
        g.roll("ann");
        g.startTimer("ann");
        now.addAndGet(31_000);
        g.tick();
        g.next("ann");
        equal(Phase.OVER, g.phase(), "after one round the game ends");
        equal("ann", g.winners().get(0).userId(), "ann wins");
    }

    @Test
    public void serverRollsIfNobodyDoes() {
        Game g = newGame(GameSettings.trainingRun(), "solo");
        now.addAndGet(Game.INTRO_TIMEOUT_MS + 1);
        g.tick();
        equal(Phase.BUILD, g.phase(), "started by itself");
        check(g.turn().roll() >= 1 && g.turn().roll() <= 3, "die value 1–3");
    }

    @Test
    public void craftyBuildersPassACard() {
        Game g = newGame(new GameSettings(2, List.of(30, 30, 30), true, false, false), "ann", "ben");
        g.roll("ann");
        g.startTimer("ann");
        Card rejected = g.turn().card();
        g.reject("ann");
        equal(1, g.players().get(1).score(), "ben gets a 1-point chip at once");
        equal(rejected, g.players().get(1).pending().get(0).card(), "ben must build it first");
        now.addAndGet(31_000);
        g.tick();
        g.next("ann");
        g.roll("ann");
        g.startTimer("ben");
        equal(rejected, g.turn().card(), "ben's turn starts with the passed card");
        equal("ANN", g.turn().from(), "and it says who passed it");
        throwsA(GameException.class, () -> g.reject("ben"));        // a passed card cannot be passed again
    }

    @Test
    public void leavingEndsAGameWithoutOpponents() {
        Game g = newGame(GameSettings.standard(), "ann", "ben");
        g.roll("ann");
        g.startTimer("ann");
        g.playerLeft("ben");
        equal(Phase.OVER, g.phase(), "nobody left to play against");
        equal("ann", g.winners().get(0).userId(), "ann stays and wins");
    }

    @Test
    public void littleBuildersScoreOnePointPerCard() {
        Game g = newGame(new GameSettings(1, List.of(30, 30, 30), false, true, false), "kid", "mum");
        g.roll("kid");
        g.startTimer("kid");
        buildCurrentCard(g, "kid");
        now.addAndGet(31_000);
        g.tick();
        equal(1, g.players().get(0).score(), "one point, whatever is printed");
    }
}
