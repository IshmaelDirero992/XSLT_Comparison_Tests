package com.qa.ocp.xslt.compare;

import java.util.List;

/** Outcome of comparing an actual output against its golden file. */
public final class ComparisonResult {

    private final boolean passed;
    private final List<String> differences;
    private final int totalDifferences;

    private ComparisonResult(boolean passed, List<String> differences, int totalDifferences) {
        this.passed = passed;
        this.differences = List.copyOf(differences);
        this.totalDifferences = totalDifferences;
    }

    public static ComparisonResult pass() {
        return new ComparisonResult(true, List.of(), 0);
    }

    public static ComparisonResult fail(List<String> differences, int totalDifferences) {
        return new ComparisonResult(false, differences, Math.max(totalDifferences, differences.size()));
    }

    public static ComparisonResult fail(String reason) {
        return new ComparisonResult(false, List.of(reason), 1);
    }

    public boolean passed() { return passed; }
    public List<String> differences() { return differences; }
    public int totalDifferences() { return totalDifferences; }

    /** Human-readable report for the console, the TestNG report and diff.txt. */
    public String report() {
        if (passed) return "MATCH - output is identical to the golden file (after masking).";
        StringBuilder sb = new StringBuilder();
        sb.append(totalDifferences).append(" difference(s) found");
        if (totalDifferences > differences.size()) {
            sb.append(" (first ").append(differences.size()).append(" shown)");
        }
        sb.append(":\n");
        int i = 1;
        for (String d : differences) {
            sb.append("  ").append(i++).append(". ").append(d).append('\n');
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return report();
    }
}
