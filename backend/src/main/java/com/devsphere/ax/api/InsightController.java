package com.devsphere.ax.api;

import com.devsphere.ax.insight.ProjectInsightAnalyzer;
import com.devsphere.ax.model.ProjectInsights;
import com.devsphere.ax.service.AnalysisService;
import org.springframework.web.bind.annotation.*;

/** Whole-project diagnosis shown right after upload. */
@RestController
@RequestMapping("/api/analysis")
public class InsightController {
    private final AnalysisService analysis;
    private final ProjectInsightAnalyzer analyzer = new ProjectInsightAnalyzer();

    public InsightController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    @GetMapping("/{projectId}/insights")
    public ProjectInsights insights(@PathVariable String projectId) {
        return analyzer.analyze(analysis.graph(projectId));
    }
}
