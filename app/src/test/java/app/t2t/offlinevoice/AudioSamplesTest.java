package app.t2t.offlinevoice;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class AudioSamplesTest {
    @Test public void rejectsMutedAndConstantMicrophoneSamples() {
        short[] raw = new short[16_000];
        assertFalse(AudioSamples.hasSignal(raw, raw.length, 16_000));
        Arrays.fill(raw, (short) 160);
        assertFalse(AudioSamples.hasSignal(raw, raw.length, 16_000));
    }

    @Test public void acceptsSustainedSoundButRejectsShortClicks() {
        short[] raw = new short[16_000];
        for (int i = 0; i < 16; i++) raw[i] = (short) (i % 2 == 0 ? 1500 : -1500);
        assertFalse(AudioSamples.hasSignal(raw, raw.length, 16_000));
        for (int i = 0; i < 3_000; i++) raw[i] = (short) (200 * Math.sin(i * 0.2));
        assertTrue(AudioSamples.hasSignal(raw, raw.length, 16_000));
    }

    @Test public void trimsToValidSamplesAtFortyEightKhz() {
        short[] raw = {30, 60, 90, 3, 6, 9, 3000, 3000, 3000};
        assertArrayEquals(new short[] {60, 6}, AudioSamples.downsample(raw, 6, 48_000));
    }

    @Test public void resamplingFortyFourPointOneKhzKeepsConstantSignalAndExpectedDuration() {
        short[] raw = new short[44_100];
        Arrays.fill(raw, (short) -509);
        short[] output = AudioSamples.downsample(raw, raw.length, 44_100);
        assertEquals(16_000, output.length);
        for (short sample : output) assertEquals(-509, sample);
    }
}
