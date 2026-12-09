package org.example;

public record AbcMetrics(long assignments, long branches, long conditions, double score) {
    AbcMetrics(long assignments, long branches, long conditions) {
        this(assignments, branches, conditions,
                Math.sqrt((double) assignments * assignments
                        + (double) branches * branches
                        + (double) conditions * conditions));
    }

    AbcMetrics plus(AbcMetrics other) {
        return new AbcMetrics(assignments + other.assignments,
                branches + other.branches, conditions + other.conditions);
    }
}
