package com.devsphere.ax.gate;

import java.util.List;

/** Markdown for a pull request comment or a CI job summary. Code names are always inside code spans. */
public final class GateMarkdown {
    private static final int MAX_ROWS = 30;

    private GateMarkdown() {}

    public static String render(GateReport report) {
        StringBuilder out = new StringBuilder();
        out.append("## DevSphere AX 변경 위험 점검: ").append(report.passed() ? "통과" : "기준 위반").append("\n\n");
        if (report.policy().isEmpty()) out.append("정책: 설정 없음 (결과만 알립니다)\n\n");
        else out.append("정책: ").append(String.join(" / ", report.policy())).append("\n\n");
        for (String violation : report.violations()) out.append("- **위반**: ").append(text(violation)).append('\n');
        if (!report.violations().isEmpty()) out.append('\n');

        out.append("| 항목 | 값 |\n|---|---|\n");
        out.append("| 변경 시작점 | ").append(report.starts().size()).append(" |\n");
        out.append("| 영향 후보 API | ").append(report.apis().size()).append(" |\n");
        out.append("| 영향 후보 테이블 | ").append(report.tables().size()).append(" |\n");
        out.append("| 실행 후보 테스트 | ").append(report.tests().size()).append(" |\n");
        out.append("| 최고 위험지수(CRI) | ").append(report.starts().isEmpty() ? "-" : report.maxRiskScore() + " " + report.maxRiskLevel())
                .append(" |\n\n");

        if (!report.starts().isEmpty()) {
            out.append("### 변경 시작점\n\n| 대상 | 이유 | CRI | API | 영향 후보 |\n|---|---|---|---:|---:|\n");
            report.starts().stream().limit(MAX_ROWS).forEach(s -> out.append("| ").append(code(s.name())).append(" | ")
                    .append(s.reason()).append(" | ").append(s.riskScore()).append(' ').append(s.riskLevel()).append(" | ")
                    .append(s.apiCount()).append(" | ").append(s.impactCount()).append(" |\n"));
            more(out, report.starts().size());
            out.append('\n');
        }
        list(out, "영향 후보 API", report.apis());
        list(out, "영향 후보 테이블", report.tables());
        list(out, "테스트가 참조하지 않는 변경 클래스", report.untestedClasses());

        if (!report.tests().isEmpty()) {
            out.append("### 먼저 실행할 테스트 후보\n\n");
            report.tests().stream().limit(MAX_ROWS).forEach(t -> out.append("- ").append(code(t.name()))
                    .append(t.changed() ? " (이번에 변경됨)" : "").append('\n'));
            more(out, report.tests().size());
            List<String> names = report.tests().stream().map(GateReport.TestRef::fqcn)
                    .filter(n -> n.matches("[\\p{L}\\p{N}_$.]+")).limit(MAX_ROWS).toList();
            if (!names.isEmpty()) {
                out.append("\nGradle에서 먼저 돌려보기:\n\n```\n./gradlew test");
                names.forEach(n -> out.append(" --tests '").append(n).append('\''));
                out.append("\n```\n\n후보만 먼저 실행하는 명령입니다. 병합 전에는 전체 테스트를 실행하세요.\n");
            }
            out.append('\n');
        }
        if (!report.incomplete().isEmpty()) {
            out.append("### 분석하지 못했거나 근사한 부분\n\n");
            report.incomplete().forEach(item -> out.append("- ").append(text(item)).append('\n'));
            out.append('\n');
        }
        if (!report.files().isEmpty()) {
            out.append("<details><summary>변경 파일 ").append(report.files().size()).append("개</summary>\n\n| 파일 | 상태 | 설명 |\n|---|---|---|\n");
            report.files().forEach(f -> out.append("| ").append(code(f.path())).append(" | ").append(status(f.status()))
                    .append(" | ").append(text(f.note())).append(" |\n"));
            out.append("\n</details>\n\n");
        }
        out.append("정적 분석에 근거한 검토 후보입니다. CRI는 장애 확률이 아니며, 작은 프로젝트에서는 높게 몰릴 수 있습니다.\n");
        return out.toString();
    }

    private static void list(StringBuilder out, String title, List<String> values) {
        if (values.isEmpty()) return;
        out.append("### ").append(title).append("\n\n");
        values.stream().limit(MAX_ROWS).forEach(v -> out.append("- ").append(code(v)).append('\n'));
        more(out, values.size());
        out.append('\n');
    }

    private static void more(StringBuilder out, int size) {
        if (size > MAX_ROWS) out.append("\n그 외 ").append(size - MAX_ROWS).append("개\n");
    }

    private static String status(String status) {
        return switch (status) {
            case "ANALYZED" -> "분석함";
            case "TEST" -> "테스트";
            case "COSMETIC" -> "영향 없음";
            case "NOT_JAVA" -> "대상 아님";
            default -> "분석 불완전";
        };
    }

    /** A code span keeps names from being read as HTML, links or mentions. */
    private static String code(String value) {
        return "`" + value.replaceAll("[\\r\\n]+", " ").replace("`", "'").replace("|", "\\|") + "`";
    }

    private static String text(String value) {
        return value.replaceAll("[\\r\\n]+", " ").replaceAll("([\\\\`*_<>\\[\\]|@#])", "\\\\$1");
    }
}
