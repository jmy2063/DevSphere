import com.devsphere.ax.analyzer.JavaStaticAnalyzer;
import com.devsphere.ax.gate.GateMarkdown;
import com.devsphere.ax.gate.GateReport;
import com.devsphere.ax.gate.RiskGate;
import com.devsphere.ax.graph.GraphBuilder;
import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.model.AnalysisScope;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** JDK-only regression checks for the change gate. The Git part is skipped when git is not installed. */
public class RiskGateTest {
    private static int passed = 0;
    private static final String SERVICE = "src/main/java/demo/OrderService.java";
    private static final String BASE = """
            package demo;
            import org.springframework.stereotype.Service;
            @Service
            public class OrderService {
                private int limit = 1;
                /** Places an order. */
                public void place() {
                    String url = "http://x/*not a comment";
                    check();
                }
                private void check() {
                }
                public void cancel(String id) {
                    check();
                }
            }
            """;
    private static final String CONTROLLER = """
            package demo;
            import org.springframework.web.bind.annotation.*;
            @RestController
            public class OrderController {
                private final OrderService service;
                public OrderController(OrderService service) { this.service = service; }
                @PostMapping("/orders") public void create() { service.place(); }
            }
            """;
    private static final String TEST = """
            package demo;
            public class OrderControllerTest {
                private OrderController controller;
                void run() { controller.create(); }
            }
            """;
    private static final String TEST_PATH = "src/test/java/demo/OrderControllerTest.java";

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("gate-test-");
        try {
            engine(dir.resolve("engine"));
            if (gitAvailable()) commandLine(dir.resolve("repo"));
            else System.out.println("SKIP git is not installed: command line checks were not run");
        } finally {
            try (Stream<Path> paths = Files.walk(dir)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    path.toFile().setWritable(true);
                    Files.delete(path);
                }
            }
        }
        System.out.println("ALL RISK GATE TESTS PASSED: " + passed);
    }

    private static void engine(Path root) throws Exception {
        GateReport body = run(root, BASE.replace("check();\n    }\n    private", "check();\n        check();\n    }\n    private"), open());
        check(names(body).equals(List.of("OrderService.place()")), "A changed method body starts at that method only");
        check(body.apis().equals(List.of("POST /orders")), "APIs reached by the change are listed");
        check(body.tests().stream().anyMatch(t -> t.fqcn().equals("demo.OrderControllerTest")), "Test candidates carry a runnable class name");
        check(body.passed() && body.incomplete().isEmpty(), "No policy means the gate only reports");

        GateReport removedLine = run(root, BASE.replace("        String url = \"http://x/*not a comment\";\n", ""), open());
        check(names(removedLine).equals(List.of("OrderService.place()")), "A line removed from a method maps to that method");

        GateReport cosmetic = run(root, BASE.replace("/** Places an order. */", "/** Places one order. */")
                .replace("import org.springframework.stereotype.Service;", "import org.springframework.stereotype.Service;\nimport java.util.List;"), open());
        check(cosmetic.starts().isEmpty() && cosmetic.files().get(0).status().equals("COSMETIC"), "Comment and import edits are not scored");

        GateReport inString = run(root, BASE.replace("/*not a comment", "/*still code"), open());
        check(names(inString).equals(List.of("OrderService.place()")), "Comment markers inside a string are code");

        GateReport field = run(root, BASE.replace("limit = 1", "limit = 2"), open());
        check(names(field).equals(List.of("OrderService")), "A field change falls back to the class");

        GateReport removedMethod = run(root, BASE.replace("    public void cancel(String id) {\n        check();\n    }\n", ""), open());
        check(removedMethod.incomplete().stream().anyMatch(n -> n.contains("cancel")), "A removed method is reported");
        check(names(removedMethod).contains("OrderService"), "A removed method falls back to the class");

        GateReport signature = run(root, BASE.replace("cancel(String id)", "cancel(long id)"), open());
        check(names(signature).containsAll(List.of("OrderService.cancel(long)", "OrderService")), "A changed signature covers new method and class");

        String grown = BASE.replace("    public void cancel(String id) {", "    public void refund() {\n        check();\n    }\n    public void cancel(String id) {");
        check(names(run(root, grown, open())).equals(List.of("OrderService.refund()")), "A new method does not drag in its neighbours");

        GateReport tests = run(root, BASE, open(), change(TEST_PATH, TEST, TEST.replace("controller.create();", "controller.create(); controller.create();")));
        check(tests.starts().isEmpty() && tests.tests().size() == 1 && tests.tests().get(0).changed(), "Changed tests are listed, not scored");

        GateReport other = run(root, BASE, open(), new RiskGate.Change("pom.xml", "pom.xml", false, false, Set.of(1), Set.of(1), "", ""));
        check(other.files().get(0).status().equals("NOT_JAVA") && other.incomplete().isEmpty(), "Non-Java files are listed");

        GateReport deleted = run(root, BASE, new RiskGate.Policy(null, false, -1, true),
                new RiskGate.Change("src/main/java/demo/Gone.java", "src/main/java/demo/Gone.java", false, true, Set.of(1), Set.of(), "class Gone {}", ""));
        check(!deleted.incomplete().isEmpty() && !deleted.passed(), "Strict mode fails on a change that cannot be analysed");

        String changed = BASE.replace("limit = 1", "limit = 2");
        check(!run(root, changed, new RiskGate.Policy("LOW", false, -1, false)).passed(), "Risk level policy fails at or above the level");
        check(!run(root, changed, new RiskGate.Policy(null, false, 0, false)).passed(), "API limit policy fails when exceeded");
        check(run(root, changed, new RiskGate.Policy(null, false, 1, false)).passed(), "API limit policy passes at the limit");
        GateReport untested = run(root, changed, new RiskGate.Policy(null, true, -1, false));
        check(!untested.passed() && untested.untestedClasses().equals(List.of("OrderService")), "Changing an unreferenced class can fail the gate");

        String markdown = GateMarkdown.render(untested);
        check(markdown.contains("기준 위반") && markdown.contains("`POST /orders`"), "Report states the verdict and the APIs");
        GateReport hostile = new GateReport("LOCAL", List.of(new GateReport.FileResult("a`|<img>.java", "INCOMPLETE", "@team <b>")),
                List.of(), List.of("GET /`x`|y"), List.of(), List.of(new GateReport.TestRef("T", "bad'; rm -rf .", false)),
                List.of(), 0, "NONE", List.of(), List.of(), List.of());
        String escaped = GateMarkdown.render(hostile);
        check(escaped.contains("`a'\\|<img>.java`") && escaped.contains("\\@team \\<b\\>"), "Names cannot break tables or mention people");
        check(!escaped.contains("rm -rf"), "A name that is not a class name never reaches the command line");

        try {
            new RiskGate.Policy("SOMETIMES", false, -1, false);
            throw new AssertionError("unknown level accepted");
        } catch (IllegalArgumentException expected) {
            check(true, "Unknown risk level rejected");
        }
    }

    private static void commandLine(Path repository) throws Exception {
        Path project = repository.resolve("service module");
        write(project, SERVICE, BASE);
        write(project, "src/main/java/demo/OrderController.java", CONTROLLER);
        write(project, TEST_PATH, TEST);
        write(repository, "outside/Other.java", "class Other { void a() {} }\n");
        git(repository, "init", "-q", "-b", "main");
        git(repository, "config", "user.email", "gate@example.com");
        git(repository, "config", "user.name", "gate");
        git(repository, "config", "core.autocrlf", "false");
        git(repository, "add", "-A");
        git(repository, "commit", "-qm", "base");
        git(repository, "checkout", "-qb", "feature");
        check(cli(project, "--base", "main").code == 0, "An unchanged branch passes");

        write(project, SERVICE, BASE.replace("limit = 1", "limit = 2"));
        git(repository, "commit", "-qam", "field");
        write(project, SERVICE, BASE.replace("limit = 1", "limit = 2").replace("private void check() {\n", "private void check() {\n        limit++;\n"));
        write(project, "src/main/java/demo/Fresh.java", "package demo;\npublic class Fresh { void go() {} }\n");
        write(repository, "outside/Other.java", "class Other { void a() { a(); } }\n");
        // Non-ASCII file names need a UTF-8 locale; risk-gate.sh sets one.
        boolean unicode = System.getProperty("sun.jnu.encoding", "").equalsIgnoreCase("UTF-8");
        if (unicode) write(project, "src/main/java/demo/주문Helper.java", "package demo;\npublic class 주문Helper { void go() {} }\n");
        Path report = repository.resolve("gate report.md");
        Run result = cli(project, "--base", "main", "--out", report.toString());
        check(result.code == 0 && Files.readString(report).contains("변경 시작점"), "Report file written");
        check(result.output.contains("`OrderService.check()`") && result.output.contains("메서드 밖 변경"),
                "Committed and uncommitted changes are both seen");
        check(result.output.contains("`Fresh`"), "A file that was never added is included");
        if (unicode) check(result.output.contains("`주문Helper`"), "A non-ASCII file name is read correctly");
        check(!result.output.contains("Other"), "Changes outside the project folder are ignored");
        check(cli(project, "--base", "main", "--require-tests").code == 1, "Policy violation exits with 1");

        git(repository, "stash", "-uq");
        git(repository, "mv", "service module/" + SERVICE, "service module/src/main/java/demo/RenamedService.java");
        Run renamed = cli(project, "--base", "main", "--strict");
        check(renamed.code == 1 && renamed.output.contains("이름이나 위치가 바뀐 파일"), "A rename is flagged as not fully analysable");

        check(throwsFor(project, "--base", "no-such-ref"), "Unknown base ref is an error, not a pass");
        check(throwsFor(project, "--base", "--output=x"), "Option-like ref rejected");
        check(throwsFor(project), "Missing base rejected");
    }

    private record Run(int code, String output) {}

    private static Run cli(Path project, String... args) throws Exception {
        List<String> all = new ArrayList<>(List.of("--project", project.toString()));
        all.addAll(List.of(args));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = RiskGateCli.run(all.toArray(String[]::new), new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return new Run(code, bytes.toString(StandardCharsets.UTF_8));
    }

    private static boolean throwsFor(Path project, String... args) {
        try {
            cli(project, args);
            return false;
        } catch (Exception expected) {
            return true;
        }
    }

    private static boolean gitAvailable() {
        try {
            return new ProcessBuilder("git", "--version").redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0;
        } catch (Exception missing) {
            return false;
        }
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-C", dir.toString()));
        command.addAll(List.of(args));
        int code = new ProcessBuilder(command).inheritIO().start().waitFor();
        if (code != 0) throw new IllegalStateException("git failed: " + String.join(" ", args));
    }

    /** Builds the project with the new service source and diffs it against BASE line by line. */
    private static GateReport run(Path root, String service, RiskGate.Policy policy, RiskGate.Change... extra) throws Exception {
        write(root, SERVICE, service);
        write(root, "src/main/java/demo/OrderController.java", CONTROLLER);
        write(root, TEST_PATH, TEST);
        SoftwareGraph graph = new GraphBuilder().build("gate", new JavaStaticAnalyzer().analyzeDirectory(root));
        List<RiskGate.Change> changes = new ArrayList<>(List.of(extra));
        if (!service.equals(BASE)) changes.add(change(SERVICE, BASE, service));
        return new RiskGate().evaluate(graph, changes, AnalysisScope.FEATURE, policy);
    }

    /** Longest-common-subsequence line diff, standing in for git. */
    private static RiskGate.Change change(String path, String before, String after) {
        String[] a = before.split("\n"), b = after.split("\n");
        int[][] common = new int[a.length + 1][b.length + 1];
        for (int i = a.length - 1; i >= 0; i--)
            for (int j = b.length - 1; j >= 0; j--)
                common[i][j] = a[i].equals(b[j]) ? common[i + 1][j + 1] + 1 : Math.max(common[i + 1][j], common[i][j + 1]);
        Set<Integer> removed = new TreeSet<>(), added = new TreeSet<>();
        int i = 0, j = 0;
        while (i < a.length || j < b.length) {
            if (i < a.length && j < b.length && a[i].equals(b[j])) { i++; j++; }
            else if (j >= b.length || (i < a.length && common[i + 1][j] >= common[i][j + 1])) removed.add(++i);
            else added.add(++j);
        }
        return new RiskGate.Change(path, path, false, false, removed, added, before, after);
    }

    private static RiskGate.Policy open() {
        return new RiskGate.Policy(null, false, -1, false);
    }

    private static List<String> names(GateReport report) {
        return report.starts().stream().map(GateReport.Start::name).sorted().toList();
    }

    private static void write(Path root, String path, String source) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
        System.out.println("PASS " + message);
    }
}
