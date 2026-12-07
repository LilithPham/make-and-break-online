package com.makenbreak.model;

import java.util.List;

/** The five block colours of the box, plus GREY for cards where colour does not matter. */
public enum BlockColor {
    RED, YELLOW, GREEN, BLUE, PURPLE, GREY;

    /** The five real colours, in the order of the 1–5 keyboard shortcuts. */
    public static final List<BlockColor> REAL = List.of(RED, YELLOW, GREEN, BLUE, PURPLE);

    /** The 10 physical blocks: two of every real colour. Block id i has colour PHYSICAL.get(i). */
    public static final List<BlockColor> PHYSICAL = List.of(
            RED, RED, YELLOW, YELLOW, GREEN, GREEN, BLUE, BLUE, PURPLE, PURPLE);

    /** Lower-case name used in JSON and on the client ("red", "grey", …). */
    public String code() { return name().toLowerCase(); }

    public static BlockColor parse(String code) { return BlockColor.valueOf(code.toUpperCase()); }
}
