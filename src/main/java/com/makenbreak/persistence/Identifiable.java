package com.makenbreak.persistence;

/** Anything stored in a {@link Repository} has a unique id. */
public interface Identifiable {
    String id();
}
