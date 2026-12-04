package vn.labaccess.desktop;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class CryptoInspectorSimulator implements AutoCloseable {
    private final Path root;
    private final Path directory;
    private final Path image;
    private final int port;
    private Process simulator;
    private int sequence;

    CryptoInspectorSimulator(Path root, Path directory) throws Exception {
        this.root = root;
        this.directory = directory;
        Files.createDirectories(directory);
        image = directory.resolve("private-card.eeprom");
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        start();
    }

    int port() { return port; }

    void restart() throws Exception {
        stop();
        if (!Files.isRegularFile(image) || Files.size(image) == 0) {
            throw new AssertionError("Simulator did not export EEPROM");
        }
        start();
    }

    private void start() throws Exception {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getenv("JC_HOME_SIMULATOR"),
                "runtime", "bin", "jcsw.exe").toString(), "-p=" + port, "-o=" + image, "-log_level=fine"));
        if (Files.exists(image)) { command.add("-i=" + image); }
        simulator = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        CountDownLatch ready = new CountDownLatch(1);
        Thread drain = new Thread(() -> {
            try (BufferedReader output = new BufferedReader(new InputStreamReader(simulator.getInputStream(),
                    StandardCharsets.UTF_8))) {
                String line;
                while ((line = output.readLine()) != null) {
                    if (line.contains("server ready on port #" + port)) { ready.countDown(); }
                    if (line.contains("Exception") || line.contains("transient") || line.contains("memory")) {
                        System.err.println("SIMULATOR DIAGNOSTIC " + line);
                    }
                }
            } catch (java.io.IOException failure) {
                if (simulator.isAlive()) { throw new IllegalStateException("Simulator output failed", failure); }
            }
        }, "crypto-simulator-output-discard");
        drain.setDaemon(true);
        drain.start();
        if (!ready.await(30, TimeUnit.SECONDS)) {
            throw new AssertionError("Isolated Simulator was not ready");
        }
    }

    void install(Path cap, char[] admin) throws Exception {
        Path log = directory.resolve("install-" + sequence++ + ".log");
        List<String> arguments = new ArrayList<>(List.of("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
                "-File", root.resolve("applet/scripts/install.ps1").toString(), "-CapPath", cap.toString(),
                "-Port", Integer.toString(port), "-PinStdin"));
        if (cap.toString().contains("variants")) {
            arguments.addAll(List.of("-PackageAid", "F04C414202", "-AppletAid", "F04C4142020101",
                    "-InstanceAid", "F04C4142020101"));
        }
        Process install = new ProcessBuilder(arguments).directory(root.toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try (var input = install.getOutputStream()) {
            for (char digit : admin) { input.write(digit); }
            input.write('\n');
        }
        if (!install.waitFor(90, TimeUnit.SECONDS)) {
            install.destroyForcibly();
            throw new AssertionError("Isolated install timeout");
        }
        if (install.exitValue() != 0) {
            throw new AssertionError("Isolated install failed; see " + log);
        }
        String text = Files.readString(log, StandardCharsets.UTF_8);
        if (text.contains(new String(admin))) { throw new AssertionError("PIN leaked into installer log"); }
    }

    private void stop() throws Exception {
        if (simulator != null && simulator.isAlive()) {
            simulator.destroyForcibly();
            if (!simulator.waitFor(10, TimeUnit.SECONDS)) { throw new AssertionError("Simulator did not stop"); }
        }
    }

    @Override
    public void close() throws Exception {
        stop();
        Files.deleteIfExists(image);
    }
}
