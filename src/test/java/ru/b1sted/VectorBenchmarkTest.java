package ru.b1sted;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks that every cosine similarity variant computes the same result as the
 * scalar loop. A different summation order introduces a small difference in the
 * low bits of {@code float}, so the comparison uses a tolerance.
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
