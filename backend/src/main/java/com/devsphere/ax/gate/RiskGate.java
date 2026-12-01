package com.devsphere.ax.gate;

import com.devsphere.ax.analyzer.JavaStaticAnalyzer;
import com.devsphere.ax.graph.GraphBuilder;
import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.impact.ImpactAnalyzer;
import com.devsphere.ax.insight.ProjectInsightAnalyzer;
import com.devsphere.ax.model.*;
import com.devsphere.ax.util.FileTrees;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Checks a change set before it is merged.
 * Changed lines are mapped to methods on both sides of the change, then each start point goes through
 * the same impact traversal as the web screen. Anything that cannot be mapped is reported, never skipped silently.
 */
public class RiskGate {
    static final int MAX_STARTS = 50;
    private static final List<String> LEVELS = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<NodeType> CLASS_TYPES = Set.of(
            NodeType.CONTROLLER, NodeType.SERVICE, NodeType.REPOSITORY, NodeType.ENTITY, NodeType.CLASS, NodeType.TEST);
    private static final Set<NodeType> NEEDS_TEST = Set.of(
            NodeType.CONTROLLER, NodeType.SERVICE, NodeType.REPOSITORY, NodeType.CLASS);

    /** oldLines and newLines are 1-based positions; sources are empty for the side that does not exist. */
    public record Change(String oldPath, String path, boolean added, boolean deleted,
                         Set<Integer> oldLines, Set<Integer> newLines, String oldSource, String newSource) {}

    /** failOn: LOW..CRITICAL or null. maxApis: negative means no limit. */
    public record Policy(String failOn, boolean requireTests, int maxApis, boolean strict) {
        public Policy {
            if (failOn != null && !LEVELS.contains(failOn)) throw new IllegalArgumentException("Unknown risk level: " + failOn);
        }
    }

    public GateReport evaluate(SoftwareGraph graph, List<Change> changes, AnalysisScope scope, Policy policy) throws IOException {
        List<GateReport.FileResult> files = new ArrayList<>();
        List<String> incomplete = new ArrayList<>();
        Map<String, String> starts = new LinkedHashMap<>();
        Set<String> changedTests = new LinkedHashSet<>();

        for (Change change : changes) {
            String path = change.path();
            if (!JavaStaticAnalyzer.isIncludedSourcePath(path) && !JavaStaticAnalyzer.isIncludedSourcePath(change.oldPath())) {
                files.add(new GateReport.FileResult(path, "NOT_JAVA", "Java 분석 대상이 아닙니다."));
                continue;
            }
            if (change.deleted()) {
                incomplete(files, incomplete, path, "삭제된 파일입니다. 현재 코드에 없어 영향을 계산하지 못했습니다.");
                continue;
            }
            List<GraphNode> types = graph.nodes().stream()
                    .filter(n -> CLASS_TYPES.contains(n.type()) && n.sourcePath().equals(path))
                    .sorted(Comparator.comparingInt(GraphNode::line)).toList();
            if (types.isEmpty()) {
                incomplete(files, incomplete, path, "현재 코드에서 클래스를 읽지 못했습니다.");
                continue;
            }
            if (types.stream().allMatch(n -> n.type() == NodeType.TEST) || path.matches("(.*/)?src/test/.*")) {
                types.stream().filter(n -> n.type() == NodeType.TEST).forEach(n -> changedTests.add(n.id()));
                files.add(new GateReport.FileResult(path, "TEST", "테스트 코드 변경은 실행 후보로만 표시합니다."));
                continue;
            }
            mapFile(graph, change, types, starts, files, incomplete);
        }

        if (starts.size() > MAX_STARTS) {
            incomplete.add("변경 시작점 " + starts.size() + "개 중 " + MAX_STARTS + "개만 분석했습니다.");
        }

        ImpactAnalyzer analyzer = new ImpactAnalyzer();
        List<GateReport.Start> results = new ArrayList<>();
        Set<String> apis = new TreeSet<>(), tables = new TreeSet<>(), testIds = new LinkedHashSet<>(changedTests);
        Set<String> changedClasses = new LinkedHashSet<>();
        for (var entry : starts.entrySet().stream().limit(MAX_STARTS).toList()) {
            ImpactResult result = analyzer.analyze(graph, entry.getKey(), scope, scope.defaultDepth());
            Set<String> own = new TreeSet<>(result.apis());
            apis.addAll(own);
            List<ImpactResult.ImpactNode> impacted = new ArrayList<>(result.directImpact());
            impacted.addAll(result.indirectImpact());
            for (ImpactResult.ImpactNode node : impacted) {
                if (node.type().equals("TABLE")) tables.add(node.name());
                if (node.type().equals("TEST")) testIds.add(node.id());
            }
            results.add(new GateReport.Start(entry.getKey(), result.changedNodeName(), entry.getValue(),
                    result.riskScore(), result.riskLevel(), own.size(), impacted.size()));
            int member = entry.getKey().indexOf('#');
            changedClasses.add(member < 0 ? entry.getKey() : entry.getKey().substring(0, member));
        }
        results.sort(Comparator.comparingInt(GateReport.Start::riskScore).reversed()
                .thenComparing(Comparator.comparingInt(GateReport.Start::apiCount).reversed())
                .thenComparing(GateReport.Start::name));

        Set<String> linked = new ProjectInsightAnalyzer().testLinkedClassIds(graph);
        List<String> untested = changedClasses.stream()
                .map(id -> graph.node(id).orElse(null))
                .filter(n -> n != null && NEEDS_TEST.contains(n.type()) && !linked.contains(n.id()))
                .map(GraphNode::name).sorted().toList();
        List<GateReport.TestRef> tests = testIds.stream()
                .map(id -> new GateReport.TestRef(graph.node(id).map(GraphNode::name).orElse(id),
                        graph.node(id).map(n -> n.attributes().getOrDefault("fqcn", "")).orElse(""), changedTests.contains(id)))
                .sorted(Comparator.comparing(GateReport.TestRef::name).thenComparing(GateReport.TestRef::fqcn)).toList();

        int max = results.stream().mapToInt(GateReport.Start::riskScore).max().orElse(0);
        String level = results.stream().map(GateReport.Start::riskLevel)
                .max(Comparator.comparingInt(LEVELS::indexOf)).orElse("NONE");
        return new GateReport(scope.name(), List.copyOf(files), List.copyOf(results), List.copyOf(apis), List.copyOf(tables),
                tests, untested, max, level, violations(policy, level, apis.size(), untested, incomplete),
                List.copyOf(incomplete), describe(policy));
    }

