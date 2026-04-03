package dynamicDetection.sbom;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class SbomRunner {

    private static final long TIMEOUT_MINUTES = 5;

    public String run(String projectPath) throws IOException, InterruptedException {
        ProcessBuilder processBuilder = new ProcessBuilder(
                "syft", "dir:" + projectPath, "-o", "cyclonedx-json"
        );
        processBuilder.redirectErrorStream(false);

        Process process = processBuilder.start();
        // Creates thread pool to read stderr asynchronously
        ExecutorService executor = Executors.newSingleThreadExecutor();

        String stdout;
        String stderr;

        try (
            BufferedReader stdoutReader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            BufferedReader stderrReader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))
        ) {
            // Read stderr in a separate thread to avoid deadlocks on large outputs
            Future<String> stderrFuture = executor.submit(
                    () -> stderrReader.lines().collect(Collectors.joining("\n"))
            );
            stdout = stdoutReader.lines().collect(Collectors.joining("\n"));
            stderr = stderrFuture.get();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException("Failed to read Syft stderr output.", e);
        } finally {
            executor.shutdown();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }

        boolean finished = process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            throw new IOException("Syft timed out after " + TIMEOUT_MINUTES + " minutes.");
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            throw new IOException("Syft failed with exit code " + exitCode + ": " + stderr);
        }

        return stdout;
    }
}
