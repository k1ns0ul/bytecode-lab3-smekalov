package org.example;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.objectweb.asm.Opcodes.*;

class JarAnalyzerTest {
    private static final String HIERARCHY_FIXTURE = "org.example.fixtures.HierarchyFixture";
    private static final double DELTA = 0.000001;

    @TempDir
    Path temporaryDirectory;

    private final JarAnalyzer analyzer = new JarAnalyzer();

    @Test
    void calculatesAllMetricsForSampleJar() throws IOException {
        ProjectMetrics project = analyzer.analyze(Path.of("src/main/resources/sample.jar"));
        ClassMetrics delegatedClass = findClass(project, "P1");

        assertAll(
                () -> assertEquals(8, project.classCount()),
                () -> assertEquals(2, project.interfaceCount()),
                () -> assertEquals(1, project.maxInheritanceDepth()),
                () -> assertEquals(0.625, project.averageInheritanceDepth(), DELTA),
                () -> assertEquals(0.75, project.averageOverriddenMethods(), DELTA),
                () -> assertEquals(0.875, project.averageDeclaredFields(), DELTA),
                () -> assertAbc(project.abc(), 6, 35, 7),
                () -> assertAbc(project.interfaceAbc(), 0, 0, 0),
                () -> assertEquals(1, delegatedClass.inheritanceDepth()),
                () -> assertEquals(1, delegatedClass.overriddenMethods()),
                () -> assertEquals(1, delegatedClass.declaredFields()),
                () -> assertAbc(delegatedClass.abc(), 0, 3, 0)
        );
    }

    @Test
    void countsInstructionsInMethodsAndInitializers() throws IOException {
        String className = "fixture/InstructionExample";
        String interfaceName = "fixture/DefaultContract";
        ProjectMetrics project = analyzer.analyze(writeJar(Map.of(
                "target/classes/" + className + ".class", instructionFixture(className),
                "target/classes/" + interfaceName + ".class", defaultInterface(interfaceName)
        )));
        ClassMetrics instructionClass = findClass(project, "fixture.InstructionExample");

        assertAll(
                () -> assertEquals(1, project.classCount()),
                () -> assertEquals(1, project.interfaceCount()),
                () -> assertEquals(1.0, project.averageDeclaredFields(), DELTA),
                () -> assertEquals(1, instructionClass.declaredFields()),
                () -> assertAbc(instructionClass.abc(), 5, 5, 6),
                () -> assertAbc(project.interfaceAbc(), 0, 1, 0),
                () -> assertAbc(project.abc(), 5, 6, 6)
        );
    }

    @Test
    void countsDeclaredOverridesAcrossClassAndInterfaceHierarchy() throws IOException {
        Path jar = writeFixtureJar(
                HIERARCHY_FIXTURE + "$GenericContract",
                HIERARCHY_FIXTURE + "$ParentContract",
                HIERARCHY_FIXTURE + "$OtherContract",
                HIERARCHY_FIXTURE + "$Parent",
                HIERARCHY_FIXTURE + "$Middle",
                HIERARCHY_FIXTURE + "$Child",
                HIERARCHY_FIXTURE + "$Mode",
                HIERARCHY_FIXTURE + "$Item",
                "org.example.fixtures.other.ForeignChild"
        );
        ProjectMetrics project = analyzer.analyze(jar);
        ClassMetrics child = findClass(project, HIERARCHY_FIXTURE + "$Child");
        ClassMetrics middle = findClass(project, HIERARCHY_FIXTURE + "$Middle");
        ClassMetrics foreignChild = findClass(project, "org.example.fixtures.other.ForeignChild");

        assertAll(
                () -> assertEquals(6, project.classCount()),
                () -> assertEquals(3, project.interfaceCount()),
                () -> assertEquals(2, project.maxInheritanceDepth()),
                () -> assertEquals(2.0 / 3, project.averageInheritanceDepth(), DELTA),
                () -> assertEquals(5.0 / 6, project.averageOverriddenMethods(), DELTA),
                () -> assertEquals(2, child.inheritanceDepth()),
                () -> assertEquals(5, child.overriddenMethods()),
                () -> assertEquals(1, child.declaredFields()),
                () -> assertEquals(0, middle.overriddenMethods()),
                () -> assertEquals(0, foreignChild.overriddenMethods()),
                () -> assertEquals(2, findClass(project, HIERARCHY_FIXTURE + "$Mode").declaredFields()),
                () -> assertEquals(1, findClass(project, HIERARCHY_FIXTURE + "$Item").declaredFields())
        );
    }

