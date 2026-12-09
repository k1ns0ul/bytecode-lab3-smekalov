package org.example;

import org.example.ClassDetails.MethodSignature;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.objectweb.asm.Opcodes.ACC_FINAL;
import static org.objectweb.asm.Opcodes.ACC_PROTECTED;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;

final class ClassHierarchy {
    private final Map<String, ClassDetails> classIndex;
    private final Map<String, Integer> knownDepths = new HashMap<>();

    ClassHierarchy(Map<String, ClassDetails> classIndex) {
        this.classIndex = classIndex;
    }

    int inheritanceDepth(ClassDetails details) throws IOException {
        List<String> unresolved = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        int depth = -1;
        ClassDetails current = details;
        while (current != null) {
            String className = current.name();
            Integer knownDepth = knownDepths.get(className);
            if (knownDepth != null) {
                depth = knownDepth;
                break;
            }
            if (!visited.add(className)) {
                throw new IOException("Обнаружен цикл наследования для " + className);
            }
            unresolved.add(className);
            current = classIndex.get(current.superName());
        }
        for (int index = unresolved.size() - 1; index >= 0; index--) {
            depth++;
            knownDepths.put(unresolved.get(index), depth);
        }
        return depth;
    }

    int countOverriddenMethods(ClassDetails details) {
        if (details.declaredInstanceMethods().isEmpty()) {
            return 0;
        }

        Set<MethodSignature> overridden = new HashSet<>();
        Set<String> visited = new HashSet<>();
        visited.add(details.name());
        ArrayDeque<String> pendingAncestors = new ArrayDeque<>();
        addAncestors(details, pendingAncestors);
        String declaringPackage = details.packageName();

        while (!pendingAncestors.isEmpty() && overridden.size() < details.declaredInstanceMethods().size()) {
            String ancestorName = pendingAncestors.removeFirst();
            if (!visited.add(ancestorName)) {
                continue;
            }
            ClassDetails ancestor = classIndex.get(ancestorName);
            if (ancestor == null) {
                continue;
            }

            boolean samePackage = declaringPackage.equals(ancestor.packageName());
            for (Map.Entry<MethodSignature, Integer> method : ancestor.declaredInstanceMethods().entrySet()) {
                int access = method.getValue();
                if ((access & ACC_FINAL) != 0 || (!samePackage && (access & (ACC_PUBLIC | ACC_PROTECTED)) == 0)) {
                    continue;
                }
                MethodSignature signature = method.getKey();
                if (details.declaredInstanceMethods().containsKey(signature)) {
                    overridden.add(signature);
                }
                MethodSignature bridgeTarget = details.bridgeTargets().get(signature);
                if (bridgeTarget != null) {
                    overridden.add(bridgeTarget);
                }
            }
            addAncestors(ancestor, pendingAncestors);
        }
        return overridden.size();
    }

    private static void addAncestors(ClassDetails details, ArrayDeque<String> pendingAncestors) {
        if (!details.isInterface() && details.superName() != null) {
            pendingAncestors.addLast(details.superName());
        }
        pendingAncestors.addAll(details.interfaces());
    }
}
