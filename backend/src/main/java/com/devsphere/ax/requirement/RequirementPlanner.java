package com.devsphere.ax.requirement;

import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.impact.ImpactAnalyzer;
import com.devsphere.ax.model.*;
import com.devsphere.ax.model.RequirementPlan.Candidate;
import com.devsphere.ax.model.RequirementPlan.Target;
import com.devsphere.ax.model.RequirementPlan.Task;
import com.devsphere.ax.model.RequirementPlan.TestPriority;
import com.devsphere.ax.requirement.RequirementTerms.Concept;

import java.util.*;

/**
 * Builds a change plan for a requirement that has no commit yet:
 * name matching picks starting points, and graph traversal finds what is connected to them.
 * No dependency is invented; every target is a node of the analysed graph.
 */
public class RequirementPlanner {
    public static final int MAX_REQUIREMENT_CHARS = 2000;
    private static final int MAX_CANDIDATES = 20;
    private static final int MAX_SEEDS = 8;
    private static final int MAX_TARGETS = 12;

    private final ImpactAnalyzer impactAnalyzer = new ImpactAnalyzer();

    public RequirementPlan plan(SoftwareGraph graph, String requirement, AnalysisScope scope) {
        if (requirement == null || requirement.isBlank()) throw new IllegalArgumentException("요구사항을 입력해주세요.");
        String text = requirement.trim();
        if (text.length() > MAX_REQUIREMENT_CHARS) {
            throw new IllegalArgumentException("요구사항은 " + MAX_REQUIREMENT_CHARS + "자 이하로 입력해주세요.");
        }
        AnalysisScope effective = scope == null ? AnalysisScope.FEATURE : scope;

        List<Concept> concepts = RequirementTerms.concepts(text);
        Set<String> identifiers = RequirementTerms.identifiers(text);
        boolean hasNoun = concepts.stream().anyMatch(c -> !c.action());

        Set<String> matched = new LinkedHashSet<>();
        List<Candidate> scored = new ArrayList<>();
        for (GraphNode node : graph.nodes()) {
            if (!isProductionNode(graph, node)) continue;
            Candidate candidate = score(graph, node, concepts, identifiers, hasNoun);
            if (candidate == null) continue;
            matched.addAll(candidate.matchedTerms());
            scored.add(candidate);
        }
        // Ties prefer business logic, so traversal starts where behaviour is usually changed.
        scored.sort(Comparator.comparingDouble(Candidate::score).reversed()
                .thenComparingInt((Candidate c) -> seedPreference(graph.node(c.nodeId()).orElseThrow(), graph))
                .thenComparing(Candidate::name).thenComparing(Candidate::nodeId));

        List<Candidate> candidates = new ArrayList<>();
        double top = scored.isEmpty() ? 0 : scored.get(0).score();
        int seedCount = 0;
        for (Candidate c : scored.stream().limit(MAX_CANDIDATES).toList()) {
            boolean seed = seedCount < MAX_SEEDS && c.score() >= top * 0.5;
            if (seed) seedCount++;
            candidates.add(new Candidate(c.nodeId(), c.name(), c.type(), c.sourcePath(), c.line(), c.score(),
                    c.matchedTerms(), seed));
        }

        List<String> matchedTerms = concepts.stream().map(Concept::label).filter(matched::contains).toList();
        List<String> unmatchedTerms = concepts.stream().map(Concept::label).filter(l -> !matched.contains(l)).toList();

        Map<String, Reach> reached = new LinkedHashMap<>();
        int maxRisk = 0;
        String riskLevel = "NONE";
        for (Candidate seed : candidates) {
            if (!seed.seed()) continue;
            ImpactResult result = impactAnalyzer.analyze(graph, seed.nodeId(), effective, null);
            if ("NONE".equals(riskLevel) || result.riskScore() > maxRisk) {
                maxRisk = result.riskScore();
                riskLevel = result.riskLevel();
            }
            for (ImpactResult.ImpactNode n : result.directImpact()) reach(reached, n, seed);
            for (ImpactResult.ImpactNode n : result.indirectImpact()) reach(reached, n, seed);
        }

        Set<String> candidateIds = new LinkedHashSet<>();
        candidates.forEach(c -> candidateIds.add(c.nodeId()));
        Set<String> matchedClasses = new LinkedHashSet<>();
        for (Candidate c : candidates) owningClass(graph, c.nodeId()).ifPresent(owner -> matchedClasses.add(owner.id()));

        List<TestPriority> testPriorities = testPriorities(graph, reached, matchedClasses, seedCount);
        List<String> testGaps = matchedClasses.stream()
                .map(id -> graph.node(id).orElseThrow())
                .filter(n -> n.type() == NodeType.CONTROLLER || n.type() == NodeType.SERVICE
                        || n.type() == NodeType.REPOSITORY || n.type() == NodeType.CLASS)
                .filter(n -> graph.incoming(n.id()).stream().noneMatch(e -> "TESTS".equals(e.type())))
                .map(GraphNode::name).distinct().sorted().toList();

        List<String> apis = namesInScope(graph, candidateIds, reached, EnumSet.of(NodeType.API));
        List<String> data = namesInScope(graph, candidateIds, reached,
                EnumSet.of(NodeType.ENTITY, NodeType.TABLE, NodeType.REPOSITORY));

        List<Task> tasks = candidates.isEmpty() ? List.of()
                : tasks(graph, candidates, reached, unmatchedTerms, testPriorities, testGaps);

        List<String> notes = new ArrayList<>();
        if (concepts.isEmpty()) {
            notes.add("비교할 단어를 찾지 못했습니다. 업무 용어(주문, 결제 등)나 클래스·메서드 이름을 포함해 입력해주세요.");
        } else if (candidates.isEmpty()) {
            notes.add("이름이 일치하는 기존 코드가 없습니다. 새 기능이거나 코드에서 다른 용어를 쓰는 경우입니다.");
        }
        if (!candidates.isEmpty() && !hasNoun) {
            notes.add("동작 단어만 일치해 후보가 넓을 수 있습니다. 업무 대상을 함께 입력해주세요.");
        }
        if (scored.size() > MAX_CANDIDATES) {
            notes.add("일치한 " + scored.size() + "개 중 점수가 높은 " + MAX_CANDIDATES + "개만 표시합니다.");
        }
        if (text.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HANGUL)) {
            notes.add("한글은 등록된 업무 용어만 비교합니다. 위 단어 목록에 없는 표현은 반영되지 않았으니 영어 단어나 클래스 이름을 함께 적어주세요.");
        }
        notes.add("이름 일치와 정적 의존 관계로 만든 검토 후보입니다. 실제 수정 범위는 소스를 확인해 결정해주세요.");

