package com.devsphere.ax.insight;

import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.model.*;
import com.devsphere.ax.model.ProjectInsights.*;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Diagnoses a whole project before any change is chosen.
 * Every finding is a deterministic rule over the static software graph; nothing is predicted or generated.
 */
public class ProjectInsightAnalyzer {
    private static final int MAX_REACH_METHODS = 300;
    private static final int MAX_HOTSPOTS = 10;
    private static final int MAX_LIST = 20;
    private static final int MAX_API_FLOWS = 100;
    private static final int MAX_FLOW_METHODS = 200;
    private static final Set<NodeType> PRODUCTION = Set.of(
            NodeType.CONTROLLER, NodeType.SERVICE, NodeType.REPOSITORY, NodeType.ENTITY, NodeType.CLASS);
    /** Entities are excluded: they are normally exercised through the code that uses them. */
    private static final Set<NodeType> TEST_TARGETS = Set.of(
            NodeType.CONTROLLER, NodeType.SERVICE, NodeType.REPOSITORY, NodeType.CLASS);
    private static final Set<String> CLASS_RELATIONS = Set.of("USES", "DEPENDS_ON", "MANAGES", "INHERITS");
    private static final Pattern ACCESSOR = Pattern.compile("(get|set|is)[A-Z].*");
    /** Helpers kept under src/test are test code even when they carry no test annotation. */
    private static final Pattern TEST_SOURCE = Pattern.compile("(^|.*/)src/test/.*");

    public ProjectInsights analyze(SoftwareGraph graph) {
        Map<String, GraphNode> classes = new LinkedHashMap<>();
        int testClasses = 0, methods = 0, apiCount = 0, tableCount = 0;
        Map<String, String> owner = new HashMap<>();
        Map<String, List<String>> declared = new HashMap<>();
        declarations(graph, owner, declared);
        List<GraphNode> sorted = graph.nodes().stream().sorted(Comparator.comparing(GraphNode::id)).toList();
        for (GraphNode n : sorted) {
            if (PRODUCTION.contains(n.type()) && !isTestSource(n)) classes.put(n.id(), n);
            else if (n.type() == NodeType.TEST) testClasses++;
            else if (n.type() == NodeType.API) apiCount++;
            else if (n.type() == NodeType.TABLE) tableCount++;
        }
        for (GraphNode n : sorted) {
            if (n.type() == NodeType.METHOD && classes.containsKey(owner.get(n.id()))) methods++;
        }

        Map<String, Set<String>> dependencies = classDependencies(graph, classes, declared, owner);
        Set<String> tested = testedClasses(graph, classes, declared, owner);

        // ---- hotspots: methods that the most APIs and callers actually go through ----
        List<Reach> ranked = new ArrayList<>();
        for (GraphNode method : sorted) {
            if (method.type() != NodeType.METHOD || !classes.containsKey(owner.get(method.id()))) continue;
            if (isBoilerplate(graph, method, classes.get(owner.get(method.id())))) continue;
            ranked.add(reach(graph, method, classes, owner, declared));
        }
        int rankedMethods = ranked.size();
        ranked.removeIf(r -> r.apis() == 0 && r.callers() == 0);
        ranked.sort(Comparator.comparingInt(Reach::apis).reversed()
                .thenComparing(Comparator.comparingInt(Reach::callers).reversed())
                .thenComparing(r -> r.method().name()).thenComparing(r -> r.method().id()));
        List<Hotspot> topHotspots = ranked.stream().limit(MAX_HOTSPOTS).map(r ->
                new Hotspot(r.method().id(), r.method().name(), r.method().sourcePath(), r.method().line(),
                        r.apis(), r.callers(), tested.contains(owner.get(r.method().id())))
        ).toList();

        // ---- test links ----
        List<GraphNode> testTargets = classes.values().stream().filter(n -> TEST_TARGETS.contains(n.type())).toList();
        List<ClassRef> unlinked = testTargets.stream().filter(n -> !tested.contains(n.id()))
                .sorted(Comparator.comparingInt((GraphNode n) -> dependentsOf(dependencies, n.id())).reversed()
                        .thenComparing(GraphNode::name))
                .map(this::ref).toList();
        int linked = testTargets.size() - unlinked.size();

        // ---- cycles, layer rules, hubs ----
        List<Cycle> cycles = cycles(classes, dependencies);
        List<LayerIssue> issues = layerIssues(classes, dependencies);
        List<Hub> hubs = classes.values().stream()
                .map(n -> new Hub(ref(n), dependentsOf(dependencies, n.id()), dependencies.getOrDefault(n.id(), Set.of()).size()))
                .filter(h -> h.dependents() >= 2)
                .sorted(Comparator.comparingInt(Hub::dependents).reversed()
                        .thenComparing(Comparator.comparingInt(Hub::dependencies).reversed())
                        .thenComparing(h -> h.type().name()))
                .limit(5).toList();

        List<ApiFlow> flows = sorted.stream().filter(n -> n.type() == NodeType.API)
                .sorted(Comparator.comparing(GraphNode::name))
                .limit(MAX_API_FLOWS).map(api -> flow(graph, api, owner, declared)).toList();

        List<Action> actions = actions(topHotspots, unlinked, testTargets.size(), cycles, issues);

        List<String> notes = new ArrayList<>();
        notes.add("정적 분석으로 확인한 관계만 사용합니다. Reflection·런타임 주입·이벤트 흐름은 빠질 수 있습니다.");
        notes.add("'테스트 연결'은 테스트 코드가 클래스를 참조하는지를 뜻하며 실행 커버리지가 아닙니다. Entity는 대상에서 제외합니다.");
        notes.add("핵심 메서드는 도달하는 API 수, 호출하는 메서드 수의 순서입니다. getter/setter와 toString 류는 제외합니다. 위험지수(CRI)는 '이 메서드 분석'에서 확인합니다.");
        notes.add("API 데이터 흐름은 핸들러에서 호출로 이어지는 경로만 따라갑니다. @ModelAttribute처럼 프레임워크가 대신 호출하는 메서드는 포함하지 않습니다.");
        if (apiCount > flows.size()) notes.add("API 흐름은 처음 " + flows.size() + "개만 표시합니다.");

        return new ProjectInsights(classes.size(), testClasses, methods, apiCount, tableCount,
                rankedMethods, topHotspots,
                testTargets.size(), linked, cap(unlinked), cycles.size(), cap(cycles), issues.size(), cap(issues),
                flows, hubs, actions, List.copyOf(notes));
    }

