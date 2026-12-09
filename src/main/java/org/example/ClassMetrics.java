package org.example;

public record ClassMetrics(
        String name,
        int inheritanceDepth,
        int overriddenMethods,
        int declaredFields,
        AbcMetrics abc
) {
}
