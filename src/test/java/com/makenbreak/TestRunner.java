package com.makenbreak;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;

/**
 * A very small test framework (so the project needs no JUnit download):
 * methods marked {@link Test} are found by reflection and run one by one.
 * Run with {@code ./test.sh}; the exit code is 1 if any test fails.
 */
public final class TestRunner {

    /** Marks a test method: public, no parameters, throws on failure. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    public @interface Test { }

    /* ---------------- assertions ---------------- */

    public static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void equal(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
    }

    /** Expects the code to throw an exception of the given type. */
    public static <T extends Throwable> T throwsA(Class<T> type, Runnable code) {
        try {
            code.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }

    /* ---------------- runner ---------------- */

    public static void main(String[] args) throws Exception {
        List<Class<?>> suites = List.of(PhysicsTest.class, DeckTest.class, JsonTest.class, SecurityTest.class,
                GameTest.class, ServerTest.class);
        int passed = 0, failed = 0;
        for (Class<?> suite : suites) {
            System.out.println(suite.getSimpleName());
            for (Method m : suite.getDeclaredMethods()) {
                if (!m.isAnnotationPresent(Test.class)) continue;
                Object instance = suite.getDeclaredConstructor().newInstance();
                long t0 = System.nanoTime();
                try {
                    m.invoke(instance);
                    passed++;
                    System.out.printf("  ok    %s (%d ms)%n", m.getName(), (System.nanoTime() - t0) / 1_000_000);
                } catch (InvocationTargetException e) {
                    failed++;
                    System.out.println("  FAIL  " + m.getName() + ": " + e.getCause());
                    if (!(e.getCause() instanceof AssertionError)) e.getCause().printStackTrace(System.out);
                }
            }
        }
        System.out.printf("%n%d passed, %d failed%n", passed, failed);
        System.exit(failed == 0 ? 0 : 1);
    }
}
