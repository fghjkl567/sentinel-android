import dev.sentinel.android.SpectrumAnalyzer;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.Locale;

/** Host-JVM smoke benchmark. Per-thread CPU time excludes time waiting for other builds. */
public class SpectrumBenchmark {
    private static final ThreadMXBean TIMER = ManagementFactory.getThreadMXBean();
    private static volatile double sink;

    private static long sample(short[] frame, int rate) {
        long start = TIMER.getCurrentThreadCpuTime();
        for (int i = 0; i < 120; i++) {
            sink = SpectrumAnalyzer.INSTANCE.analyze(frame, frame.length, rate).get(3);
        }
        return (TIMER.getCurrentThreadCpuTime() - start) / 120;
    }

    public static void main(String[] args) {
        if (!TIMER.isCurrentThreadCpuTimeSupported()) throw new UnsupportedOperationException();
        if (!TIMER.isThreadCpuTimeEnabled()) TIMER.setThreadCpuTimeEnabled(true);
        System.out.println("rate_hz,frame_samples,median_cpu_ns,p95_cpu_ns");
        for (int rate : new int[]{16000, 48000}) {
            short[] frame = new short[rate == 16000 ? 2048 : 4096];
            for (int i = 0; i < frame.length; i++) {
                frame[i] = (short) (16000 * Math.sin(2 * Math.PI * 1000 * i / rate));
            }
            for (int i = 0; i < 10; i++) sample(frame, rate);
            long[] times = new long[21];
            for (int i = 0; i < times.length; i++) times[i] = sample(frame, rate);
            Arrays.sort(times);
            System.out.printf(Locale.US, "%d,%d,%d,%d%n", rate, frame.length, times[10], times[19]);
        }
    }
}
