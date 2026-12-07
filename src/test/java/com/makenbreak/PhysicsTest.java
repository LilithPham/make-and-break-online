package com.makenbreak;

import com.makenbreak.TestRunner.Test;
import com.makenbreak.model.Block;
import com.makenbreak.model.Board;
import com.makenbreak.model.Orientation;

import java.util.List;

import static com.makenbreak.TestRunner.check;
import static com.makenbreak.TestRunner.equal;
import static com.makenbreak.TestRunner.throwsA;

/** The balance rule and the build table. */
public class PhysicsTest {

    @Test
    public void blocksFallDownToTheTable() {
        Board b = new Board();
        Board.PlaceResult r = b.place(0, Orientation.H, 5, 8);
        check(r.placed(), "placed");
        equal(0, r.placement().block().y(), "lands on the table");
        equal(4, r.placement().block().x(), "centre cell 5 → left cell 4");
    }

    @Test
    public void lyingBarNeedsItsMiddleOrBothEnds() {
        Board b = new Board();
        b.place(0, Orientation.E, 4, 0);                 // a 1x1 post at x=4
        // lying bar over x=3..5: the middle (x=4) rests on the post → stable
        check(b.place(1, Orientation.H, 4, 1).placed(), "middle support is enough");
        b.clear();
        b.place(0, Orientation.E, 4, 0);
        // lying bar over x=4..6: only its left end rests on the post → topples
        Board.PlaceResult r = b.place(1, Orientation.H, 5, 1);
        check(r.placement().ok() && !r.placement().stable(), "one end only is not enough");
        check(!r.placed(), "the toppled block is not on the table");
        // a bridge over two posts at x=4 and x=6 is stable
        b.place(2, Orientation.E, 6, 0);
        check(b.place(1, Orientation.H, 5, 1).placed(), "a bridge on both ends stands");
    }

    @Test
    public void liftingASupportMakesTheTowerCollapse() {
        Board b = new Board();
        b.place(0, Orientation.V, 3, 1);                 // standing bar at x=3, y=0..2
        b.place(1, Orientation.H, 3, 3);                 // lying on top, middle at x=3
        b.place(2, Orientation.E, 3, 4);                 // a cube on top of that
        equal(3, b.blocks().size(), "three blocks stand");
        List<Block> fallen = b.lift(0);
        equal(2, fallen.size(), "both blocks above fall");
        equal(0, b.blocks().size(), "the table is empty");
    }

    @Test
    public void overlappingDropIsLiftedOnTop() {
        Board b = new Board();
        b.place(0, Orientation.H, 5, 0);
        Board.PlaceResult r = b.place(1, Orientation.H, 5, 0);    // same spot → goes on top
        check(r.placed(), "placed");
        equal(1, r.placement().block().y(), "stacked on the first block");
    }

    @Test
    public void invalidMovesAreRefused() {
        Board b = new Board();
        throwsA(IllegalArgumentException.class, () -> b.place(10, Orientation.H, 5, 0));
        throwsA(IllegalArgumentException.class, () -> b.place(0, Orientation.H, 99, 0));
        b.place(0, Orientation.H, 5, 0);
        throwsA(IllegalArgumentException.class, () -> b.place(0, Orientation.H, 9, 0));
        throwsA(IllegalArgumentException.class, () -> b.lift(7));
    }
}
