package ru.b1sted;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Дымовая проверка мини-JIT: страница, полученная через {@code mmap},
 * переводится в RX и исполняется как функция System V AMD64 ABI.
 */
@EnabledOnOs(OS.LINUX)
class MachineCodeDemoTest {

    @Test
    void executesRawX8664Opcodes() throws Throwable {
        assumeTrue(isX8664(), "Мини-JIT рассчитан на x86-64 и System V AMD64 ABI");

        MachineCodeDemo.Execution execution = MachineCodeDemo.executeAdd();

        assertEquals(42, execution.result());
        assumeTrue(execution.address() > 0, "mmap должен вернуть валидный адрес");
    }

    private static boolean isX8664() {
        String arch = System.getProperty("os.arch");
        return "amd64".equals(arch) || "x86_64".equals(arch);
    }
}
