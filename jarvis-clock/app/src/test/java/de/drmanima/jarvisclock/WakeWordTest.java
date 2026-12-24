package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Runs the real models on recordings of a synthetic German voice. */
public class WakeWordTest {

    private WakeWord wakeWord;

    @Before
    public void load() throws Exception {
        wakeWord = new WakeWord();
    }

    @After
    public void close() throws Exception {
        wakeWord.close();
    }

    @Test
    public void hearsItsNameSpokenWithDsch() throws Exception {
        assertTrue(hears("hey_dscharvis.wav"));
    }

    @Test
    public void ignoresItsNameSpokenWithJ() throws Exception {
        assertFalse(hears("hey_yarvis.wav"));
    }

    @Test
    public void ignoresOtherSentences() throws Exception {
        assertFalse(hears("guten_morgen.wav"));
    }

    @Test
    public void hearsItsNameOnlyOncePerCall() throws Exception {
        int heard = 0;
        short[] frame = new short[WakeWord.FRAME];
        ByteBuffer sound = recording("hey_dscharvis.wav");
        while (nextFrame(sound, frame)) {
            if (wakeWord.hears(frame)) heard++;
        }
        assertEquals(1, heard);
        assertTrue("and the next time again", hears("hey_dscharvis.wav"));
    }

    private boolean hears(String recording) throws Exception {
        ByteBuffer sound = recording(recording);
        short[] frame = new short[WakeWord.FRAME];
        while (nextFrame(sound, frame)) {
            if (wakeWord.hears(frame)) return true;
        }
        return false;
    }

    /** 16-bit mono samples at 16 kHz. */
    static ByteBuffer recording(String name) throws IOException {
        try (DataInputStream in = new DataInputStream(
                WakeWordTest.class.getResourceAsStream("/" + name))) {
            byte[] wav = in.readAllBytes();
            return ByteBuffer.wrap(wav, 44, wav.length - 44).slice().order(ByteOrder.LITTLE_ENDIAN);
        }
    }

    static boolean nextFrame(ByteBuffer sound, short[] frame) {
        if (sound.remaining() < 2 * frame.length) return false;
        for (int i = 0; i < frame.length; i++) frame[i] = sound.getShort();
        return true;
    }
}
