package org.example;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalyzerCliTest {
    private static final Path SAMPLE_JAR = Path.of("src/main/resources/sample.jar");

    @TempDir
    Path temporaryDirectory;

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();

    @Test
    void writesJsonAndPrintsSummary() throws IOException {
        Path report = temporaryDirectory.resolve("reports with spaces/sample.json");

        int status = run(SAMPLE_JAR.toString(), report.toString());

        assertEquals(0, status, errors.toString(StandardCharsets.UTF_8));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("(6, 35, 7)"));
        try (var reader = Files.newBufferedReader(report)) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            assertEquals(8, json.get("classCount").getAsInt());
            assertEquals(8, json.getAsJsonArray("classes").size());
            assertEquals(35, json.getAsJsonObject("abc").get("branches").getAsLong());
        }
    }

    @Test
    void reportsInvalidArgumentsAndBadArchives() throws IOException {
        assertEquals(2, run());
        Path invalidJar = temporaryDirectory.resolve("invalid.jar");
        Files.writeString(invalidJar, "invalid archive");
        Path report = temporaryDirectory.resolve("report.json");

        assertEquals(1, run(invalidJar.toString(), report.toString()));
        assertFalse(Files.exists(report));
    }

    @Test
    void preservesArchiveWhenOutputMatchesInput() throws IOException {
        Path archive = Files.copy(SAMPLE_JAR, temporaryDirectory.resolve("sample.jar"));
        byte[] contentBefore = Files.readAllBytes(archive);

        assertEquals(1, run(archive.toString(), archive.toString()));
        assertArrayEquals(contentBefore, Files.readAllBytes(archive));
    }

    @Test
    void reportsUnwritableOutput() throws IOException {
        Path occupied = Files.writeString(temporaryDirectory.resolve("occupied"), "keep this");
        Path report = occupied.resolve("sample.json");

        assertEquals(1, run(SAMPLE_JAR.toString(), report.toString()));
        assertEquals("keep this", Files.readString(occupied));
        assertFalse(Files.exists(report));
    }

    private int run(String... args) {
        return AnalyzerCli.run(args,
                new PrintStream(output, false, StandardCharsets.UTF_8),
                new PrintStream(errors, false, StandardCharsets.UTF_8));
    }
}