    private void mapFile(SoftwareGraph graph, Change change, List<GraphNode> types, Map<String, String> starts,
                         List<GateReport.FileResult> files, List<String> incomplete) throws IOException {
        String path = change.path();
        if (!change.added() && !change.oldPath().equals(path)) {
            incomplete.add(path + ": 이름이나 위치가 바뀐 파일입니다. 이전 이름(" + change.oldPath() + ")을 참조하던 관계는 확인하지 못합니다.");
        }
        CodeLines.Lines now = CodeLines.of(change.newSource());
        CodeLines.Lines before = CodeLines.of(change.oldSource());
        Set<Integer> newLines = new TreeSet<>(change.newLines());
        newLines.retainAll(now.code());
        Set<Integer> oldLines = new TreeSet<>(change.oldLines());
        oldLines.retainAll(before.code());
        // A closing brace often moves between neighbouring blocks in a diff; it only counts when nothing else changed.
        boolean substantial = newLines.stream().anyMatch(l -> !now.braceOnly().contains(l))
                || oldLines.stream().anyMatch(l -> !before.braceOnly().contains(l));
        if (substantial) {
            newLines.removeAll(now.braceOnly());
            oldLines.removeAll(before.braceOnly());
        }
        if (newLines.isEmpty() && oldLines.isEmpty()) {
            files.add(new GateReport.FileResult(path, "COSMETIC", "주석·공백·import만 바뀌었거나 이름만 바뀌었습니다."));
            return;
        }

        List<GraphNode> methods = methodsOf(graph, path);
        int found = 0;
        List<String> notes = new ArrayList<>();
        if (change.added()) {
            for (GraphNode type : types) { starts.putIfAbsent(type.id(), "새 클래스"); found++; }
        } else {
            for (int line : newLines) {
                GraphNode method = innermost(methods, line);
                if (method != null) { starts.putIfAbsent(method.id(), "변경된 메서드"); found++; }
                else {
                    GraphNode type = enclosing(types, line);
                    starts.putIfAbsent(type.id(), "메서드 밖 변경(필드·선언·애너테이션)");
                    found++;
                }
            }
            if (!oldLines.isEmpty()) found += mapRemoved(graph, change, oldLines, types, methods, starts, notes, incomplete);
        }
        files.add(new GateReport.FileResult(path, found > 0 ? "ANALYZED" : "INCOMPLETE",
                notes.isEmpty() ? "" : String.join(" ", notes)));
    }

