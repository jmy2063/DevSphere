import type {RequirementPlan} from './api';

/** Markdown change plan that can be pasted into an issue or pull request. */
export function buildRequirementMarkdown(plan:RequirementPlan,projectId:string):string{
  // Requirement text and code names are data: keep them on one line and unable to open HTML or links.
  const clean=(value:string)=>value.replace(/[\r\n]+/g,' ').replace(/[\\`*_<>[\]|]/g,'\\$&');
  const list=(values:string[])=>values.length?values.map(clean).join(', '):'없음';
  const lines=[
    `# 변경안 · ${clean(projectId)}`,'',
    `- 요구사항: ${clean(plan.requirement)}`,
    `- 분석 범위: ${plan.scope}`,
    `- 상대 위험지수(CRI): ${plan.riskLevel==='NONE'?'산출 안 됨':`${plan.maxRiskScore}/100 ${plan.riskLevel}`}`,
    `- 일치한 단어: ${list(plan.matchedTerms)}`,
    `- 일치하지 않은 단어: ${list(plan.unmatchedTerms)}`,
    `- 관련 API: ${list(plan.apis)}`,
    `- 관련 데이터: ${list(plan.dataTargets)}`,'',
    '## 작업 순서'
  ];
  if(!plan.tasks.length)lines.push('','일치하는 기존 코드가 없어 작업 목록을 만들지 않았습니다.');
  for(const task of plan.tasks){
    lines.push('',`### ${task.order}. ${clean(task.title)}`);
    for(const target of task.targets)lines.push(`- 대상: ${clean(target.name)} (${clean(target.sourcePath)}:${target.line}) · ${clean(target.reason)}`);
    if(task.omittedTargets>0)lines.push(`- 그 외 ${task.omittedTargets}개 대상 생략`);
    for(const check of task.checks)lines.push(`- [ ] ${clean(check)}`);
  }
  lines.push('','## 회귀 테스트 우선순위','');
  if(!plan.testPriorities.length)lines.push('연결된 테스트 후보가 없습니다.');
  for(const test of plan.testPriorities)lines.push(`${test.rank}. ${clean(test.name)} · 우선순위 점수 ${test.score} · ${clean(test.reason)}`);
  lines.push('',`테스트가 연결되지 않은 대상: ${list(plan.testGaps)}`,'','## 주의');
  for(const note of plan.notes)lines.push(`- ${clean(note)}`);
  return lines.join('\n')+'\n';
}