    /** Ids of production classes that test code references directly. Shared with the change gate. */
    public Set<String> testLinkedClassIds(SoftwareGraph graph) {
        Map<String, GraphNode> classes = new LinkedHashMap<>();
        for (GraphNode n : graph.nodes()) {
            if (PRODUCTION.contains(n.type()) && !isTestSource(n)) classes.put(n.id(), n);
        }
        Map<String, String> owner = new HashMap<>();
        Map<String, List<String>> declared = new HashMap<>();
        declarations(graph, owner, declared);
        return testedClasses(graph, classes, declared, owner);
    }

    private static void declarations(SoftwareGraph graph, Map<String, String> owner, Map<String, List<String>> declared) {
        for (GraphEdge e : graph.edges()) {
            if (!"DECLARES".equals(e.type())) continue;
            owner.put(e.target(), e.source());
            declared.computeIfAbsent(e.source(), k -> new ArrayList<>()).add(e.target());
        }
    }

    private static <T> List<T> cap(List<T> values) {
        return List.copyOf(values.subList(0, Math.min(MAX_LIST, values.size())));
    }

    private boolean isTestSource(GraphNode n) {
        return TEST_SOURCE.matcher(n.sourcePath().replace('\\', '/')).matches();
    }

    private ClassRef ref(GraphNode n) {
        return new ClassRef(n.id(), n.name(), n.type().name(), n.sourcePath(), n.line());
    }

    private boolean isBoilerplate(SoftwareGraph graph, GraphNode method, GraphNode type) {
        String name = method.attributes().getOrDefault("methodName", "");
        if (name.equals("toString") || name.equals("hashCode") || name.equals("equals")) return true;
        if (type.type() != NodeType.ENTITY && type.type() != NodeType.CLASS) return false;
        return ACCESSOR.matcher(name).matches()
                && graph.outgoing(method.id()).stream().noneMatch(e -> "CALLS".equals(e.type()));
    }

