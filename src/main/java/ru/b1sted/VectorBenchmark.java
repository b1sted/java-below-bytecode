package ru.b1sted;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;
import org.openjdk.jmh.annotations.*;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Random;
import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 10, time = 1)
@Fork(value = 2, jvmArgsAppend = {"--add-modules", "jdk.incubator.vector"})
public class VectorBenchmark {
    private static final int DIMENSIONS = 1536;
    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_PREFERRED;
    private static final ByteOrder NATIVE_ORDER = ByteOrder.nativeOrder();

    private float[] vectorA;
    private float[] vectorB;

    private Arena arena;
    private MemorySegment segA;
    private MemorySegment segB;

    @Setup(Level.Trial)
    public void setup() {
        vectorA = new float[DIMENSIONS];
        vectorB = new float[DIMENSIONS];
        arena = Arena.ofConfined();
        segA = arena.allocate(ValueLayout.JAVA_FLOAT, DIMENSIONS);
        segB = arena.allocate(ValueLayout.JAVA_FLOAT, DIMENSIONS);

        Random rnd = new Random(42);
        for (int i = 0; i < DIMENSIONS; i++) {
            float a = rnd.nextFloat();
            float b = rnd.nextFloat();
            vectorA[i] = a;
            vectorB[i] = b;
            segA.setAtIndex(ValueLayout.JAVA_FLOAT, i, a);
            segB.setAtIndex(ValueLayout.JAVA_FLOAT, i, b);
        }
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        arena.close();
    }

    @Benchmark
    public float scalarCosine() {
        float dot = 0f, normA = 0f, normB = 0f;

        for (int i = 0; i < DIMENSIONS; i++) {
            float a = vectorA[i];
            float b = vectorB[i];
            dot += a * b;
            normA += a * a;
            normB += b * b;
        }

        return dot / (float) Math.sqrt(normA * normB);
    }

    @Benchmark
    public float vectorBasicCosine() {
        int i = 0;
        int upperBound = SPECIES.loopBound(DIMENSIONS);

        FloatVector vDot = FloatVector.zero(SPECIES);
        FloatVector vNormA = FloatVector.zero(SPECIES);
        FloatVector vNormB = FloatVector.zero(SPECIES);

        for (; i < upperBound; i += SPECIES.length()) {
            FloatVector va = FloatVector.fromArray(SPECIES, vectorA, i);
            FloatVector vb = FloatVector.fromArray(SPECIES, vectorB, i);
            vDot = va.fma(vb, vDot);
            vNormA = va.fma(va, vNormA);
            vNormB = vb.fma(vb, vNormB);
        }

        float dot = vDot.reduceLanes(VectorOperators.ADD);
        float normA = vNormA.reduceLanes(VectorOperators.ADD);
        float normB = vNormB.reduceLanes(VectorOperators.ADD);

        for (; i < DIMENSIONS; i++) {
            dot += vectorA[i] * vectorB[i];
            normA += vectorA[i] * vectorA[i];
            normB += vectorB[i] * vectorB[i];
        }

        return dot / (float) Math.sqrt(normA * normB);
    }

    // Break the FMA dependency chain: two independent accumulators (heap)
    @Benchmark
    public float vectorUnrolled2xCosine() {
        int i = 0;
        int step = SPECIES.length();
        int unrollStep = step * 2;
        int upperBound = DIMENSIONS - (DIMENSIONS % unrollStep);

        FloatVector d0 = FloatVector.zero(SPECIES), d1 = FloatVector.zero(SPECIES);
        FloatVector a0 = FloatVector.zero(SPECIES), a1 = FloatVector.zero(SPECIES);
        FloatVector b0 = FloatVector.zero(SPECIES), b1 = FloatVector.zero(SPECIES);

        for (; i < upperBound; i += unrollStep) {
            FloatVector va0 = FloatVector.fromArray(SPECIES, vectorA, i);
            FloatVector vb0 = FloatVector.fromArray(SPECIES, vectorB, i);
            FloatVector va1 = FloatVector.fromArray(SPECIES, vectorA, i + step);
            FloatVector vb1 = FloatVector.fromArray(SPECIES, vectorB, i + step);

            d0 = va0.fma(vb0, d0);
            a0 = va0.fma(va0, a0);
            b0 = vb0.fma(vb0, b0);

            d1 = va1.fma(vb1, d1);
            a1 = va1.fma(va1, a1);
            b1 = vb1.fma(vb1, b1);
        }

        float dot = d0.add(d1).reduceLanes(VectorOperators.ADD);
        float normA = a0.add(a1).reduceLanes(VectorOperators.ADD);
        float normB = b0.add(b1).reduceLanes(VectorOperators.ADD);

        for (; i < DIMENSIONS; i++) {
            dot += vectorA[i] * vectorB[i];
            normA += vectorA[i] * vectorA[i];
            normB += vectorB[i] * vectorB[i];
        }

        return dot / (float) Math.sqrt(normA * normB);
    }

