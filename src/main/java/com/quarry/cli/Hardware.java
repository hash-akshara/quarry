package com.quarry.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Describes the machine a measurement ran on, so saved results are reproducible. */
public final class Hardware {

    private Hardware() {
    }

    public static String describe() {
        Runtime rt = Runtime.getRuntime();
        return String.join("\n",
                "cpu: " + cpuModel().orElse("unknown"),
                "logical cores: " + rt.availableProcessors(),
                "jvm max heap: " + (rt.maxMemory() >> 20) + " MiB",
                "os: " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                        + " (" + System.getProperty("os.arch") + ")",
                "java: " + System.getProperty("java.vm.name") + " " + System.getProperty("java.version"));
    }

    private static Optional<String> cpuModel() {
        Path cpuinfo = Path.of("/proc/cpuinfo");
        if (!Files.isReadable(cpuinfo)) {
            return Optional.empty();
        }
        try (var lines = Files.lines(cpuinfo)) {
            return lines.filter(l -> l.startsWith("model name"))
                    .map(l -> l.substring(l.indexOf(':') + 1).strip())
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
