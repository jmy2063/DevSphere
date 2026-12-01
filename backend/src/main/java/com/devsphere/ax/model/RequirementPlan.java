package com.devsphere.ax.model;

import java.util.List;

/**
 * Deterministic, graph-grounded change plan for a new requirement.
 * Candidates come from name matching; connected items come from impact traversal.
 */
public record RequirementPlan(
        String requirement,
        String scope,
        List<String> matchedTerms,
        List<String> unmatchedTerms,
        List<Candidate> candidates,
        List<String> apis,
        List<String> dataTargets,
        List<Task> tasks,
        List<TestPriority> testPriorities,
        List<String> testGaps,
        int maxRiskScore,
        String riskLevel,
        List<String> notes
) {
    public RequirementPlan {
        matchedTerms = copy(matchedTerms);
        unmatchedTerms = copy(unmatchedTerms);
        candidates = copy(candidates);
        apis = copy(apis);
        dataTargets = copy(dataTargets);
        tasks = copy(tasks);
        testPriorities = copy(testPriorities);
        testGaps = copy(testGaps);
        notes = copy(notes);
    }

    private static <T> List<T> copy(List<T> value) {
        return value == null ? List.of() : List.copyOf(value);
    }

    /** A graph node whose name matches the requirement. Seed candidates start the traversal. */
    public record Candidate(String nodeId, String name, String type, String sourcePath, int line,
                            double score, List<String> matchedTerms, boolean seed) {
        public Candidate { matchedTerms = copy(matchedTerms); }
    }

    /** One ordered step of the proposed change. */
    public record Task(int order, String layer, String title, List<Target> targets, int omittedTargets,
                       List<String> checks) {
        public Task {
            targets = copy(targets);
            checks = copy(checks);
        }
    }

    /** basis is MATCHED (name matched the requirement) or CONNECTED (reached through the graph). */
    public record Target(String nodeId, String name, String type, String sourcePath, int line,
                         String basis, String reason) {}

    public record TestPriority(int rank, String nodeId, String name, String sourcePath, int line,
                               int score, String reason) {}
}
