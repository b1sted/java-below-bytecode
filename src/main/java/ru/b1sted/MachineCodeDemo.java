package ru.b1sted;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * Мини-JIT на чистой Java: выделяет страницу через {@code mmap}, кладёт в неё
 * машинный код x86-64 и вызывает её как обычную нативную функцию.
 *
 * <p>Страница сначала создаётся с правами RW, затем переводится в RX по правилу
 * W^X. Вызов рассчитан на System V AMD64 ABI: аргументы приходят в {@code edi}
 * и {@code esi}, результат возвращается в {@code eax}.</p>
 */
public class MachineCodeDemo {
    private static final int PROT_READ = 1;
    private static final int PROT_WRITE = 2;
    private static final int PROT_EXEC = 4;
    private static final int MAP_PRIVATE = 0x02;
    private static final int MAP_ANONYMOUS = 0x20;
    private static final long PAGE_SIZE = 4096L;

    /**
     * Результат исполнения кода: адрес страницы и значение, возвращённое функцией.
     */
    record Execution(long address, int result) {
    }

    public static void main(String[] args) throws Throwable {
        Execution execution = executeAdd();
        System.out.printf(
                "Address: 0x%x | Result from x86-64 opcodes: %d%n",
                execution.address(),
                execution.result()
        );
    }

    /**
     * Исполняет пять байтов машинного кода и возвращает результат сложения.
     *
     * @return адрес страницы и значение {@code 19 + 23}, посчитанное процессором
     */
    static Execution executeAdd() throws Throwable {
        Linker linker = Linker.nativeLinker();
        SymbolLookup stdlib = linker.defaultLookup();

        // void* mmap(void* addr, size_t len, int prot, int flags, int fd, off_t offset)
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

        // int mprotect(void* addr, size_t len, int prot)
        MethodHandle mprotect = linker.downcallHandle(
                stdlib.find("mprotect").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_LONG,
                        ValueLayout.JAVA_INT
                )
        );

        // int munmap(void* addr, size_t len)
        MethodHandle munmap = linker.downcallHandle(
                stdlib.find("munmap").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_LONG
                )
        );

        // 1. Выделяем страницу виртуальной памяти с правами RW
        MemorySegment code = (MemorySegment) mmap.invokeExact(
                MemorySegment.NULL,
                PAGE_SIZE,
                PROT_READ | PROT_WRITE,
                MAP_PRIVATE | MAP_ANONYMOUS,
                -1,
                0L
        );
        if (code.address() == -1L) {
            throw new IllegalStateException("mmap failed");
        }
        code = code.reinterpret(PAGE_SIZE);

        try {
            /* 2. Пишем x86-64 машинный код (System V ABI: int add(int edi, int esi))
             *    89 F8  -> mov eax, edi
             *    01 F0  -> add eax, esi
             *    C3     -> ret
             */
            byte[] opcodes = {
                    (byte) 0x89, (byte) 0xF8,
                    0x01, (byte) 0xF0,
                    (byte) 0xC3
            };
            MemorySegment.copy(opcodes, 0, code, ValueLayout.JAVA_BYTE, 0, opcodes.length);

            // 3. Переводим страницу в RX (W^X: запрещаем запись, разрешаем исполнение)
            int mprotectRes = (int) mprotect.invokeExact(code, PAGE_SIZE, PROT_READ | PROT_EXEC);
            if (mprotectRes != 0) {
                throw new IllegalStateException("mprotect failed: " + mprotectRes);
            }

            // 4. Вызываем участок памяти как функцию
            MethodHandle nativeAdd = linker.downcallHandle(
                    code,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)
            );

            int result = (int) nativeAdd.invokeExact(19, 23);
            return new Execution(code.address(), result);
        } finally {
            // 5. Освобождаем страницу виртуальной памяти
            int munmapRes = (int) munmap.invokeExact(code, PAGE_SIZE);
            if (munmapRes != 0) {
                System.err.println("munmap failed: " + munmapRes);
            }
        }
    }
}
