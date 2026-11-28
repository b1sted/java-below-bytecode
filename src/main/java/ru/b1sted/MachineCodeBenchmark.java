package ru.b1sted;

import org.openjdk.jmh.annotations.*;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 10, time = 1)
@Fork(value = 2, jvmArgsAppend = {"--enable-native-access=ALL-UNNAMED"})
public class MachineCodeBenchmark {
    private static final int PROT_READ = 1;
    private static final int PROT_WRITE = 2;
    private static final int PROT_EXEC = 4;
    private static final int MAP_PRIVATE = 0x02;
    private static final int MAP_ANONYMOUS = 0x20;
    private static final long PAGE_SIZE = 4096L;

    private static final MemorySegment CODE_PAGE;
    private static final MethodHandle NATIVE_ADD_STANDARD;
    private static final MethodHandle NATIVE_ADD_CRITICAL;

    static {
        try {
            Linker linker = Linker.nativeLinker();
            SymbolLookup stdlib = linker.defaultLookup();

            MethodHandle mmap = linker.downcallHandle(
                    stdlib.find("mmap").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_LONG
                    )
            );

            MethodHandle mprotect = linker.downcallHandle(
                    stdlib.find("mprotect").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_INT
                    )
            );

            MethodHandle munmap = linker.downcallHandle(
                    stdlib.find("munmap").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_LONG
                    )
            );

            MemorySegment page = (MemorySegment) mmap.invokeExact(
                    MemorySegment.NULL,
                    PAGE_SIZE,
                    PROT_READ | PROT_WRITE,
                    MAP_PRIVATE | MAP_ANONYMOUS,
                    -1,
                    0L
            );
            if (page.address() == -1L) {
                throw new IllegalStateException("mmap failed");
            }

            CODE_PAGE = page.reinterpret(PAGE_SIZE);

            byte[] opcodes = {
                    (byte) 0x89, (byte) 0xF8, // mov eax, edi
                    0x01, (byte) 0xF0,        // add eax, esi
                    (byte) 0xC3               // ret
            };
            MemorySegment.copy(opcodes, 0, CODE_PAGE, ValueLayout.JAVA_BYTE, 0, opcodes.length);

            if ((int) mprotect.invokeExact(CODE_PAGE, PAGE_SIZE, PROT_READ | PROT_EXEC) != 0) {
                throw new IllegalStateException("mprotect failed");
            }

            FunctionDescriptor addDesc = FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
            );
            NATIVE_ADD_STANDARD = linker.downcallHandle(CODE_PAGE, addDesc);
            NATIVE_ADD_CRITICAL = linker.downcallHandle(CODE_PAGE, addDesc, Linker.Option.critical(false));

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    int ignored = (int) munmap.invokeExact(CODE_PAGE, PAGE_SIZE);
                } catch (Throwable ignored) {
                }
            }));
        } catch (Throwable t) {
            throw new ExceptionInInitializerError(t);
        }
    }

    private int x = 19;
    private int y = 23;

    @CompilerControl(CompilerControl.Mode.DONT_INLINE)
    private static int addNoInline(int a, int b) {
        return a + b;
    }

    @Benchmark
    public int javaAddInline() {
        return x + y;
    }

    @Benchmark
    public int javaAddNoInline() {
        return addNoInline(x, y);
    }

    @Benchmark
    public int nativeAddStandard() throws Throwable {
        return (int) NATIVE_ADD_STANDARD.invokeExact(x, y);
    }

    @Benchmark
    public int nativeAddCritical() throws Throwable {
        return (int) NATIVE_ADD_CRITICAL.invokeExact(x, y);
    }
}
