package com.devsphere.ax.gate;

import java.util.List;

/** Result of checking one change set against the current graph and the chosen policy. */
public record GateReport(
        String scope,
        List<FileResult> files,
        List<Start> starts,
        List<String> apis,
        List<String> tables,
        List<TestRef> tests,
        List<String> untestedClasses,
        int maxRiskScore,
        String maxRiskLevel,
        List<String> violations,
        List<String> incomplete,
        List<String> policy
) {
    public boolean passed() {
        return violations.isEmpty();
    }

    /** status: ANALYZED, TEST, COSMETIC, NOT_JAVA, INCOMPLETE. */
    public record FileResult(String path, String status, String note) {}

    public record Start(String nodeId, String name, String reason, int riskScore, String riskLevel,
                        int apiCount, int impactCount) {}

    /** fqcn is what a build tool needs to run just this test class. */
    public record TestRef(String name, String fqcn, boolean changed) {}
}
