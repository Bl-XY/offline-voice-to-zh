package app.t2t.offlinevoice;

final class AudioSamples {
    static final int MODEL_RATE = 16_000;
    static final int MAX_SECONDS = 25;

    private AudioSamples() {}

    static boolean hasSignal(short[] samples, int length, int rate) {
        int frame = rate / 50;
        int activeFrames = 0;
        for (int i = 0; i + frame <= length; i += frame) {
            // Remove the DC component before rejecting muted microphones and near silence.
            double sum = 0;
            double squared = 0;
            for (int j = i; j < i + frame; ++j) {
                double sample = samples[j];
                sum += sample;
                squared += sample * sample;
            }
            double mean = sum / frame;
            if (squared / frame - mean * mean >= 40 * 40 && ++activeFrames >= 5) return true;
        }
        return false;
    }

    // Average each output interval. This also removes some high-frequency energy before decimation.
    static short[] downsample(short[] input, int length, int rate) {
        if (rate == MODEL_RATE) return input;
        if (rate < MODEL_RATE) throw new IllegalArgumentException("Unsupported microphone rate");
        short[] output = new short[(int) ((long) length * MODEL_RATE / rate)];
        for (int i = 0; i < output.length; i++) {
            long start = (long) i * rate;
            long end = start + rate;
            int first = (int) (start / MODEL_RATE);
            int last = (int) ((end - 1) / MODEL_RATE);
            long sum = 0;
            for (int j = first; j <= last; j++) {
                long left = Math.max(start, (long) j * MODEL_RATE);
                long right = Math.min(end, (long) (j + 1) * MODEL_RATE);
                sum += input[j] * (right - left);
            }
            output[i] = (short) (sum / rate);
        }
        return output;
    }
}
