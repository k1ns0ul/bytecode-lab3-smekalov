package org.example;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.objectweb.asm.Opcodes.*;

record ClassDetails(
        String name,
        String superName,
        List<String> interfaces,
        int access,
        int declaredFields,
        AbcMetrics abc,
        Map<MethodSignature, Integer> declaredInstanceMethods,
        Map<MethodSignature, MethodSignature> bridgeTargets
) {
    static ClassDetails from(ClassNode classNode) {
        Map<MethodSignature, Integer> declaredInstanceMethods = new HashMap<>();
        for (MethodNode method : classNode.methods) {
            if (isOverrideCandidate(method)) {
                declaredInstanceMethods.put(new MethodSignature(method.name, method.desc), method.access);
            }
        }

        Map<MethodSignature, MethodSignature> bridgeTargets = new HashMap<>();
        for (MethodNode method : classNode.methods) {
            if ((method.access & ACC_BRIDGE) == 0 || (method.access & (ACC_STATIC | ACC_PRIVATE)) != 0) {
                continue;
            }
            MethodSignature target = findBridgeTarget(classNode.name, method, declaredInstanceMethods);
            if (target != null) {
                bridgeTargets.put(new MethodSignature(method.name, method.desc), target);
            }
        }

        return new ClassDetails(classNode.name, classNode.superName, List.copyOf(classNode.interfaces), classNode.access,
                classNode.fields.size(), countAbc(classNode.methods), declaredInstanceMethods, bridgeTargets);
    }

    boolean isInterface() {
        return (access & ACC_INTERFACE) != 0;
    }

    String packageName() {
        return name.substring(0, name.lastIndexOf('/') + 1);
    }

    private static boolean isOverrideCandidate(MethodNode method) {
        int excludedAccess = ACC_STATIC | ACC_PRIVATE | ACC_SYNTHETIC | ACC_BRIDGE;
        return !method.name.startsWith("<") && (method.access & excludedAccess) == 0;
    }

    private static MethodSignature findBridgeTarget(String owner, MethodNode bridge,
                                                     Map<MethodSignature, Integer> declaredInstanceMethods) {
        MethodSignature target = null;
        for (AbstractInsnNode instruction : bridge.instructions) {
            if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() == INVOKESTATIC
                    || !call.owner.equals(owner) || !call.name.equals(bridge.name)) {
                continue;
            }
            MethodSignature calledMethod = new MethodSignature(call.name, call.desc);
            if (declaredInstanceMethods.containsKey(calledMethod)) {
                if (target != null && !target.equals(calledMethod)) {
                    return null;
                }
                target = calledMethod;
            }
        }
        return target;
    }

    private static AbcMetrics countAbc(List<MethodNode> methods) {
        long assignments = 0;
        long branches = 0;
        long conditions = 0;
        for (MethodNode method : methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                switch (instruction.getOpcode()) {
                    case ISTORE, LSTORE, FSTORE, DSTORE, ASTORE -> assignments++;
                    case INVOKEVIRTUAL, INVOKESTATIC, INVOKESPECIAL, INVOKEINTERFACE, INVOKEDYNAMIC -> branches++;
                    case IFEQ, IFNE, IFLT, IFGE, IFGT, IFLE, IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE,
                         IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE, IFNULL, IFNONNULL, TABLESWITCH, LOOKUPSWITCH ->
                            conditions++;
                    default -> {
                    }
                }
            }
        }
        return new AbcMetrics(assignments, branches, conditions);
    }

    record MethodSignature(String name, String descriptor) {
    }
}