    @Test
    void treatsClassWithAbsentParentAsRoot() throws IOException {
        String childName = HIERARCHY_FIXTURE + "$Child";
        ProjectMetrics project = analyzer.analyze(writeFixtureJar(childName));
        ClassMetrics child = findClass(project, childName);

        assertEquals(0, child.inheritanceDepth());
        assertEquals(0, child.overriddenMethods());
    }

    @Test
    void returnsZeroAveragesWhenJarContainsOnlyAnInterface() throws IOException {
        String interfaceName = "fixture/DefaultContract";
        ProjectMetrics project = analyzer.analyze(writeJar(Map.of(
                interfaceName + ".class", defaultInterface(interfaceName)
        )));

        assertAll(
                () -> assertEquals(0, project.classCount()),
                () -> assertEquals(1, project.interfaceCount()),
                () -> assertEquals(0, project.maxInheritanceDepth()),
                () -> assertEquals(0.0, project.averageInheritanceDepth(), DELTA),
                () -> assertEquals(0.0, project.averageOverriddenMethods(), DELTA),
                () -> assertEquals(0.0, project.averageDeclaredFields(), DELTA),
                () -> assertAbc(project.abc(), 0, 1, 0)
        );
    }

    private Path writeFixtureJar(String... classNames) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (String className : classNames) {
            String entryName = className.replace('.', '/') + ".class";
            try (var classFile = getClass().getResourceAsStream("/" + entryName)) {
                assertNotNull(classFile, entryName);
                entries.put("build/classes/" + entryName, classFile.readAllBytes());
            }
        }
        return writeJar(entries);
    }

    private Path writeJar(Map<String, byte[]> entries) throws IOException {
        Path jarPath = temporaryDirectory.resolve("fixture.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(jarPath))) {
            for (var entry : entries.entrySet()) {
                jar.putNextEntry(new JarEntry(entry.getKey()));
                jar.write(entry.getValue());
                jar.closeEntry();
            }
        }
        return jarPath;
    }

    private static ClassMetrics findClass(ProjectMetrics project, String name) {
        return project.classes().stream()
                .filter(metrics -> metrics.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing class " + name));
    }

    private static void assertAbc(AbcMetrics abc, long assignments, long branches, long conditions) {
        assertAll(
                () -> assertEquals(assignments, abc.assignments()),
                () -> assertEquals(branches, abc.branches()),
                () -> assertEquals(conditions, abc.conditions()),
                () -> assertEquals(Math.hypot(Math.hypot(assignments, branches), conditions), abc.score(), DELTA)
        );
    }

    private static byte[] instructionFixture(String name) {
        var bytecode = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        bytecode.visit(V17, ACC_PUBLIC | ACC_SUPER, name, null, "java/lang/Object", null);
        bytecode.visitField(ACC_SYNTHETIC | ACC_STATIC, "state", "I", null, null).visitEnd();

        MethodVisitor constructor = bytecode.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(ALOAD, 0);
        constructor.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();

        MethodVisitor initializer = bytecode.visitMethod(ACC_STATIC, "<clinit>", "()V", null, null);
        initializer.visitCode();
        initializer.visitInsn(ICONST_0);
        initializer.visitMethodInsn(INVOKESTATIC, "java/lang/Math", "abs", "(I)I", false);
        initializer.visitFieldInsn(PUTSTATIC, name, "state", "I");
        initializer.visitInsn(RETURN);
        initializer.visitMaxs(0, 0);
        initializer.visitEnd();

        MethodVisitor exercise = bytecode.visitMethod(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC, "exercise",
                "(ILjava/lang/String;Ljava/util/List;)V", null, null);
        exercise.visitCode();
        emitStores(exercise);
        emitCalls(exercise);
        emitControlFlow(exercise);
        exercise.visitInsn(RETURN);
        exercise.visitMaxs(0, 0);
        exercise.visitEnd();

        bytecode.visitEnd();
        return bytecode.toByteArray();
    }

    private static void emitStores(MethodVisitor method) {
        method.visitInsn(ICONST_0);
        method.visitVarInsn(ISTORE, 3);
        method.visitIincInsn(3, 1);
        method.visitInsn(LCONST_0);
        method.visitVarInsn(LSTORE, 4);
        method.visitInsn(FCONST_0);
        method.visitVarInsn(FSTORE, 6);
        method.visitInsn(DCONST_0);
        method.visitVarInsn(DSTORE, 7);
        method.visitInsn(ACONST_NULL);
        method.visitVarInsn(ASTORE, 9);
    }

    private static void emitCalls(MethodVisitor method) {
        method.visitVarInsn(ALOAD, 1);
        method.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "length", "()I", false);
        method.visitInsn(POP);
        method.visitVarInsn(ALOAD, 2);
        method.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "size", "()I", true);
        method.visitInsn(POP);
        var bootstrap = new Handle(
                H_INVOKESTATIC,
                "java/lang/invoke/StringConcatFactory",
                "makeConcat",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)"
                        + "Ljava/lang/invoke/CallSite;",
                false
        );
        method.visitVarInsn(ILOAD, 0);
        method.visitInvokeDynamicInsn("makeConcat", "(I)Ljava/lang/String;", bootstrap);
        method.visitInsn(POP);
    }

    private static void emitControlFlow(MethodVisitor method) {
        Label afterNull = new Label();
        method.visitVarInsn(ALOAD, 1);
        method.visitJumpInsn(IFNULL, afterNull);
        method.visitLabel(afterNull);

        Label afterNonNull = new Label();
        method.visitVarInsn(ALOAD, 2);
        method.visitJumpInsn(IFNONNULL, afterNonNull);
        method.visitLabel(afterNonNull);

        Label afterZero = new Label();
        method.visitVarInsn(ILOAD, 0);
        method.visitJumpInsn(IFEQ, afterZero);
        method.visitLabel(afterZero);

        Label afterComparison = new Label();
        method.visitVarInsn(ILOAD, 0);
        method.visitVarInsn(ILOAD, 3);
        method.visitJumpInsn(IF_ICMPNE, afterComparison);
        method.visitLabel(afterComparison);

        Label afterTable = new Label();
        method.visitVarInsn(ILOAD, 0);
        method.visitTableSwitchInsn(0, 1, afterTable, afterTable, afterTable);
        method.visitLabel(afterTable);

        Label afterLookup = new Label();
        method.visitVarInsn(ILOAD, 0);
        method.visitLookupSwitchInsn(afterLookup, new int[]{5, 100}, new Label[]{afterLookup, afterLookup});
        method.visitLabel(afterLookup);

        Label afterJump = new Label();
        method.visitJumpInsn(GOTO, afterJump);
        method.visitLabel(afterJump);
    }

    private static byte[] defaultInterface(String name) {
        var bytecode = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        bytecode.visit(V17, ACC_PUBLIC | ACC_INTERFACE | ACC_ABSTRACT, name, null, "java/lang/Object", null);

        MethodVisitor method = bytecode.visitMethod(ACC_PUBLIC, "absolute", "(I)I", null, null);
        method.visitCode();
        method.visitVarInsn(ILOAD, 1);
        method.visitMethodInsn(INVOKESTATIC, "java/lang/Math", "abs", "(I)I", false);
        method.visitInsn(IRETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();

        bytecode.visitEnd();
        return bytecode.toByteArray();
    }
}