    /** Removed lines are located in the previous version, then matched to the current method with the same signature. */
    private int mapRemoved(SoftwareGraph graph, Change change, Set<Integer> oldLines, List<GraphNode> types,
                           List<GraphNode> methods, Map<String, String> starts, List<String> notes,
                           List<String> incomplete) throws IOException {
        Path temp = Files.createTempDirectory("devsphere-gate-");
        try {
            Path file = temp.resolve(Path.of(change.path()).getFileName().toString());
            Files.writeString(file, change.oldSource(), StandardCharsets.UTF_8);
            SoftwareGraph previous = new GraphBuilder().build("previous", new JavaStaticAnalyzer().analyzeDirectory(temp));
            List<GraphNode> oldMethods = methodsOf(previous, file.getFileName().toString());
            if (previous.nodes().stream().noneMatch(n -> CLASS_TYPES.contains(n.type()))) {
                incomplete.add(change.path() + ": 변경 전 코드를 읽지 못해 삭제된 줄의 영향이 빠졌을 수 있습니다.");
                return 0;
            }
            int found = 0;
            for (int line : oldLines) {
                GraphNode old = innermost(oldMethods, line);
                if (old == null) {
                    starts.putIfAbsent(types.get(0).id(), "메서드 밖 코드 삭제·수정");
                    found++;
                    continue;
                }
                Optional<GraphNode> current = methods.stream().filter(m -> signature(m).equals(signature(old))).findFirst();
                if (current.isPresent()) {
                    starts.putIfAbsent(current.get().id(), "변경된 메서드");
                } else {
                    String note = "삭제되었거나 선언이 바뀐 메서드: " + old.name() + ".";
                    if (!notes.contains(note)) {
                        notes.add(note);
                        incomplete.add(change.path() + ": " + note + " 기존 호출 관계는 현재 코드에 없어 클래스 단위로 분석합니다.");
                    }
                    String ownerId = "class:" + old.attributes().getOrDefault("ownerFqcn", "");
                    starts.putIfAbsent(graph.node(ownerId).isPresent() ? ownerId : types.get(0).id(), "메서드 삭제·선언 변경");
                }
                found++;
            }
            return found;
        } finally {
            FileTrees.deleteRecursively(temp);
        }
    }

    private static String signature(GraphNode method) {
        return method.attributes().getOrDefault("ownerFqcn", "") + "#" + method.attributes().getOrDefault("methodName", "")
                + "(" + method.attributes().getOrDefault("parameterTypes", "") + ")";
    }

    private static List<GraphNode> methodsOf(SoftwareGraph graph, String path) {
        return graph.nodes().stream().filter(n -> n.type() == NodeType.METHOD && n.sourcePath().equals(path)).toList();
    }

    private static int endLine(GraphNode node) {
        try {
            return Integer.parseInt(node.attributes().getOrDefault("endLine", Integer.toString(node.line())));
        } catch (NumberFormatException ignored) {
            return node.line();
        }
    }

    private static GraphNode innermost(List<GraphNode> nodes, int line) {
        return nodes.stream().filter(n -> line >= n.line() && line <= endLine(n))
                .min(Comparator.comparingInt((GraphNode n) -> endLine(n) - n.line()).thenComparing(GraphNode::id))
                .orElse(null);
    }

    private static GraphNode enclosing(List<GraphNode> types, int line) {
        GraphNode type = innermost(types, line);
        return type != null ? type : types.get(0);
    }

    private static void incomplete(List<GateReport.FileResult> files, List<String> incomplete, String path, String note) {
        files.add(new GateReport.FileResult(path, "INCOMPLETE", note));
        incomplete.add(path + ": " + note);
    }

    private static List<String> violations(Policy policy, String level, int apiCount, List<String> untested,
                                           List<String> incomplete) {
        List<String> violations = new ArrayList<>();
        if (policy.failOn() != null && LEVELS.indexOf(level) >= LEVELS.indexOf(policy.failOn())) {
            violations.add("위험 등급 " + level + "이(가) 기준 " + policy.failOn() + " 이상입니다.");
        }
        if (policy.requireTests() && !untested.isEmpty()) {
            violations.add("테스트가 참조하지 않는 클래스를 변경했습니다: " + String.join(", ", untested));
        }
        if (policy.maxApis() >= 0 && apiCount > policy.maxApis()) {
            violations.add("영향 후보 API " + apiCount + "개가 허용 " + policy.maxApis() + "개를 넘습니다.");
        }
        if (policy.strict() && !incomplete.isEmpty()) {
            violations.add("분석하지 못한 변경이 " + incomplete.size() + "건 있습니다.");
        }
        return List.copyOf(violations);
    }

    private static List<String> describe(Policy policy) {
        List<String> rules = new ArrayList<>();
        if (policy.failOn() != null) rules.add("위험 등급 " + policy.failOn() + " 이상이면 실패");
        if (policy.requireTests()) rules.add("테스트가 참조하지 않는 클래스를 변경하면 실패");
        if (policy.maxApis() >= 0) rules.add("영향 후보 API가 " + policy.maxApis() + "개를 넘으면 실패");
        if (policy.strict()) rules.add("분석하지 못한 변경이 있으면 실패");
        return List.copyOf(rules);
    }
}
