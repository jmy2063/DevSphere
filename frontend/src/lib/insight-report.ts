import type {ProjectInsights} from './api';

/** Markdown diagnosis that can be shared with a team or attached to an issue. */
export function buildInsightMarkdown(value:ProjectInsights,projectId:string):string{
  // Code names are data: keep them on one line and unable to open HTML, links or extra table cells.
  const clean=(text:string)=>text.replace(/[\r\n]+/g,' ').replace(/[\\`*_<>[\]|]/g,'\\$&');
  const cyclesShown=value.cycles.length<value.cycleCount?` (아래는 ${value.cycles.length}건만 표시)`:'';
  const issuesShown=value.layerIssues.length<value.layerIssueCount?` (아래는 ${value.layerIssues.length}건만 표시)`:'';
  const unlinked=value.testTargetClasses-value.testLinkedClasses;
  const lines=[
    `# 프로젝트 진단 · ${clean(projectId)}`,'',
    `- 운영 클래스 ${value.productionClasses}개, 메서드 ${value.methods}개, API ${value.apiCount}개, 테이블 ${value.tableCount}개, 테스트 클래스 ${value.testClasses}개`,
    `- 테스트가 참조하는 클래스: ${value.testLinkedClasses}/${value.testTargetClasses} (실행 커버리지 아님)`,
    `- 순환 의존 ${value.cycleCount}건, 계층 점검 ${value.layerIssueCount}건`,'',
    '## 우선 조치'
  ];
  if(!value.actions.length)lines.push('','규칙 점검에서 우선 조치 항목이 없습니다.');
  else lines.push('',...value.actions.map(a=>`- [ ] ${clean(a.title)}: ${clean(a.detail)}`));
  lines.push('','## 핵심 메서드','');
  if(!value.hotspots.length)lines.push('호출 관계로 순위를 매길 메서드가 없습니다.');
  else lines.push('| 메서드 | 도달 API | 호출 메서드 | 테스트 참조 |','|---|---:|---:|---|',
    ...value.hotspots.map(h=>`| ${clean(h.name)} | ${h.apiReach} | ${h.callerReach} | ${h.ownerHasTest?'있음':'없음'} |`));
  lines.push('','## API 데이터 흐름','');
  if(!value.apiFlows.length)lines.push('확인된 API가 없습니다.');
  else lines.push('| API | 처리 메서드 | 테이블 |','|---|---|---|',
    ...value.apiFlows.map(f=>`| ${clean(f.name)} | ${clean(f.handler)||'-'} | ${f.tables.map(clean).join(', ')||'호출 경로에서 확인되지 않음'} |`));
  lines.push('','## 구조 점검','',`순환 의존 ${value.cycleCount}건${cyclesShown}`);
  lines.push(...value.cycles.map(c=>`- ${c.examplePath.map(clean).join(' → ')}${c.entityOnly?' (Entity 연관관계, 참고)':''}`));
  lines.push('',`계층 점검 ${value.layerIssueCount}건${issuesShown}`);
  lines.push(...value.layerIssues.map(i=>`- ${i.severity==='HIGH'?'수정 권장':'확인'}: ${clean(i.from.name)} → ${clean(i.to.name)} (${clean(i.rule)})`));
  lines.push('',`## 테스트가 참조하지 않는 클래스 ${unlinked}개`,'');
  lines.push(...value.unlinkedClasses.map(c=>`- ${clean(c.name)} — ${clean(c.sourcePath)}:${c.line}`));
  if(unlinked>value.unlinkedClasses.length)lines.push(`- 그 외 ${unlinked-value.unlinkedClasses.length}개`);
  lines.push('','## 해석 주의','',...value.notes.map(n=>`- ${clean(n)}`),'');
  return lines.join('\n');
}
