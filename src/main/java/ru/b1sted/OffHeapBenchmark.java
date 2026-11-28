package ru.b1sted;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.reflect.Field;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import sun.misc.Unsafe;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Thread)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 10, time = 1)
// В современных JDK для Unsafe нужен явный флаг допуска
@Fork(value = 2, jvmArgsAppend = {"--sun-misc-unsafe-memory-access=allow"})
public class OffHeapBenchmark {
    private static final int RECORDS = 1_000_000;
    private static final long RECORD_SIZE = 32L;
    private static final long MEMORY_SIZE = RECORDS * RECORD_SIZE;

    private Unsafe unsafe;
    private int[] randomIndices;

    // Заранее выделенные буферы для честного сравнения записи и чтения
    private long unsafePtr;
    private Arena confinedArena;
    private MemorySegment confinedSeg;
    private Arena sharedArena;
    private MemorySegment sharedSeg;
    private MemorySegment globalSeg;

    @Setup(Level.Trial)
    public void setup() throws Exception {
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        unsafe = (Unsafe) f.get(null);

        randomIndices = new int[RECORDS];
        Random rnd = new Random(42);
        for (int i = 0; i < RECORDS; i++) {
            randomIndices[i] = rnd.nextInt(RECORDS);
        }

        unsafePtr = unsafe.allocateMemory(MEMORY_SIZE);
        unsafe.setMemory(unsafePtr, MEMORY_SIZE, (byte) 0);

        confinedArena = Arena.ofConfined();
        confinedSeg = confinedArena.allocate(MEMORY_SIZE);

        sharedArena = Arena.ofShared();
        sharedSeg = sharedArena.allocate(MEMORY_SIZE);

        // WARNING: globalArena не освобождает память, выделяем 1 раз за Trial
        globalSeg = Arena.global().allocate(MEMORY_SIZE);
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        unsafe.freeMemory(unsafePtr);
        confinedArena.close();
        sharedArena.close();
    }

    /*
     * =================================================================
     * 1. Аллокация + запись (включая цену обязательного зануления в FFM)
     * =================================================================
     */

    @Benchmark
    public long allocAndWriteUnsafeRaw() {
        long addr = unsafe.allocateMemory(MEMORY_SIZE);

        for (long i = 0; i < RECORDS; i++) {
            long off = addr + i * RECORD_SIZE;
            unsafe.putLong(off, i);
            unsafe.putDouble(off + 8, 100.5 + i);
            unsafe.putLong(off + 16, 10L);
            unsafe.putLong(off + 24, 1620000000L);
        }

        long check = unsafe.getLong(addr);
        unsafe.freeMemory(addr);

        return check;
    }

    @Benchmark
    public long allocAndWriteFFMConfined() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment seg = arena.allocate(MEMORY_SIZE);

            for (long i = 0; i < RECORDS; i++) {
                long off = i * RECORD_SIZE;
                seg.set(ValueLayout.JAVA_LONG, off, i);
                seg.set(ValueLayout.JAVA_DOUBLE, off + 8, 100.5 + i);
                seg.set(ValueLayout.JAVA_LONG, off + 16, 10L);
                seg.set(ValueLayout.JAVA_LONG, off + 24, 1620000000L);
            }

            return seg.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    /*
     * =================================================================
     * 2. Чистая последовательная запись (без аллокации и memset)
     * =================================================================
     */

    @Benchmark
    public void writePreallocatedUnsafe() {
        for (long i = 0; i < RECORDS; i++) {
            long off = unsafePtr + i * RECORD_SIZE;
            unsafe.putLong(off, i);
            unsafe.putDouble(off + 8, 100.5 + i);
            unsafe.putLong(off + 16, 10L);
            unsafe.putLong(off + 24, 1620000000L);
        }
    }

    @Benchmark
    public void writePreallocatedFFMConfined() {
        for (long i = 0; i < RECORDS; i++) {
            long off = i * RECORD_SIZE;
            confinedSeg.set(ValueLayout.JAVA_LONG, off, i);
            confinedSeg.set(ValueLayout.JAVA_DOUBLE, off + 8, 100.5 + i);
            confinedSeg.set(ValueLayout.JAVA_LONG, off + 16, 10L);
            confinedSeg.set(ValueLayout.JAVA_LONG, off + 24, 1620000000L);
        }
    }

    /*
     * =================================================================
     * 3. Случайное чтение: раскладываем цену безопасности по слоям
     * =================================================================
     */

    @Benchmark
    public long readRandomUnsafe() {
        long acc = 0;

        for (int i = 0; i < RECORDS; i++) {
            long off = unsafePtr + ((long) randomIndices[i] * RECORD_SIZE);
            acc ^= unsafe.getLong(off);
            acc ^= Double.doubleToRawLongBits(unsafe.getDouble(off + 8));
            acc ^= unsafe.getLong(off + 16);
            acc ^= unsafe.getLong(off + 24);
        }

        return acc;
    }

    @Benchmark
    public long readRandomFFMGlobal() {
        long acc = 0;

        for (int i = 0; i < RECORDS; i++) {
            long off = (long) randomIndices[i] * RECORD_SIZE;
            acc ^= globalSeg.get(ValueLayout.JAVA_LONG, off);
            acc ^= Double.doubleToRawLongBits(globalSeg.get(ValueLayout.JAVA_DOUBLE, off + 8));
            acc ^= globalSeg.get(ValueLayout.JAVA_LONG, off + 16);
            acc ^= globalSeg.get(ValueLayout.JAVA_LONG, off + 24);
        }

        return acc;
    }

    @Benchmark
    public long readRandomFFMConfined() {
        long acc = 0;

        for (int i = 0; i < RECORDS; i++) {
            long off = (long) randomIndices[i] * RECORD_SIZE;
            acc ^= confinedSeg.get(ValueLayout.JAVA_LONG, off);
            acc ^= Double.doubleToRawLongBits(confinedSeg.get(ValueLayout.JAVA_DOUBLE, off + 8));
            acc ^= confinedSeg.get(ValueLayout.JAVA_LONG, off + 16);
            acc ^= confinedSeg.get(ValueLayout.JAVA_LONG, off + 24);
        }

        return acc;
    }

    @Benchmark
    public long readRandomFFMShared() {
        long acc = 0;

        for (int i = 0; i < RECORDS; i++) {
            long off = (long) randomIndices[i] * RECORD_SIZE;
            acc ^= sharedSeg.get(ValueLayout.JAVA_LONG, off);
            acc ^= Double.doubleToRawLongBits(sharedSeg.get(ValueLayout.JAVA_DOUBLE, off + 8));
            acc ^= sharedSeg.get(ValueLayout.JAVA_LONG, off + 16);
            acc ^= sharedSeg.get(ValueLayout.JAVA_LONG, off + 24);
        }

        return acc;
    }
}
