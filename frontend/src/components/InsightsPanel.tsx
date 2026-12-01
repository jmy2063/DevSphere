import {useEffect,useState,type Ref} from 'react';
import {Download} from 'lucide-react';
import {projectInsights,type ProjectInsights} from '../lib/api';
import {buildInsightMarkdown} from '../lib/insight-report';

type Tab='methods'|'apis'|'structure'|'tests';

/** Diagnosis of the uploaded project, available before any change is chosen. */
export default function InsightsPanel({projectId,disabled,onAnalyze,onInspect,sectionRef}:{
  projectId:string;disabled:boolean;onAnalyze:(id:string)=>void;onInspect:(id:string)=>void;sectionRef?:Ref<HTMLElement>}){
  const [data,setData]=useState<ProjectInsights|null>(null);
  const [error,setError]=useState('');
  const [attempt,setAttempt]=useState(0);
  const [tab,setTab]=useState<Tab>('methods');

  useEffect(()=>{
    let active=true;
    setData(null);setError('');
    projectInsights(projectId).then(value=>{if(active)setData(value)})
      .catch(e=>{if(active)setError(e instanceof Error?e.message:'알 수 없는 오류가 발생했습니다.')});
    return ()=>{active=false};
  },[projectId,attempt]);

  function save(){
    if(!data)return;
    const url=URL.createObjectURL(new Blob([buildInsightMarkdown(data,projectId)],{type:'text/markdown;charset=utf-8'}));
    const a=document.createElement('a');a.href=url;a.download=`DevSphere_AX_${projectId}_diagnosis.md`;a.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  }

  const unlinked=data?data.testTargetClasses-data.testLinkedClasses:0;
  const tabs:[Tab,string][]=[['methods','핵심 메서드'],['apis','API 데이터 흐름'],['structure','구조 점검'],['tests','테스트 연결']];
  return <section id="project-insights" ref={sectionRef} tabIndex={-1} className="ins-panel" aria-label="프로젝트 진단">
    <div className="ins-head">
      <div><h2>프로젝트 진단</h2><p>변경을 고르기 전에, 이 코드에서 먼저 볼 곳입니다. 코드에서 확인한 관계만 규칙으로 점검합니다.</p></div>
      {data&&<button type="button" className="review-button" onClick={save}><Download size={14}/> 진단 보고서 저장 (Markdown)</button>}
    </div>
    {!data&&!error&&<p className="ins-state" role="status">프로젝트를 진단하고 있습니다…</p>}
    {error&&<div className="ins-state" role="alert"><span>진단 결과를 불러오지 못했습니다. {error}</span><button type="button" className="review-button" onClick={()=>setAttempt(attempt+1)}>진단 다시 시도</button></div>}
    {data&&<>
      <div className="ins-tiles">
        <div><b>{data.apiCount}</b><span>REST API</span></div>
        <div><b>{data.tableCount}</b><span>DB 테이블</span></div>
        <div className={unlinked?'warn':'ok'}><b>{data.testLinkedClasses}/{data.testTargetClasses}</b><span>테스트가 참조하는 클래스</span></div>
        <div className={data.cycles.some(c=>!c.entityOnly)?'bad':'ok'}><b>{data.cycleCount}</b><span>순환 의존</span></div>
        <div className={data.layerIssueCount?'warn':'ok'}><b>{data.layerIssueCount}</b><span>계층 점검 항목</span></div>
      </div>
      <h3>우선 확인할 일</h3>
      {data.actions.length?<ul className="ins-actions">{data.actions.map(action=><li key={action.title}>
        <em className={action.severity==='HIGH'?'high':'check'}>{action.severity==='HIGH'?'권장':'확인'}</em>
        <div><b>{action.title}</b><small>{action.detail}</small></div>
        <button type="button" className="review-button" onClick={()=>onInspect(action.nodeId)}>그래프에서 보기</button>
      </li>)}</ul>:<p className="ins-empty">규칙 점검에서 우선 조치 항목이 없습니다.</p>}
      <div className="ins-tabs" role="group" aria-label="진단 항목">{tabs.map(([key,label])=>
        <button type="button" key={key} aria-pressed={tab===key} onClick={()=>setTab(key)}>{label}</button>)}</div>
      {tab==='methods'&&(data.hotspots.length?<div className="ins-scroll"><table>
        <thead><tr><th>메서드</th><th>도달 API</th><th>호출 메서드</th><th>테스트 참조</th><th>작업</th></tr></thead>
        <tbody>{data.hotspots.map(h=><tr key={h.nodeId}>
          <td><button type="button" className="ins-link" onClick={()=>onInspect(h.nodeId)}>{h.name}</button><small>{h.sourcePath}:{h.line}</small></td>
          <td>{h.apiReach}</td><td>{h.callerReach}</td>
          <td>{h.ownerHasTest?'있음':<span className="ins-missing">없음</span>}</td>
          <td><button type="button" className="review-button" disabled={disabled} onClick={()=>onAnalyze(h.nodeId)}>이 메서드 분석</button></td>
        </tr>)}</tbody></table></div>:<p className="ins-empty">호출 관계로 순위를 매길 메서드가 없습니다.</p>)}
      {tab==='apis'&&(data.apiFlows.length?<div className="ins-scroll"><table>
        <thead><tr><th>API</th><th>처리 메서드</th><th>거치는 Service · Repository</th><th>테이블</th></tr></thead>
        <tbody>{data.apiFlows.map(f=><tr key={f.apiId}>
          <td><button type="button" className="ins-link" onClick={()=>onInspect(f.apiId)}>{f.name}</button></td>
          <td>{f.handler||'-'}</td>
          <td>{[...f.services,...f.repositories].join(', ')||'-'}</td>
          <td>{f.tables.length?f.tables.join(', '):<span className="ins-muted">호출 경로에서 확인되지 않음</span>}</td>
        </tr>)}</tbody></table></div>:<p className="ins-empty">확인된 REST API가 없습니다.</p>)}
      {tab==='structure'&&<div className="ins-columns">
        <div><h4>순환 의존 {data.cycleCount}건</h4>{data.cycles.length?<ul>{data.cycles.map(c=><li key={c.members[0].nodeId}>
          <button type="button" className="ins-link" onClick={()=>onInspect(c.members[0].nodeId)}>{c.examplePath.join(' → ')}</button>
          <small>{c.size}개 클래스{c.entityOnly?' · Entity 연관관계(JPA 양방향은 의도한 경우가 많음)':''}</small></li>)}</ul>:<p className="ins-empty">순환 의존이 없습니다.</p>}</div>
        <div><h4>계층 점검 {data.layerIssueCount}건</h4>{data.layerIssues.length?<ul>{data.layerIssues.map(i=><li key={i.from.nodeId+i.to.nodeId}>
          <button type="button" className="ins-link" onClick={()=>onInspect(i.from.nodeId)}>{i.from.name} → {i.to.name}</button>
          <small>{i.severity==='HIGH'?'수정 권장':'확인'} · {i.rule}</small></li>)}</ul>:<p className="ins-empty">계층 규칙에 걸린 의존이 없습니다.</p>}</div>
        <div><h4>많이 의존받는 클래스</h4>{data.hubs.length?<ul>{data.hubs.map(h=><li key={h.type.nodeId}>
          <button type="button" className="ins-link" onClick={()=>onInspect(h.type.nodeId)}>{h.type.name}</button>
          <small>{h.dependents}개 클래스가 의존 · {h.dependencies}개에 의존</small></li>)}</ul>:<p className="ins-empty">두 곳 이상에서 의존하는 클래스가 없습니다.</p>}</div>
      </div>}
      {tab==='tests'&&<div><p className="ins-muted">테스트 코드가 참조하지 않는 클래스 {unlinked}개 (Entity 제외){unlinked>data.unlinkedClasses.length?` · ${data.unlinkedClasses.length}개 표시`:''}</p>
        <ul className="ins-chips">{data.unlinkedClasses.map(c=><li key={c.nodeId}><button type="button" className="review-button" onClick={()=>onInspect(c.nodeId)}>{c.name}</button></li>)}</ul></div>}
      <ul className="ins-notes">{data.notes.map(note=><li key={note}>{note}</li>)}</ul>
    </>}
  </section>
}
