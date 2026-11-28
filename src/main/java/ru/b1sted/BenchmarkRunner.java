package ru.b1sted;

import org.openjdk.jmh.Main;

/**
 * Точка входа JMH для запуска бенчмарков из IDE без сборки shaded-JAR.
 */
public class BenchmarkRunner {
    public static void main(String[] args) throws Exception {
        Main.main(args);
    }
}