    /** Upstream walk over CALLS (and interface declarations) from one method. */
    private Reach reach(SoftwareGraph graph, GraphNode method, Map<String, GraphNode> classes,
                        Map<String, String> owner, Map<String, List<String>> declared) {
        Set<String> seen = new HashSet<>(List.of(method.id()));
        Set<String> apis = new HashSet<>();
        Set<String> callers = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>(List.of(method.id()));
        while (!queue.isEmpty() && seen.size() <= MAX_REACH_METHODS) {
            String current = queue.poll();
            for (GraphEdge edge : graph.incoming(current)) {
                if ("HANDLED_BY".equals(edge.type())) apis.add(edge.source());
                if (!"CALLS".equals(edge.type()) || !classes.containsKey(owner.get(edge.source()))) continue;
                if (seen.add(edge.source())) { callers.add(edge.source()); queue.add(edge.source()); }
            }
            // Calls made through an interface arrive at its declaration, not at the implementation.
            GraphNode node = graph.node(current).orElseThrow();
            for (GraphEdge inherits : graph.outgoing(owner.get(current))) {
                if (!"INHERITS".equals(inherits.type())) continue;
                for (String candidate : declared.getOrDefault(inherits.target(), List.of())) {
                    if (sameSignature(node, graph.node(candidate).orElseThrow()) && seen.add(candidate)) queue.add(candidate);
                }
            }
        }
        return new Reach(method, apis.size(), callers.size());
    }

    private record Reach(GraphNode method, int apis, int callers) {}

