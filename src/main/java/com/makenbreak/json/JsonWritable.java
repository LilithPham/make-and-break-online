package com.makenbreak.json;

/** Anything that knows how to describe itself as JSON (a Map, List, String, Number, …). */
public interface JsonWritable {
    Object toJson();
}
