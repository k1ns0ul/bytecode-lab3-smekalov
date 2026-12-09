package org.example;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

public final class AnalyzerCli {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String USAGE = "Запуск: bytecode-template <input.jar> <output.json>";

    public static void main(String[] args) {
        int exitCode = run(args, System.out, System.err);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 1 && args[0].equals("--help")) {
            out.println(USAGE);
            return 0;
        }
        if (args.length != 2 || args[0].isBlank() || args[1].isBlank()) {
            err.println(USAGE);
            return 2;
        }

        try {
            Path jarPath = Path.of(args[0]);
            Path reportPath = Path.of(args[1]).toAbsolutePath();
            if (jarPath.toAbsolutePath().normalize().equals(reportPath.normalize())
                    || (Files.exists(jarPath) && Files.exists(reportPath)
                    && Files.isSameFile(jarPath, reportPath))) {
                throw new IOException("Пути к архиву и отчёту должны различаться");
            }

            ProjectMetrics metrics = new JarAnalyzer().analyze(jarPath);
            saveReport(reportPath, metrics);
            printSummary(out, jarPath, reportPath, metrics);
            return 0;
        } catch (IOException | InvalidPathException exception) {
            err.println("Ошибка: " + exception.getMessage());
            return 1;
        }
    }

    private static void saveReport(Path reportPath, ProjectMetrics metrics) throws IOException {
        Path directory = reportPath.getParent();
        if (directory == null || Files.isDirectory(reportPath)) {
            throw new IOException("Укажи путь к файлу отчёта: " + reportPath);
        }
        Files.createDirectories(directory);
        Path temporaryPath = Files.createTempFile(directory, ".bytecode-", ".json.tmp");
        try {
            Files.writeString(temporaryPath, JSON.toJson(metrics) + "\n");
            try {
                Files.move(temporaryPath, reportPath,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryPath, reportPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryPath);
        }
    }

    private static void printSummary(
            PrintStream out, Path jarPath, Path reportPath, ProjectMetrics metrics
    ) {
        out.printf("Архив: %s%n", jarPath);
        out.printf("Классы: %d, интерфейсы: %d%n", metrics.classCount(), metrics.interfaceCount());
        out.printf(Locale.ROOT, "Глубина наследования: максимум %d, средняя %.3f%n",
                metrics.maxInheritanceDepth(), metrics.averageInheritanceDepth());
        out.printf(Locale.ROOT, "Переопределённых методов на класс: %.3f%n",
                metrics.averageOverriddenMethods());
        out.printf(Locale.ROOT, "Полей на класс: %.3f%n", metrics.averageDeclaredFields());
        AbcMetrics abc = metrics.abc();
        out.printf(Locale.ROOT, "ABC проекта: (%d, %d, %d), значение %.3f%n",
                abc.assignments(), abc.branches(), abc.conditions(), abc.score());
        out.printf("Подробности по классам: %s%n", reportPath);
    }
}
