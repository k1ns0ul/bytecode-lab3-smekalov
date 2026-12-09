package org.example;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public final class JarAnalyzer {
    private static final int CLASS_MAGIC = 0xcafebabe;
    private static final AbcMetrics EMPTY_ABC = new AbcMetrics(0, 0, 0);

    public ProjectMetrics analyze(Path jarPath) throws IOException {
        Map<String, ClassDetails> classIndex = readClasses(jarPath);
        ClassHierarchy hierarchy = new ClassHierarchy(classIndex);
        List<ClassMetrics> classes = new ArrayList<>();
        AbcMetrics projectAbc = EMPTY_ABC;
        AbcMetrics interfaceAbc = EMPTY_ABC;
        int interfaceCount = 0;
        int maxDepth = 0;
        long totalDepth = 0;
        long totalOverriddenMethods = 0;
        long totalDeclaredFields = 0;

        for (ClassDetails details : classIndex.values()) {
            projectAbc = projectAbc.plus(details.abc());
            if (details.isInterface()) {
                interfaceCount++;
                interfaceAbc = interfaceAbc.plus(details.abc());
                continue;
            }

            int depth = hierarchy.inheritanceDepth(details);
            int overriddenMethods = hierarchy.countOverriddenMethods(details);
            int declaredFields = details.declaredFields();
            classes.add(new ClassMetrics(
                    details.name().replace('/', '.'), depth, overriddenMethods, declaredFields, details.abc()));
            maxDepth = Math.max(maxDepth, depth);
            totalDepth += depth;
            totalOverriddenMethods += overriddenMethods;
            totalDeclaredFields += declaredFields;
        }

        classes.sort(Comparator.comparing(ClassMetrics::name));
        int classCount = classes.size();
        return new ProjectMetrics(classCount, interfaceCount, maxDepth,
                average(totalDepth, classCount), average(totalOverriddenMethods, classCount),
                average(totalDeclaredFields, classCount), projectAbc, interfaceAbc, classes);
    }

    private static Map<String, ClassDetails> readClasses(Path jarPath) throws IOException {
        Map<String, ClassDetails> classIndex = new HashMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile(), false)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (!isClassEntry(entry)) {
                    continue;
                }

                ClassDetails details = readClass(jar, entry);
                if (isMetadataClass(details.name())) {
                    continue;
                }

                if (classIndex.putIfAbsent(details.name(), details) != null) {
                    throw new IOException("Повторяющийся класс " + details.name() + " (" + entry.getName() + ")");
                }
            }
        }
        return classIndex;
    }

    private static boolean isClassEntry(JarEntry entry) {
        String path = entry.getName();
        if (entry.isDirectory() || !path.endsWith(".class") || path.startsWith("META-INF/versions/")) {
            return false;
        }
        return !isMetadataClass(path.substring(0, path.length() - ".class".length()));
    }

    private static boolean isMetadataClass(String name) {
        String simpleName = name.substring(name.lastIndexOf('/') + 1);
        return simpleName.equals("module-info") || simpleName.equals("package-info");
    }

    private static ClassDetails readClass(JarFile jar, JarEntry entry) throws IOException {
        try (InputStream input = jar.getInputStream(entry)) {
            byte[] bytes = input.readAllBytes();
            if (bytes.length < 10 || ByteBuffer.wrap(bytes).getInt() != CLASS_MAGIC) {
                throw new IOException("Неверный заголовок class-файла");
            }
            ClassNode classNode = new ClassNode();
            new ClassReader(bytes).accept(classNode, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (classNode.name == null) {
                throw new IOException("Отсутствует имя класса");
            }
            return ClassDetails.from(classNode);
        } catch (IOException | RuntimeException error) {
            throw new IOException("Не удалось прочитать класс " + entry.getName() + " (" + error.getMessage() + ")", error);
        }
    }

    private static double average(long total, int classCount) {
        if (classCount == 0) {
            return 0;
        }
        return (double) total / classCount;
    }
}
