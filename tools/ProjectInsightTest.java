import com.devsphere.ax.analyzer.JavaStaticAnalyzer;
import com.devsphere.ax.graph.GraphBuilder;
import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.insight.ProjectInsightAnalyzer;
import com.devsphere.ax.model.ProjectInsights;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** JDK-only regression checks for the project diagnosis. */
public class ProjectInsightTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        Path sample = Path.of(args.length == 0 ? "sample-project" : args[0]);
        sampleProject(graph(sample));

        Path dir = Files.createTempDirectory("insight-test-");
        try {
            rules(dir);
            Path empty = Files.createDirectory(dir.resolve("empty"));
            ProjectInsights nothing = new ProjectInsightAnalyzer().analyze(graph(empty));
            check(nothing.productionClasses() == 0 && nothing.hotspots().isEmpty() && nothing.actions().isEmpty(),
                    "An empty project produces an empty diagnosis, not an error");
        } finally {
            try (Stream<Path> paths = Files.walk(dir)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("ALL PROJECT INSIGHT TESTS PASSED: " + passed);
    }

    private static void sampleProject(SoftwareGraph graph) {
        ProjectInsightAnalyzer analyzer = new ProjectInsightAnalyzer();
        ProjectInsights value = analyzer.analyze(graph);
        check(value.apiCount() == 2 && value.tableCount() == 3, "APIs and tables counted");
        check(value.hotspots().get(0).name().startsWith("AuditService.recordPayment"), "Most shared method ranked first");
        check(!value.hotspots().get(0).ownerHasTest(), "Missing test link on the top method reported");
        check(value.hotspots().stream().allMatch(h -> graph.node(h.nodeId()).isPresent()), "Every hotspot exists in the graph");
        check(value.testLinkedClasses() == 2 && value.testTargetClasses() == 8, "Test-linked classes counted");
        check(value.unlinkedClasses().size() == value.testTargetClasses() - value.testLinkedClasses(), "Unlinked classes listed");
        check(value.cycleCount() == 0 && value.layerIssueCount() == 0, "Clean structure has no findings");
        ProjectInsights.ApiFlow create = value.apiFlows().stream().filter(f -> f.name().equals("POST /orders")).findFirst().orElseThrow();
        check(create.tables().containsAll(List.of("orders", "payments", "stock")), "Tables reached through real calls");
        ProjectInsights.ApiFlow delete = value.apiFlows().stream().filter(f -> f.name().startsWith("DELETE")).findFirst().orElseThrow();
        check(delete.tables().equals(List.of("orders")), "A sibling handler does not inherit unrelated tables");
        check(value.actions().stream().anyMatch(a -> a.severity().equals("HIGH")), "Untested shared method becomes an action");
        check(!value.notes().isEmpty(), "Limits are stated with the result");
        check(value.equals(analyzer.analyze(graph)), "Same input gives the same diagnosis");
    }

    private static void rules(Path dir) throws Exception {
        write(dir, "src/main/java/demo/AService.java", """
                package demo;
                import org.springframework.stereotype.Service;
                @Service public class AService {
                    private final BService b;
                    public AService(BService b) { this.b = b; }
                    public void run() { b.help(); }
                    public void back() {}
                }
                """);
        write(dir, "src/main/java/demo/BService.java", """
                package demo;
                import org.springframework.stereotype.Service;
                @Service public class BService {
                    private final AService a;
                    public BService(AService a) { this.a = a; }
                    public void help() { a.back(); }
                }
                """);
        write(dir, "src/main/java/demo/BadRepository.java", """
                package demo;
                import org.springframework.stereotype.Repository;
                @Repository public class BadRepository {
                    private final AService a;
                    public BadRepository(AService a) { this.a = a; }
                    public void save() { a.run(); }
                }
                """);
        write(dir, "src/main/java/demo/WebController.java", """
                package demo;
                import org.springframework.web.bind.annotation.*;
                @RestController public class WebController {
                    private final BadRepository repository;
                    public WebController(BadRepository repository) { this.repository = repository; }
                    @PostMapping("/things") public void create() { repository.save(); }
                }
                """);
        write(dir, "src/test/java/demo/TestSupport.java", """
                package demo;
                public class TestSupport {
                    private BService b;
                    public void prepare() { b.help(); }
                }
                """);
        ProjectInsights value = new ProjectInsightAnalyzer().analyze(graph(dir));
        check(value.productionClasses() == 4, "Helpers under src/test are not production classes");
        check(value.unlinkedClasses().stream().noneMatch(c -> c.name().equals("TestSupport")), "Test helper is never a test gap");
        check(value.unlinkedClasses().stream().noneMatch(c -> c.name().equals("BService")), "A test helper reference links the class");
        check(value.cycleCount() == 1 && !value.cycles().get(0).entityOnly(), "Service cycle found");
        List<String> path = value.cycles().get(0).examplePath();
        check(path.size() == 3 && path.get(0).equals(path.get(2)), "Cycle example returns to its start");
        check(value.layerIssues().stream().anyMatch(i -> i.severity().equals("HIGH") && i.from().name().equals("BadRepository")),
                "Repository depending on a service is flagged");
        check(value.layerIssues().stream().anyMatch(i -> i.severity().equals("CHECK") && i.from().name().equals("WebController")),
                "Controller using a repository is marked for review");
        check(value.layerIssues().get(0).severity().equals("HIGH"), "Severe findings come first");
        check(value.actions().stream().anyMatch(a -> a.title().contains("순환")), "Cycle becomes an action");
        check(value.apiFlows().size() == 1 && value.apiFlows().get(0).repositories().equals(List.of("BadRepository")),
                "API flow follows the handler calls");
    }

    private static void write(Path root, String path, String source) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    private static SoftwareGraph graph(Path root) throws Exception {
        return new GraphBuilder().build("insight-test", new JavaStaticAnalyzer().analyzeDirectory(root));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
        System.out.println("PASS " + message);
    }
}
