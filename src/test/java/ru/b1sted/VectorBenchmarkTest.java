package ru.b1sted;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Проверяет, что все варианты косинусного сходства считают то же самое,
 * что и скалярный цикл. Разный порядок сложений даёт небольшую разницу
 * в младших битах {@code float}, поэтому сравнение идёт с допуском.
 */
class VectorBenchmarkTest {

    private static final float TOLERANCE = 1e-4f;

    @Test
    void vectorKernelsMatchScalarCosine() {
        VectorBenchmark benchmark = new VectorBenchmark();
        benchmark.setup();
        try {
            float expected = benchmark.scalarCosine();

            assertEquals(expected, benchmark.vectorBasicCosine(), TOLERANCE);
            assertEquals(expected, benchmark.vectorOffHeapCosine(), TOLERANCE);
            assertEquals(expected, benchmark.vectorUnrolled2xCosine(), TOLERANCE);
            assertEquals(expected, benchmark.vectorOffHeapUnrolled2xCosine(), TOLERANCE);
        } finally {
            benchmark.tearDown();
        }
    }
}
