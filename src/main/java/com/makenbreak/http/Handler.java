package com.makenbreak.http;

/** Handles one API route. Implemented with lambdas / method references in the controllers. */
@FunctionalInterface
public interface Handler {
    Response handle(Request request) throws Exception;
}
