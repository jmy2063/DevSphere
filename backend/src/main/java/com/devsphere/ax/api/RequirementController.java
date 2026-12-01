package com.devsphere.ax.api;

import com.devsphere.ax.model.AnalysisScope;
import com.devsphere.ax.model.RequirementPlan;
import com.devsphere.ax.requirement.RequirementPlanner;
import com.devsphere.ax.service.AnalysisService;
import org.springframework.web.bind.annotation.*;

/** Impact exploration for a requirement that has not been implemented yet. */
@RestController
@RequestMapping("/api/analysis")
public class RequirementController {
    private final AnalysisService analysis;
    private final RequirementPlanner planner = new RequirementPlanner();

    public RequirementController(AnalysisService analysis) {
        this.analysis = analysis;
    }

    @PostMapping("/{projectId}/requirement-plan")
    public RequirementPlan requirementPlan(@PathVariable String projectId, @RequestBody RequirementRequest request) {
        return planner.plan(analysis.graph(projectId), request.requirement(), AnalysisScope.from(request.scope()));
    }

    public record RequirementRequest(String requirement, String scope) {}
}