    // Combo: off-heap MemorySegment + AVX2 without copying into the heap
    @Benchmark
    public float vectorOffHeapCosine() {
        int i = 0;
        int upperBound = SPECIES.loopBound(DIMENSIONS);

        FloatVector vDot = FloatVector.zero(SPECIES);
        FloatVector vNormA = FloatVector.zero(SPECIES);
        FloatVector vNormB = FloatVector.zero(SPECIES);

        for (; i < upperBound; i += SPECIES.length()) {
            long byteOffset = (long) i * Float.BYTES;
            FloatVector va = FloatVector.fromMemorySegment(SPECIES, segA, byteOffset, NATIVE_ORDER);
            FloatVector vb = FloatVector.fromMemorySegment(SPECIES, segB, byteOffset, NATIVE_ORDER);
            vDot = va.fma(vb, vDot);
            vNormA = va.fma(va, vNormA);
            vNormB = vb.fma(vb, vNormB);
        }

        float dot = vDot.reduceLanes(VectorOperators.ADD);
        float normA = vNormA.reduceLanes(VectorOperators.ADD);
        float normB = vNormB.reduceLanes(VectorOperators.ADD);

        for (; i < DIMENSIONS; i++) {
            float a = segA.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            float b = segB.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            dot += a * b;
            normA += a * a;
            normB += b * b;
        }

        return dot / (float) Math.sqrt(normA * normB);
    }

    // Combo x2: off-heap MemorySegment + 2× FMA unrolling on AVX2
    @Benchmark
    public float vectorOffHeapUnrolled2xCosine() {
        int i = 0;
        int step = SPECIES.length();
        int unrollStep = step * 2;
        int upperBound = DIMENSIONS - (DIMENSIONS % unrollStep);

        FloatVector d0 = FloatVector.zero(SPECIES), d1 = FloatVector.zero(SPECIES);
        FloatVector a0 = FloatVector.zero(SPECIES), a1 = FloatVector.zero(SPECIES);
        FloatVector b0 = FloatVector.zero(SPECIES), b1 = FloatVector.zero(SPECIES);

        for (; i < upperBound; i += unrollStep) {
            long off0 = (long) i * Float.BYTES;
            long off1 = (long) (i + step) * Float.BYTES;

            FloatVector va0 = FloatVector.fromMemorySegment(SPECIES, segA, off0, NATIVE_ORDER);
            FloatVector vb0 = FloatVector.fromMemorySegment(SPECIES, segB, off0, NATIVE_ORDER);
            FloatVector va1 = FloatVector.fromMemorySegment(SPECIES, segA, off1, NATIVE_ORDER);
            FloatVector vb1 = FloatVector.fromMemorySegment(SPECIES, segB, off1, NATIVE_ORDER);

            d0 = va0.fma(vb0, d0);
            a0 = va0.fma(va0, a0);
            b0 = vb0.fma(vb0, b0);

            d1 = va1.fma(vb1, d1);
            a1 = va1.fma(va1, a1);
            b1 = vb1.fma(vb1, b1);
        }

        float dot = d0.add(d1).reduceLanes(VectorOperators.ADD);
        float normA = a0.add(a1).reduceLanes(VectorOperators.ADD);
        float normB = b0.add(b1).reduceLanes(VectorOperators.ADD);

        for (; i < DIMENSIONS; i++) {
            float a = segA.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            float b = segB.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            dot += a * b;
            normA += a * a;
            normB += b * b;
        }

        return dot / (float) Math.sqrt(normA * normB);
    }
}
