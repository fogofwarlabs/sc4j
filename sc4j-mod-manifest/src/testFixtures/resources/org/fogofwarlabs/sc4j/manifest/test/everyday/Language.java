package demo;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * Uses the language features that call the JDK behind the code: switches, records, enums, lambdas, text concatenation, assertions.
 */
final class Language {
    enum Race {
        TERRAN,
        ZERG {
            @Override
            String getCry() {
                return "hiss";
            }
        };

        String getCry() {
            return "hey";
        }
    }

    sealed interface Shape permits Circle, Square {
    }

    record Circle(int radius) implements Shape {
    }

    record Square(int side) implements Shape {
    }

    record Point(int x, double y, String name, int[] weights) {
    }

    @FunctionalInterface
    interface Joiner<A, B, C> {
        C join(A first, B second);
    }

    /**
     * Names a refused type only as a type argument, which the compiled code keeps in no descriptor.
     */
    private static final Map<String, Path> PLACES = new HashMap<>();

    private static String describe(Object value) {
        return switch (value) {
            case Circle(int radius) when radius > 1 -> "circle" + radius;
            case Square square -> "square" + square.side();
            case Race.ZERG -> "zerg";
            case Race race -> race.getCry();
            case String text -> text;
            case Integer number when number > 3 -> "number" + number;
            case null -> "null";
            default -> "other";
        };
    }

    static String run() {
        StringBuilder text = new StringBuilder();

        for (Object value : new Object[]{new Circle(2), new Square(3), Race.ZERG, Race.TERRAN, "text", 5, 1, null}) {
            text.append(describe(value)).append(',');
        }

        switch (Race.valueOf("TERRAN")) {
            case TERRAN -> text.append(Race.TERRAN.ordinal());
            default -> text.append('?');
        }

        Joiner<Integer, Integer, Integer> sum = Integer::sum;
        Supplier<List<String>> list = ArrayList::new;
        int length = text.length();
        IntUnaryOperator add = value -> value + length;
        Runnable serializable = (Runnable & Serializable) () -> text.append(" run ");

        serializable.run();
        text.append(sum.join(1, 2)).append(list.get()).append(add.applyAsInt(1) > length).append(PLACES.size());
        text.append(new Point(1, 2, "p", null).equals(new Point(1, 2, "p", null))).append(String.format("%03d", 7));

        assert text.length() > 0 : "empty";

        int[] copy = new int[]{1, 2}.clone();
        long[][] grid = new long[3][4];
        var hidden = new Object() {
            private final int value = 7;
        };

        return text.append(copy.length).append(grid[2].length).append(hidden.value).append(Race.class.getEnumConstants().length).toString();
    }

    private Language() {
    }
}
