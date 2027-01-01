package org.reilennux.swipefotos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ProgressCodecTest {

    @Test
    public void roundTripPreservesOrderAndDecisions() {
        List<ProgressCodec.Entry> input = Arrays.asList(
                new ProgressCodec.Entry("content://tree/photo1", true),
                new ProgressCodec.Entry("content://tree/photo2", false),
                new ProgressCodec.Entry("content://tree/video1", true)
        );

        List<ProgressCodec.Entry> output = ProgressCodec.decode(ProgressCodec.encode(input));

        assertEquals(input.size(), output.size());
        for (int i = 0; i < input.size(); i++) {
            assertEquals(input.get(i).uri, output.get(i).uri);
            assertEquals(input.get(i).delete, output.get(i).delete);
        }
    }

    @Test
    public void blankAndNullDecodeToEmpty() {
        assertTrue(ProgressCodec.decode(null).isEmpty());
        assertTrue(ProgressCodec.decode("").isEmpty());
        assertTrue(ProgressCodec.decode("   ").isEmpty());
        assertTrue(ProgressCodec.decode(ProgressCodec.encode(Collections.emptyList())).isEmpty());
    }

    @Test
    public void malformedLinesAreIgnored() {
        String raw = "sin-tab\n"
                + "\tcontent://vacio\n"
                + "1\t\n"
                + "0\tcontent://ok\n"
                + "basura\totra\n"
                + "1\tcontent://final\n";

        List<ProgressCodec.Entry> output = ProgressCodec.decode(raw);

        assertEquals(3, output.size());
        assertEquals("content://ok", output.get(0).uri);
        assertEquals(false, output.get(0).delete);
        assertEquals("otra", output.get(1).uri);
        assertEquals(false, output.get(1).delete);
        assertEquals("content://final", output.get(2).uri);
        assertEquals(true, output.get(2).delete);
    }
}