    /** Class-to-class dependencies: declared type relations plus method calls lifted to their owner classes. */
    private Map<String, Set<String>> classDependencies(SoftwareGraph graph, Map<String, GraphNode> classes,
                                                       Map<String, List<String>> declared, Map<String, String> owner) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        for (String id : classes.keySet()) {
            Set<String> targets = new TreeSet<>();
            for (GraphEdge e : graph.outgoing(id)) {
                if (CLASS_RELATIONS.contains(e.type()) && classes.containsKey(e.target())) targets.add(e.target());
            }
            for (String method : declared.getOrDefault(id, List.of())) {
                for (GraphEdge e : graph.outgoing(method)) {
                    if (!"CALLS".equals(e.type())) continue;
                    String target = owner.getOrDefault(e.target(), e.target());
                    if (classes.containsKey(target)) targets.add(target);
                }
            }
            targets.remove(id);
            result.put(id, targets);
        }
        return result;
    }

    private int dependentsOf(Map<String, Set<String>> dependencies, String id) {
        int count = 0;
        for (Set<String> targets : dependencies.values()) if (targets.contains(id)) count++;
        return count;
    }

    private Set<String> testedClasses(SoftwareGraph graph, Map<String, GraphNode> classes,
                                      Map<String, List<String>> declared, Map<String, String> owner) {
        Set<String> tested = new HashSet<>();
        for (GraphNode test : graph.nodes()) {
            boolean support = PRODUCTION.contains(test.type()) && isTestSource(test);
            if (test.type() != NodeType.TEST && !support) continue;
            List<String> sources = new ArrayList<>(declared.getOrDefault(test.id(), List.of()));
            sources.add(test.id());
            for (String source : sources) {
                for (GraphEdge e : graph.outgoing(source)) {
                    if (!"TESTS".equals(e.type()) && !"CALLS".equals(e.type())) continue;
                    String target = owner.getOrDefault(e.target(), e.target());
                    if (classes.containsKey(target)) tested.add(target);
                }
            }
        }
        return tested;
    }

    /** Iterative Tarjan so that very deep dependency chains cannot overflow the stack. */
    private List<Cycle> cycles(Map<String, GraphNode> classes, Map<String, Set<String>> dependencies) {
        Map<String, Integer> index = new HashMap<>(), low = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> onStack = new HashSet<>();
        List<List<String>> components = new ArrayList<>();
        int counter = 0;
        for (String root : classes.keySet()) {
            if (index.containsKey(root)) continue;
            Deque<Map.Entry<String, Iterator<String>>> work = new ArrayDeque<>();
            index.put(root, counter); low.put(root, counter++); stack.push(root); onStack.add(root);
            work.push(Map.entry(root, dependencies.getOrDefault(root, Set.of()).iterator()));
            while (!work.isEmpty()) {
                var frame = work.peek();
                String node = frame.getKey();
                if (frame.getValue().hasNext()) {
                    String next = frame.getValue().next();
                    if (!index.containsKey(next)) {
                        index.put(next, counter); low.put(next, counter++); stack.push(next); onStack.add(next);
                        work.push(Map.entry(next, dependencies.getOrDefault(next, Set.of()).iterator()));
                    } else if (onStack.contains(next)) {
                        low.put(node, Math.min(low.get(node), index.get(next)));
                    }
                    continue;
                }
                work.pop();
                if (!work.isEmpty()) {
                    String parent = work.peek().getKey();
                    low.put(parent, Math.min(low.get(parent), low.get(node)));
                }
                if (low.get(node).equals(index.get(node))) {
                    List<String> component = new ArrayList<>();
                    String member;
                    do { member = stack.pop(); onStack.remove(member); component.add(member); } while (!member.equals(node));
                    if (component.size() > 1) { Collections.sort(component); components.add(component); }
                }
            }
        }
        return components.stream().map(component -> {
            boolean entityOnly = component.stream().allMatch(id -> classes.get(id).type() == NodeType.ENTITY);
            List<String> path = shortestCycle(component.get(0), new HashSet<>(component), dependencies)
                    .stream().map(id -> classes.get(id).name()).toList();
            return new Cycle(component.size(),
                    component.stream().limit(MAX_LIST).map(id -> ref(classes.get(id))).toList(), path, entityOnly);
        }).sorted(Comparator.comparing(Cycle::entityOnly)
                .thenComparing(Comparator.comparingInt(Cycle::size).reversed())
                .thenComparing(c -> c.members().get(0).name())).toList();
    }

    /** Breadth-first search back to the start gives a concrete, checkable example of the cycle. */
    private List<String> shortestCycle(String start, Set<String> component, Map<String, Set<String>> dependencies) {
        Map<String, String> previous = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            String node = queue.poll();
            for (String next : dependencies.getOrDefault(node, Set.of())) {
                if (!component.contains(next)) continue;
                if (next.equals(start)) {
                    LinkedList<String> path = new LinkedList<>();
                    for (String cursor = node; cursor != null; cursor = previous.get(cursor)) path.addFirst(cursor);
                    path.add(start);
                    return path;
                }
                if (previous.containsKey(next)) continue;
                previous.put(next, node);
                queue.add(next);
            }
        }
        return List.of(start);
    }

    private List<LayerIssue> layerIssues(Map<String, GraphNode> classes, Map<String, Set<String>> dependencies) {
        List<LayerIssue> issues = new ArrayList<>();
        for (var entry : dependencies.entrySet()) {
            GraphNode from = classes.get(entry.getKey());
            for (String targetId : entry.getValue()) {
                GraphNode to = classes.get(targetId);
                String severity = null, rule = null;
                boolean upper = to.type() == NodeType.SERVICE || to.type() == NodeType.CONTROLLER;
                if ((from.type() == NodeType.REPOSITORY || from.type() == NodeType.ENTITY) && upper) {
                    severity = "HIGH"; rule = "데이터 계층이 상위 계층에 의존";
                } else if (from.type() == NodeType.SERVICE && to.type() == NodeType.CONTROLLER) {
                    severity = "HIGH"; rule = "서비스가 컨트롤러에 의존";
                } else if (from.type() == NodeType.CONTROLLER && to.type() == NodeType.REPOSITORY) {
                    severity = "CHECK"; rule = "컨트롤러가 저장소를 직접 사용";
                }
                if (rule != null) issues.add(new LayerIssue(severity, rule, ref(from), ref(to)));
            }
        }
        issues.sort(Comparator.comparing((LayerIssue i) -> i.severity().equals("HIGH") ? 0 : 1)
                .thenComparing(i -> i.from().name()).thenComparing(i -> i.to().name()));
        return issues;
    }

    /** Follows only downstream calls from the API handler, so tables are reached through a real call path. */
    private ApiFlow flow(SoftwareGraph graph, GraphNode api, Map<String, String> owner, Map<String, List<String>> declared) {
        List<String> handlers = graph.outgoing(api.id()).stream().filter(e -> "HANDLED_BY".equals(e.type()))
                .map(GraphEdge::target).toList();
        Deque<String> queue = new ArrayDeque<>(handlers);
        Set<String> seen = new HashSet<>(handlers);
        Set<String> services = new TreeSet<>(), repositories = new TreeSet<>(), tables = new TreeSet<>();
        while (!queue.isEmpty() && seen.size() <= MAX_FLOW_METHODS) {
            String current = queue.poll();
            String typeId = owner.getOrDefault(current, current);
            GraphNode type = graph.node(typeId).orElse(null);
            if (type == null) continue;
            if (type.type() == NodeType.SERVICE) services.add(type.name());
            if (type.type() == NodeType.REPOSITORY) {
                repositories.add(type.name());
                for (GraphEdge managed : graph.outgoing(typeId)) {
                    if (!"MANAGES".equals(managed.type())) continue;
                    for (GraphEdge mapped : graph.outgoing(managed.target())) {
                        if ("MAPS_TO".equals(mapped.type())) graph.node(mapped.target()).ifPresent(t -> tables.add(t.name()));
                    }
                }
            }
            boolean calls = false;
            for (GraphEdge e : graph.outgoing(current)) {
                if (!"CALLS".equals(e.type())) continue;
                calls = true;
                if (seen.add(e.target())) queue.add(e.target());
            }
            // A method without calls on a type that has implementations is treated as an interface declaration.
            if (!calls && owner.containsKey(current)) {
                GraphNode method = graph.node(current).orElseThrow();
                for (GraphEdge inherits : graph.incoming(typeId)) {
                    if (!"INHERITS".equals(inherits.type())) continue;
                    for (String candidate : declared.getOrDefault(inherits.source(), List.of())) {
                        GraphNode other = graph.node(candidate).orElseThrow();
                        if (sameSignature(method, other) && seen.add(candidate)) queue.add(candidate);
                    }
                }
            }
        }
        String handler = handlers.stream().map(id -> graph.node(id).map(GraphNode::name).orElse(id)).sorted()
                .findFirst().orElse("");
        return new ApiFlow(api.id(), api.name(), handler, List.copyOf(services), List.copyOf(repositories), List.copyOf(tables));
    }

    private boolean sameSignature(GraphNode a, GraphNode b) {
        return Objects.equals(a.attributes().get("methodName"), b.attributes().get("methodName"))
                && Objects.equals(a.attributes().get("parameterCount"), b.attributes().get("parameterCount"));
    }

    private List<Action> actions(List<Hotspot> hotspots, List<ClassRef> unlinked, int testTargets,
                                 List<Cycle> cycles, List<LayerIssue> issues) {
        List<Action> actions = new ArrayList<>();
        hotspots.stream().filter(h -> h.apiReach() > 0 && !h.ownerHasTest()).findFirst().ifPresent(h ->
                actions.add(new Action("HIGH", "테스트 연결 없는 핵심 메서드에 테스트 추가",
                        h.name() + "는 API " + h.apiReach() + "개가 거치지만 이 클래스를 참조하는 테스트가 없습니다.", h.nodeId())));
        issues.stream().filter(i -> i.severity().equals("HIGH")).findFirst().ifPresent(i ->
                actions.add(new Action("HIGH", "계층 의존 방향 바로잡기",
                        i.from().name() + " → " + i.to().name() + ": " + i.rule(), i.from().nodeId())));
        cycles.stream().filter(c -> !c.entityOnly()).findFirst().ifPresent(c ->
                actions.add(new Action("HIGH", "순환 의존 끊기",
                        String.join(" → ", c.examplePath()), c.members().get(0).nodeId())));
        long direct = issues.stream().filter(i -> i.severity().equals("CHECK")).count();
        if (direct > 0) {
            LayerIssue first = issues.stream().filter(i -> i.severity().equals("CHECK")).findFirst().orElseThrow();
            actions.add(new Action("CHECK", "컨트롤러의 저장소 직접 접근 검토",
                    direct + "건. 예: " + first.from().name() + " → " + first.to().name() + ". 의도한 구조인지 확인하세요.",
                    first.from().nodeId()));
        }
        if (!unlinked.isEmpty()) {
            actions.add(new Action("CHECK", "테스트 연결 넓히기",
                    "대상 클래스 " + testTargets + "개 중 " + unlinked.size() + "개를 참조하는 테스트가 없습니다. 의존이 많은 "
                            + unlinked.get(0).name() + "부터 확인하세요.", unlinked.get(0).nodeId()));
        }
        return List.copyOf(actions);
    }
}
