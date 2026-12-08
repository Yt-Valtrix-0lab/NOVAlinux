package nova.kernel.app;

import android.os.Build;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;

/**
 * Reads real kernel data straight from procfs. Nothing here is mocked:
 * every value comes from /proc or the Android build properties.
 */
public final class KernelInfo {

    private KernelInfo() {
    }

    /** Full one-line kernel banner from /proc/version (fallback: os.version property). */
    public static String fullVersion() {
        String line = readLine("/proc/version");
        if (line == null || line.trim().isEmpty()) {
            String prop = System.getProperty("os.version");
            return prop != null ? "Linux version " + prop : "unknown";
        }
        return line.trim();
    }

    /** Short kernel release, e.g. "6.1.75-android14-..." (2nd token of /proc/version). */
    public static String shortVersion() {
        String full = fullVersion();
        String[] parts = full.split("\\s+");
        return parts.length > 1 ? parts[1] : full;
    }

    /** Kernel command line from /proc/cmdline. */
    public static String cmdline() {
        String line = readLine("/proc/cmdline");
        return (line == null || line.trim().isEmpty()) ? "unavailable" : line.trim();
    }

    /** Seconds since boot from /proc/uptime. */
    public static long uptimeSeconds() {
        String line = readLine("/proc/uptime");
        if (line == null) return -1;
        String[] parts = line.trim().split("\\s+");
        try {
            return (long) Double.parseDouble(parts[0]);
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            return -1;
        }
    }

    /** Primary ABI + SoC hardware, e.g. "arm64-v8a · qcom". */
    public static String hardware() {
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown";
        String hw = (Build.HARDWARE == null || Build.HARDWARE.isEmpty()) ? "unknown" : Build.HARDWARE;
        return abi + " · " + hw;
    }

    private static String readLine(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            return br.readLine();
        } catch (IOException | SecurityException e) {
            return null;
        }
    }
}