        return new RequirementPlan(text, effective.name(), matchedTerms, unmatchedTerms, candidates, apis, data,
                tasks, testPriorities, testGaps, maxRisk, riskLevel, notes);
    }

    private Candidate score(SoftwareGraph graph, GraphNode node, List<Concept> concepts,
                            Set<String> identifiers, boolean hasNoun) {
        Set<String> own = new HashSet<>();
        Set<String> context = new HashSet<>();
        String simpleName = node.name();
        if (node.type() == NodeType.METHOD) {
            simpleName = node.attributes().getOrDefault("methodName", node.name());
            own.addAll(RequirementTerms.words(simpleName));
            context.addAll(RequirementTerms.words(node.attributes().getOrDefault("owner", "")));
        } else if (node.type() == NodeType.API) {
            int space = node.name().indexOf(' ');
            String verb = space < 0 ? "" : node.name().substring(0, space);
            own.addAll(RequirementTerms.words(node.name().substring(space + 1).replaceAll("\\{[^}]*}", " ")));
            switch (verb) {
                case "GET" -> own.add("get");
                case "POST" -> own.add("create");
                case "PUT", "PATCH" -> own.add("update");
                case "DELETE" -> own.add("delete");
                default -> { }
            }
        } else {
            own.addAll(RequirementTerms.words(node.name()));
        }

        double score = 0;
        boolean nounMatched = false;
        List<String> labels = new ArrayList<>();
        for (Concept concept : concepts) {
            boolean inName = concept.tokens().stream().anyMatch(own::contains);
            boolean inOwner = concept.tokens().stream().anyMatch(context::contains);
            if (!inName && !inOwner) continue;
            labels.add(concept.label());
            // A method named for the concept inside a class named for it ranks above a passing mention.
            double location = inName ? (inOwner ? 1.25 : 1.0) : 0.5;
            score += location * (concept.action() ? 1.0 : 2.0);
            if (!concept.action()) nounMatched = true;
        }

        // Only a case-exact name with an inner or leading capital counts: "customer" is a word, "Customer" a name.
        boolean mentioned = simpleName.length() >= 5 && identifiers.contains(simpleName)
                && !simpleName.equals(simpleName.toLowerCase(Locale.ROOT));
        if (mentioned) score += 10;

        // "쿠폰 생성" must not select createOrder() just because the verb matches.
        if (score == 0 || (hasNoun && !nounMatched && !mentioned)) return null;
        return new Candidate(node.id(), node.name(), node.type().name(), node.sourcePath(), node.line(),
                score, labels, false);
    }

    private List<Task> tasks(SoftwareGraph graph, List<Candidate> candidates, Map<String, Reach> reached,
                             List<String> unmatchedTerms, List<TestPriority> tests, List<String> testGaps) {
        List<Task> tasks = new ArrayList<>();
        if (!unmatchedTerms.isEmpty()) {
            List<String> checks = new ArrayList<>();
            for (String term : unmatchedTerms) {
                checks.add("'" + term + "'에 대응하는 기존 코드 이름을 찾지 못함: 새 메서드·API·데이터가 필요한지 결정");
            }
            tasks.add(new Task(tasks.size() + 1, "DESIGN", "신규 구현 범위 정의", List.of(), 0, checks));
        }

        addLayer(tasks, graph, candidates, reached, "DATA", "데이터 모델", List.of(
                "필드·컬럼 추가나 타입 변경이 필요한지 확인",
                "기존 데이터의 기본값과 마이그레이션 확인"));
        addLayer(tasks, graph, candidates, reached, "REPOSITORY", "저장소 계층", List.of(
                "필요한 조회·저장 메서드 추가 여부 확인",
                "트랜잭션 범위와 기존 쿼리 영향 확인"));
        addLayer(tasks, graph, candidates, reached, "LOGIC", "비즈니스 로직", List.of(
                "정상 흐름과 예외 흐름 정의",
                "함께 호출하는 서비스의 순서와 실패 처리 확인",
                "같은 요청이 반복될 때의 동작 확인"));
        addLayer(tasks, graph, candidates, reached, "API", "API 계층", List.of(
                "요청·응답 형식과 상태 코드 정의",
                "기존 호출자와의 호환성 확인",
                "입력 검증과 권한 확인"));

        List<Target> testTargets = tests.stream().limit(MAX_TARGETS)
                .map(t -> new Target(t.nodeId(), t.name(), "TEST", t.sourcePath(), t.line(), "CONNECTED", t.reason()))
                .toList();
        List<String> checks = new ArrayList<>();
        if (!tests.isEmpty()) checks.add("우선순위 순서로 기존 테스트 실행");
        else checks.add("연결된 기존 테스트가 없어 회귀 테스트를 먼저 작성");
        checks.add("새 요구사항의 정상·예외 시나리오 테스트 추가");
        if (!testGaps.isEmpty()) checks.add("테스트가 연결되지 않은 대상 보강: " + String.join(", ", testGaps));
        tasks.add(new Task(tasks.size() + 1, "TEST", "회귀 테스트와 검증", testTargets,
                Math.max(0, tests.size() - MAX_TARGETS), checks));
        return tasks;
    }

    private void addLayer(List<Task> tasks, SoftwareGraph graph, List<Candidate> candidates,
                          Map<String, Reach> reached, String layer, String label, List<String> checks) {
        LinkedHashMap<String, Target> targets = new LinkedHashMap<>();
        for (Candidate c : candidates) {
            GraphNode node = graph.node(c.nodeId()).orElseThrow();
            if (!layer.equals(layerOf(graph, node))) continue;
            targets.put(node.id(), target(node, "MATCHED", "이름 일치: " + (c.matchedTerms().isEmpty()
                    ? "직접 언급" : String.join(", ", c.matchedTerms()))));
        }
        int matched = targets.size();

        reached.entrySet().stream()
                .filter(e -> e.getValue().depth <= 2 && !targets.containsKey(e.getKey()))
                .sorted(Comparator.<Map.Entry<String, Reach>>comparingInt(e -> e.getValue().depth)
                        .thenComparing(e -> -e.getValue().confidence)
                        .thenComparing(Map.Entry::getKey))
                .forEach(e -> {
                    GraphNode node = graph.node(e.getKey()).orElseThrow();
                    if (!isProductionNode(graph, node) || !layer.equals(layerOf(graph, node))) return;
                    targets.put(node.id(), target(node, "CONNECTED",
                            e.getValue().firstSeed + "에서 " + e.getValue().depth + "단계 연결"));
                });

        if (targets.isEmpty()) return;
        List<Target> shown = targets.values().stream().limit(MAX_TARGETS).toList();
        tasks.add(new Task(tasks.size() + 1, layer, label + (matched > 0 ? " 수정 검토" : " 영향 확인"), shown,
                targets.size() - shown.size(), checks));
    }

    private List<TestPriority> testPriorities(SoftwareGraph graph, Map<String, Reach> reached,
                                              Set<String> matchedClasses, int seedCount) {
        Map<String, TestEvidence> evidence = new LinkedHashMap<>();
        for (var entry : reached.entrySet()) {
            Optional<GraphNode> owner = owningClass(graph, entry.getKey()).filter(n -> n.type() == NodeType.TEST);
            if (owner.isEmpty()) continue;
            TestEvidence e = evidence.computeIfAbsent(owner.get().id(), k -> new TestEvidence());
            e.seeds.addAll(entry.getValue().seeds);
            e.depth = Math.min(e.depth, entry.getValue().depth);
            e.confidence = Math.max(e.confidence, entry.getValue().confidence);
        }
        for (String classId : matchedClasses) {
            for (GraphEdge edge : graph.incoming(classId)) {
                if (!"TESTS".equals(edge.type())) continue;
                TestEvidence e = evidence.computeIfAbsent(edge.source(), k -> new TestEvidence());
                e.direct.add(classId);
                e.confidence = Math.max(e.confidence, edge.confidence());
            }
        }

        List<TestPriority> ranked = new ArrayList<>();
        for (var entry : evidence.entrySet()) {
            GraphNode node = graph.node(entry.getKey()).orElseThrow();
            TestEvidence e = entry.getValue();
            double coverage = seedCount == 0 ? 0 : (double) e.seeds.size() / seedCount;
            int score = (int) Math.round((e.direct.isEmpty() ? 0 : 50) + 30 * e.confidence + 20 * coverage);
            List<String> reasons = new ArrayList<>();
            if (!e.direct.isEmpty()) reasons.add("일치한 클래스 " + e.direct.size() + "개를 직접 테스트");
            if (!e.seeds.isEmpty()) reasons.add("시작점 " + e.seeds.size() + "/" + seedCount + "개에서 도달");
            if (e.depth != Integer.MAX_VALUE) reasons.add("최단 " + e.depth + "단계");
            ranked.add(new TestPriority(0, node.id(), node.name(), node.sourcePath(), node.line(),
                    Math.min(100, score), String.join(" · ", reasons)));
        }
        ranked.sort(Comparator.comparingInt(TestPriority::score).reversed()
                .thenComparing(TestPriority::name).thenComparing(TestPriority::nodeId));
        List<TestPriority> result = new ArrayList<>();
        for (TestPriority t : ranked) {
            result.add(new TestPriority(result.size() + 1, t.nodeId(), t.name(), t.sourcePath(), t.line(),
                    t.score(), t.reason()));
        }
        return result;
    }

    private List<String> namesInScope(SoftwareGraph graph, Set<String> candidateIds, Map<String, Reach> reached,
                                      Set<NodeType> types) {
        Set<String> ids = new LinkedHashSet<>(candidateIds);
        ids.addAll(reached.keySet());
        return ids.stream().map(id -> graph.node(id).orElseThrow())
                .filter(n -> types.contains(n.type()))
                .map(GraphNode::name).distinct().sorted().toList();
    }

    private static void reach(Map<String, Reach> reached, ImpactResult.ImpactNode node, Candidate seed) {
        Reach r = reached.computeIfAbsent(node.id(), k -> new Reach(seed.name()));
        r.seeds.add(seed.nodeId());
        if (node.depth() < r.depth) {
            r.depth = node.depth();
            r.firstSeed = seed.name();
        }
        r.confidence = Math.max(r.confidence, node.confidence());
    }

    private static Optional<GraphNode> owningClass(SoftwareGraph graph, String id) {
        GraphNode node = graph.node(id).orElse(null);
        if (node == null) return Optional.empty();
        if (node.type() == NodeType.METHOD) {
            return graph.incoming(id).stream().filter(e -> "DECLARES".equals(e.type()))
                    .map(e -> graph.node(e.source()).orElse(null)).filter(Objects::nonNull).findFirst();
        }
        return switch (node.type()) {
            case CONTROLLER, SERVICE, REPOSITORY, ENTITY, CLASS, TEST -> Optional.of(node);
            default -> Optional.empty();
        };
    }

    private static boolean isProductionNode(SoftwareGraph graph, GraphNode node) {
        if (node.type() == NodeType.PROJECT || node.type() == NodeType.PACKAGE || node.type() == NodeType.TEST) return false;
        return owningClass(graph, node.id()).map(owner -> owner.type() != NodeType.TEST).orElse(true);
    }

    private static String layerOf(SoftwareGraph graph, GraphNode node) {
        NodeType type = node.type() == NodeType.METHOD
                ? owningClass(graph, node.id()).map(GraphNode::type).orElse(NodeType.CLASS) : node.type();
        return switch (type) {
            case ENTITY, TABLE -> "DATA";
            case REPOSITORY -> "REPOSITORY";
            case CONTROLLER, API -> "API";
            case TEST -> "TEST";
            default -> "LOGIC";
        };
    }

    private static int seedPreference(GraphNode node, SoftwareGraph graph) {
        return switch (layerOf(graph, node)) {
            case "LOGIC" -> 0;
            case "DATA" -> 1;
            case "REPOSITORY" -> 2;
            default -> 3;
        };
    }

    private static Target target(GraphNode node, String basis, String reason) {
        return new Target(node.id(), node.name(), node.type().name(), node.sourcePath(), node.line(), basis, reason);
    }

    private static final class Reach {
        private final Set<String> seeds = new LinkedHashSet<>();
        private int depth = Integer.MAX_VALUE;
        private double confidence = 0;
        private String firstSeed;
        private Reach(String firstSeed) { this.firstSeed = firstSeed; }
    }

    private static final class TestEvidence {
        private final Set<String> seeds = new LinkedHashSet<>();
        private final Set<String> direct = new LinkedHashSet<>();
        private int depth = Integer.MAX_VALUE;
        private double confidence = 0;
    }
}
