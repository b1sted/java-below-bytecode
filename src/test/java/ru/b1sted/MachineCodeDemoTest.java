package ru.b1sted;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Smoke check for the mini-JIT: a page obtained through {@code mmap} is switched
 * to RX and executed as a System V AMD64 ABI function.
 */
@EnabledOnOs(OS.LINUX)
class MachineCodeDemoTest {

    @Test
    void executesRawX8664Opcodes() throws Throwable {
        assumeTrue(isX8664(), "the mini-JIT targets x86-64 and the System V AMD64 ABI");

        MachineCodeDemo.Execution execution = MachineCodeDemo.executeAdd();

        assertEquals(42, execution.result());
        assumeTrue(execution.address() > 0, "mmap must return a valid address");
    }

    private static boolean isX8664() {
        String arch = System.getProperty("os.arch");
        return "amd64".equals(arch) || "x86_64".equals(arch);
    }
}
