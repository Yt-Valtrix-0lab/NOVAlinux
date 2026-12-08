package nova.kernel.app;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Real root probe: actually executes "su -c id" and checks whether the
 * resulting shell is uid=0. No simulated results.
 */
public final class RootManager {

    public static final int STATUS_GRANTED = 0;
    public static final int STATUS_DENIED = 1;
    public static final int STATUS_NO_SU = 2;
    public static final int STATUS_TIMEOUT = 3;

    public static final class Result {
        public final int status;
        public final String detail;

        Result(int status, String detail) {
            this.status = status;
            this.detail = detail;
        }
    }

    public interface Callback {
        void onResult(Result result);
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "nova-root-check");
        t.setDaemon(true);
        return t;
    });

    private static final String[] SU_PATHS = {
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/system/sbin/su",
            "/debug_ramdisk/su",
            "/data/adb/magisk/su"
    };

    private RootManager() {
    }

    /** Runs the check on a background thread; the callback fires off the main thread. */
    public static void check(long timeoutMs, Callback callback) {
        EXEC.execute(() -> callback.onResult(runCheck(timeoutMs)));
    }

    private static String findSuPath() {
        for (String path : SU_PATHS) {
            try {
                if (new File(path).exists()) return path;
            } catch (SecurityException ignored) {
                // sandboxed storage, keep probing
            }
        }
        return null;
    }

    private static Result runCheck(long timeoutMs) {
        String suPath = findSuPath();
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", "id");
            pb.redirectErrorStream(true);
            process = pb.start();

            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return new Result(STATUS_TIMEOUT, "su did not answer in " + (timeoutMs / 1000) + "s");
            }

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
            }

            String out = sb.toString().trim();
            int exit = process.exitValue();

            if (out.contains("uid=0")) {
                String via = suPath != null ? suPath : "su (PATH)";
                return new Result(STATUS_GRANTED, "uid=0 · " + via);
            }
            if (exit == 0) {
                return new Result(STATUS_DENIED, "su ran but did not return uid=0");
            }
            String firstLine = out.isEmpty() ? ("exit code " + exit) : out.split("\\n")[0];
            if (firstLine.length() > 70) firstLine = firstLine.substring(0, 70) + "…";
            return new Result(STATUS_DENIED, firstLine);
        } catch (IOException e) {
            return new Result(STATUS_NO_SU, "no su binary found on this device");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(STATUS_TIMEOUT, "check interrupted");
        } finally {
            if (process != null) process.destroy();
        }
    }
}
