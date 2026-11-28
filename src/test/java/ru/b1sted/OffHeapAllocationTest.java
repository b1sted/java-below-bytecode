package ru.b1sted;

import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Фиксирует обещание FFM API, на котором держится разбор цены аллокации:
 * {@code Arena.allocate} возвращает полностью занулённый сегмент.
 */
class OffHeapAllocationTest {

    @Test
    void confinedArenaReturnsZeroedMemory() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment segment = arena.allocate(4096);

            for (long offset = 0; offset < segment.byteSize(); offset++) {
                assertEquals((byte) 0, segment.get(ValueLayout.JAVA_BYTE, offset));
            }
        }
    }
}
