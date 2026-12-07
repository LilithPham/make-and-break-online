package com.makenbreak.model;

/**
 * Where a block lands when the builder lets go of it.
 *
 * @param block  the landed position (meaningful only if {@code ok})
 * @param ok     false if there is no free room in that column
 * @param stable false if the block would tip over (balance rule)
 */
public record Placement(Block block, boolean ok, boolean stable) { }
