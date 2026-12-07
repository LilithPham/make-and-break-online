package com.makenbreak;

import com.makenbreak.TestRunner.Test;
import com.makenbreak.json.Json;
import com.makenbreak.json.JsonException;
import com.makenbreak.json.JsonObject;

import java.util.List;
import java.util.Map;

import static com.makenbreak.TestRunner.equal;
import static com.makenbreak.TestRunner.throwsA;

/** The hand-written JSON reader / writer. */
public class JsonTest {

    @Test
    public void roundTrip() {
        String text = "{\"a\":1,\"b\":[true,false,null],\"c\":\"x\\\"y\\n\",\"d\":-2.5,\"e\":{}}";
        equal(text, Json.write(Json.parse(text)), "write(parse(x)) == x");
    }

    @Test
    public void escapesHtmlAndUnicode() {
        equal("\"\\u003cscript>\"", Json.write("<script>"), "< is escaped");
        equal("ü€", Json.parse("\"\\u00fc\\u20ac\""), "unicode escapes");
    }

    @Test
    public void typedAccess() {
        JsonObject o = JsonObject.parse("{\"n\":42,\"s\":\"hi\",\"l\":[1,2]}");
        equal(42, o.integer("n"), "integer");
        equal("hi", o.str("s"), "string");
        equal(7, o.integer("missing", 7), "fallback");
        equal(List.of(1L, 2L), o.list("l"), "list");
        equal(Map.of(), JsonObject.parse("").raw(), "empty body = empty object");
    }

    @Test
    public void rejectsBrokenJson() {
        for (String bad : List.of("{", "{\"a\" 1}", "[1,]", "tru", "\"open", "{\"a\":1} x", "01x")) {
            throwsA(JsonException.class, () -> Json.parse(bad));
        }
        throwsA(JsonException.class, () -> Json.parse("[".repeat(100) + "]".repeat(100)));   // too deep
    }
}
