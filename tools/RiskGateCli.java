import com.devsphere.ax.analyzer.JavaStaticAnalyzer;
import com.devsphere.ax.gate.GateMarkdown;
import com.devsphere.ax.gate.GateReport;
import com.devsphere.ax.gate.RiskGate;
import com.devsphere.ax.graph.GraphBuilder;
import com.devsphere.ax.graph.SoftwareGraph;
import com.devsphere.ax.model.AnalysisScope;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Command line change gate for a Git checkout. Needs only a JDK and git.
 * Exit code: 0 policy satisfied, 1 policy violated, 2 the check could not run.
 */
public class RiskGateCli {
    private static final Pattern HUNK = Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@");
    private static final String USAGE = """
            사용법: RiskGateCli --base <ref> [--project <dir>] [--scope LOCAL|FEATURE|SYSTEM] [--out <file>]
                               [--fail-on LOW|MEDIUM|HIGH|CRITICAL] [--require-tests] [--max-apis <n>] [--strict]""";

    public static void main(String[] args) {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        PrintStream err = new PrintStream(System.err, true, StandardCharsets.UTF_8);
        try {
            System.exit(run(args, out));
        } catch (IllegalArgumentException ex) {
            err.println("ERROR: " + ex.getMessage());
            err.println(USAGE);
            System.exit(2);
        } catch (Exception ex) {
            err.println("ERROR: " + ex.getMessage());
            System.exit(2);
        }
    }

    static int run(String[] args, PrintStream out) throws Exception {
        String base = null, failOn = null, outFile = null;
        Path project = Path.of(".");
        AnalysisScope scope = AnalysisScope.FEATURE;
        boolean requireTests = false, strict = false;
        int maxApis = -1;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--base" -> base = value(args, ++i);
                case "--project" -> project = Path.of(value(args, ++i));
                case "--scope" -> scope = AnalysisScope.valueOf(value(args, ++i).toUpperCase(Locale.ROOT));
                case "--out" -> outFile = value(args, ++i);
                case "--fail-on" -> failOn = value(args, ++i).toUpperCase(Locale.ROOT);
                case "--require-tests" -> requireTests = true;
                case "--max-apis" -> maxApis = Integer.parseInt(value(args, ++i));
                case "--strict" -> strict = true;
                default -> throw new IllegalArgumentException("알 수 없는 옵션: " + args[i]);
            }
        }
        if (base == null) throw new IllegalArgumentException("--base 가 필요합니다.");
        if (base.startsWith("-")) throw new IllegalArgumentException("잘못된 기준 ref: " + base);
        if (!Files.isDirectory(project)) throw new IllegalArgumentException("프로젝트 폴더가 없습니다: " + project);
        RiskGate.Policy policy = new RiskGate.Policy("NEVER".equals(failOn) ? null : failOn, requireTests, maxApis, strict);

        // Compare the merge base with the working tree, so line numbers match the files that are analysed.
        String from = git(project, "merge-base", base, "HEAD").trim();
        List<RiskGate.Change> changes = changes(project, from);
        SoftwareGraph graph = new GraphBuilder().build("gate", new JavaStaticAnalyzer().analyzeDirectory(project));
        GateReport report = new RiskGate().evaluate(graph, changes, scope, policy);

        String markdown = GateMarkdown.render(report);
        if (outFile != null) {
            Path target = Path.of(outFile).toAbsolutePath();
            Files.createDirectories(target.getParent());
            Files.writeString(target, markdown, StandardCharsets.UTF_8);
        }
        out.println(markdown);
        return report.passed() ? 0 : 1;
    }

    private static String value(String[] args, int index) {
        if (index >= args.length) throw new IllegalArgumentException(args[index - 1] + " 값이 필요합니다.");
        return args[index];
    }

    private static List<RiskGate.Change> changes(Path project, String from) throws Exception {
        List<RiskGate.Change> result = new ArrayList<>();
        String[] fields = git(project, "diff", "--name-status", "-z", "--relative", "-M", from, "--").split("\0");
        for (int i = 0; i + 1 < fields.length; ) {
            String status = fields[i++];
            boolean twoPaths = status.startsWith("R") || status.startsWith("C");
            String oldPath = fields[i++];
            String path = twoPaths ? fields[i++] : oldPath;
            result.add(change(project, from, status.charAt(0), oldPath, path));
        }
        // New files that were never added to the index do not appear in a diff.
        for (String path : git(project, "ls-files", "--others", "--exclude-standard", "-z").split("\0")) {
            if (JavaStaticAnalyzer.isIncludedSourcePath(path)) {
                result.add(new RiskGate.Change(path, path, true, false, Set.of(), allLines(project, path), "", read(project, path)));
            }
        }
        return result;
    }

    private static RiskGate.Change change(Path project, String from, char status, String oldPath, String path) throws Exception {
        boolean added = status == 'A' || status == 'C';
        boolean deleted = status == 'D';
        if (!JavaStaticAnalyzer.isIncludedSourcePath(path) && !JavaStaticAnalyzer.isIncludedSourcePath(oldPath)) {
            return new RiskGate.Change(oldPath, path, added, deleted, Set.of(), Set.of(), "", "");
        }
        Set<Integer> oldLines = new TreeSet<>(), newLines = new TreeSet<>();
        List<String> command = new ArrayList<>(List.of("diff", "-U0", "--relative", "-M", "--no-color", "--no-ext-diff",
                "--no-textconv", from, "--", oldPath));
        if (!oldPath.equals(path)) command.add(path);
        for (String line : git(project, command.toArray(String[]::new)).split("\n")) {
            Matcher hunk = HUNK.matcher(line);
            if (!hunk.find()) continue;
            addRange(oldLines, hunk.group(1), hunk.group(2));
            addRange(newLines, hunk.group(3), hunk.group(4));
        }
        String before = added ? "" : git(project, "show", from + ":./" + oldPath);
        String now = deleted ? "" : read(project, path);
        return new RiskGate.Change(oldPath, path, added, deleted, oldLines, newLines, before, now);
    }

    private static void addRange(Set<Integer> lines, String start, String count) {
        int first = Integer.parseInt(start);
        int length = count == null ? 1 : Integer.parseInt(count);
        for (int i = 0; i < length; i++) lines.add(first + i);
    }

    private static String read(Path project, String path) throws IOException {
        return new String(Files.readAllBytes(project.resolve(path)), StandardCharsets.UTF_8);
    }

    private static Set<Integer> allLines(Path project, String path) throws IOException {
        Set<Integer> lines = new TreeSet<>();
        int count = (int) read(project, path).lines().count();
        for (int i = 1; i <= count; i++) lines.add(i);
        return lines;
    }

    private static String git(Path project, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-C", project.toString(), "-c", "core.quotepath=false"));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.PIPE).start();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        Thread drain = new Thread(() -> {
            try { process.getErrorStream().transferTo(errors); } catch (IOException ignored) { }
        });
        drain.start();
        byte[] output = process.getInputStream().readAllBytes();
        int exit = process.waitFor();
        drain.join();
        if (exit != 0) throw new IOException("git " + args[0] + " 실패: " + errors.toString(StandardCharsets.UTF_8).trim());
        return new String(output, StandardCharsets.UTF_8);
    }
}
