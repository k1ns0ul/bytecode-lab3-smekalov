package org.example;

import java.util.List;

public record ProjectMetrics(
        int classCount,
        int interfaceCount,
        int maxInheritanceDepth,
        double averageInheritanceDepth,
        double averageOverriddenMethods,
        double averageDeclaredFields,
        AbcMetrics abc,
        AbcMetrics interfaceAbc,
        List<ClassMetrics> classes
) {
    public ProjectMetrics {
        classes = List.copyOf(classes);
    }
}
