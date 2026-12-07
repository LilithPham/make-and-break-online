package com.makenbreak.json;

/** Thrown when a text is not valid JSON or does not have the expected shape. */
public class JsonException extends RuntimeException {
    public JsonException(String message) { super(message); }
}
