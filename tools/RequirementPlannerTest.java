import com.devsphere.ax.analyzer.JavaStaticAnalyzer;
import com.devsphere.ax.graph.GraphBuilder;
import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.model.AnalysisScope;
import com.devsphere.ax.model.RequirementPlan;
import com.devsphere.ax.requirement.RequirementPlanner;

import java.nio.file.Path;
import java.util.List;

/** JDK-only regression checks for requirement impact planning, run against sample-project. */
public class RequirementPlannerTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        Path sample = Path.of(args.length == 0 ? "sample-project" : args[0]);
        SoftwareGraph graph = new GraphBuilder().build("sample", new JavaStaticAnalyzer().analyzeDirectory(sample));
        RequirementPlanner planner = new RequirementPlanner();

        RequirementPlan order = planner.plan(graph, "주문 취소 기능을 추가하고 결제를 환불해야 한다", AnalysisScope.FEATURE);
        check(order.matchedTerms().contains("주문") && order.matchedTerms().contains("결제"), "Korean business words matched code names");
        check(order.unmatchedTerms().contains("취소") && order.unmatchedTerms().contains("환불"), "Words without existing code reported as unmatched");
        check(!order.unmatchedTerms().contains("추가"), "Request phrasing is not treated as an add operation");
        check(order.candidates().stream().anyMatch(c -> c.name().equals("OrderService")), "OrderService is a candidate");
        check(order.candidates().stream().anyMatch(c -> c.name().equals("PaymentService")), "PaymentService is a candidate");
        check(order.candidates().stream().noneMatch(c -> c.name().contains("Test")), "Test code is never a change candidate");
        check(order.candidates().stream().anyMatch(RequirementPlan.Candidate::seed), "At least one traversal seed selected");
        check(order.apis().contains("POST /orders"), "Related API listed");
        check(order.dataTargets().contains("orders"), "Related table listed");

        List<String> layers = order.tasks().stream().map(RequirementPlan.Task::layer).toList();
        check(layers.get(0).equals("DESIGN"), "Unmatched words produce a design task first");
        check(layers.get(layers.size() - 1).equals("TEST"), "Verification task comes last");
        check(layers.indexOf("DATA") < layers.indexOf("LOGIC") && layers.indexOf("LOGIC") < layers.indexOf("API"),
                "Tasks are ordered data, logic, API");
        for (int i = 0; i < order.tasks().size(); i++) {
            check(order.tasks().get(i).order() == i + 1, "Task " + (i + 1) + " has a sequential order number");
        }
        check(order.tasks().stream().flatMap(t -> t.targets().stream()).allMatch(t -> graph.node(t.nodeId()).isPresent()),
                "Every task target exists in the analysed graph");

        check(!order.testPriorities().isEmpty(), "Regression tests prioritised");
        check(order.testPriorities().get(0).rank() == 1, "Priority ranks start at 1");
        check(order.testPriorities().stream().allMatch(t -> t.score() >= 0 && t.score() <= 100), "Priority score within 0-100");
        for (int i = 1; i < order.testPriorities().size(); i++) {
            check(order.testPriorities().get(i - 1).score() >= order.testPriorities().get(i).score(), "Priorities sorted by score");
        }
        check(order.testGaps().contains("OrderController"), "Matched class without a test reported as a gap");
        check(order.maxRiskScore() > 0 && order.maxRiskScore() <= 100, "Risk index reported for the plan");
        check(order.equals(planner.plan(graph, "주문 취소 기능을 추가하고 결제를 환불해야 한다", AnalysisScope.FEATURE)),
                "Same input gives the same plan");

        RequirementPlan coupon = planner.plan(graph, "쿠폰 생성 기능", AnalysisScope.FEATURE);
        check(coupon.candidates().isEmpty() && coupon.tasks().isEmpty(), "A verb alone does not select unrelated code");
        check(coupon.unmatchedTerms().contains("쿠폰") && coupon.riskLevel().equals("NONE"), "No-match plan stays honest");

        RequirementPlan english = planner.plan(graph, "Add retry to PaymentService", AnalysisScope.LOCAL);
        check(english.candidates().get(0).name().equals("PaymentService"), "Explicit class name ranks first");
        check(english.scope().equals("LOCAL"), "Requested scope preserved");

        RequirementPlan lower = planner.plan(graph, "order", AnalysisScope.LOCAL);
        check(lower.candidates().stream().allMatch(c -> c.score() < 10), "A plain lower-case word is not an explicit code mention");

        RequirementPlan method = planner.plan(graph, "createOrder 에 검증 추가", AnalysisScope.LOCAL);
        check(method.candidates().get(0).name().endsWith("createOrder()"), "Explicit method name ranks first");

        check(coupon.notes().stream().anyMatch(n -> n.startsWith("한글은 등록된 업무 용어만")), "Korean dictionary limit disclosed");
        check(english.notes().stream().noneMatch(n -> n.startsWith("한글은")), "Dictionary note omitted for English input");

        RequirementPlan nothing = planner.plan(graph, "!!!", null);
        check(nothing.candidates().isEmpty() && !nothing.notes().isEmpty(), "Input without words gives guidance");

        check(rejects(planner, graph, null), "Null requirement rejected");
        check(rejects(planner, graph, "   "), "Blank requirement rejected");
        check(rejects(planner, graph, "주".repeat(RequirementPlanner.MAX_REQUIREMENT_CHARS + 1)), "Oversized requirement rejected");

        System.out.println("ALL REQUIREMENT PLANNER TESTS PASSED: " + passed);
    }

    private static boolean rejects(RequirementPlanner planner, SoftwareGraph graph, String text) {
        try {
            planner.plan(graph, text, AnalysisScope.FEATURE);
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError("FAILED: " + label);
        passed++;
        System.out.println("PASS  " + label);
    }
}
