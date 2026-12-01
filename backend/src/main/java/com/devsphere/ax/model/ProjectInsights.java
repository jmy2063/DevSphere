package com.devsphere.ax.model;

import java.util.List;

/**
 * Whole-project diagnosis derived only from static graph facts.
 * Lists are capped for display; the matching *Count / total fields keep the full size.
 */
public record ProjectInsights(
        int productionClasses,
        int testClasses,
        int methods,
        int apiCount,
        int tableCount,
        int rankedMethods,
        List<Hotspot> hotspots,
        int testTargetClasses,
        int testLinkedClasses,
        List<ClassRef> unlinkedClasses,
        int cycleCount,
        List<Cycle> cycles,
        int layerIssueCount,
        List<LayerIssue> layerIssues,
        List<ApiFlow> apiFlows,
        List<Hub> hubs,
        List<Action> actions,
        List<String> notes
) {
    public record ClassRef(String nodeId, String name, String type, String sourcePath, int line) {}

    /** apiReach and callerReach count what actually calls into the method; the CRI is the usual FEATURE-scope index. */
    public record Hotspot(String nodeId, String name, String sourcePath, int line, int apiReach, int callerReach,
                          boolean ownerHasTest) {}

    /** A strongly connected group of classes. entityOnly marks groups made of JPA entities only. */
    public record Cycle(int size, List<ClassRef> members, List<String> examplePath, boolean entityOnly) {}

    public record LayerIssue(String severity, String rule, ClassRef from, ClassRef to) {}

    public record ApiFlow(String apiId, String name, String handler, List<String> services,
                          List<String> repositories, List<String> tables) {}

    public record Hub(ClassRef type, int dependents, int dependencies) {}

    public record Action(String severity, String title, String detail, String nodeId) {}
}
