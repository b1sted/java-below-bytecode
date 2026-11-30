package ru.b1sted;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * A mini-JIT in pure Java: allocates a page through {@code mmap}, writes x86-64
 * machine code into it, and calls it like a regular native function.
 *
 * <p>The page is first created with RW permissions and then switched to RX under
 * the W^X rule. The call follows the System V AMD64 ABI: arguments arrive in
 * {@code edi} and {@code esi}, and the result is returned in {@code eax}.</p>
 */
public class MachineCodeDemo {
    private static final int PROT_READ = 1;
    private static final int PROT_WRITE = 2;
    private static final int PROT_EXEC = 4;
    private static final int MAP_PRIVATE = 0x02;
    private static final int MAP_ANONYMOUS = 0x20;
    private static final long PAGE_SIZE = 4096L;

    /**
     * The result of executing the code: the page address and the value returned
     * by the function.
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
     * Executes five bytes of machine code and returns the sum.
     *
     * @return the page address and the value of {@code 19 + 23} computed by the CPU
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

        // 1. Allocate a virtual memory page with RW permissions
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
            /* 2. Write the x86-64 machine code (System V ABI: int add(int edi, int esi))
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

            // 3. Switch the page to RX (W^X: forbid writes, allow execution)
            int mprotectRes = (int) mprotect.invokeExact(code, PAGE_SIZE, PROT_READ | PROT_EXEC);
            if (mprotectRes != 0) {
                throw new IllegalStateException("mprotect failed: " + mprotectRes);
            }

            // 4. Call the memory region as a function
            MethodHandle nativeAdd = linker.downcallHandle(
                    code,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)
            );

            int result = (int) nativeAdd.invokeExact(19, 23);
            return new Execution(code.address(), result);
        } finally {
            // 5. Release the virtual memory page
            int munmapRes = (int) munmap.invokeExact(code, PAGE_SIZE);
            if (munmapRes != 0) {
                System.err.println("munmap failed: " + munmapRes);
            }
        }
    }
}
