import {useState} from 'react';
import {Download,Search} from 'lucide-react';
import {requirementPlan,type AnalysisScope,type RequirementPlan} from '../lib/api';
import {buildRequirementMarkdown} from '../lib/requirement-report';

/** Explores the impact of a requirement before any commit exists. */
export default function RequirementPanel({projectId,scope,disabled,onInspect}:{projectId:string;scope:AnalysisScope;disabled:boolean;onInspect:(id:string)=>void}){
  const [text,setText]=useState('');
  const [plan,setPlan]=useState<RequirementPlan|null>(null);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');

  async function run(){
    if(busy||disabled||!text.trim())return;
    setBusy(true);setError('');setPlan(null);
    try{setPlan(await requirementPlan(projectId,text,scope))}
    catch(e){setError(e instanceof Error?e.message:'알 수 없는 오류가 발생했습니다.')}
    finally{setBusy(false)}
  }
  function save(){
    if(!plan)return;
    const url=URL.createObjectURL(new Blob([buildRequirementMarkdown(plan,projectId)],{type:'text/markdown;charset=utf-8'}));
    const a=document.createElement('a');a.href=url;a.download=`DevSphere_AX_${projectId}_change_plan.md`;a.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  }

  return <section id="requirement-explorer" className="req-panel" aria-label="요구사항 영향 탐색">
    <h2>요구사항 영향 탐색</h2>
    <p className="req-help">아직 코드를 고치기 전이라면, 새 요구사항을 적어 관련 코드·API·데이터·테스트 후보와 작업 순서를 확인하세요. 단어와 코드 이름의 일치, 그래프 관계로만 찾습니다.</p>
    <label className="req-label" htmlFor="requirement-text">요구사항 설명</label>
    <textarea id="requirement-text" rows={3} maxLength={2000} value={text} disabled={busy||disabled} placeholder="예: 주문 취소 기능을 추가하고 결제를 환불해야 한다" onChange={e=>{setText(e.target.value);setPlan(null);setError('')}}/>
    <div className="req-actions">
      <button type="button" className="req-run" disabled={busy||disabled||!text.trim()} onClick={()=>void run()}><Search size={15}/>{busy?'탐색 중…':'요구사항 분석'}</button>
      <span>분석 범위 {scope}</span>
      {plan&&<button type="button" className="review-button" onClick={save}><Download size={14}/> 변경안 저장 (Markdown)</button>}
    </div>
    {error&&<p className="req-error" role="alert">{error}</p>}
    {plan&&<div className="req-result">
      <div className="req-summary">
        <div><b>{plan.riskLevel==='NONE'?'—':plan.maxRiskScore}</b><span>CRI {plan.riskLevel==='NONE'?'산출 안 됨':plan.riskLevel}</span></div>
        <div><b>{plan.candidates.length}</b><span>일치 후보</span></div>
        <div><b>{plan.apis.length}</b><span>관련 API</span></div>
        <div><b>{plan.dataTargets.length}</b><span>관련 데이터</span></div>
        <div><b>{plan.testPriorities.length}</b><span>테스트 후보</span></div>
      </div>
      <p className="req-terms">일치한 단어: <b>{plan.matchedTerms.join(', ')||'없음'}</b>{plan.unmatchedTerms.length>0&&<> · 일치하지 않은 단어: <b>{plan.unmatchedTerms.join(', ')}</b></>}</p>
      {plan.apis.length>0&&<p className="req-terms">API: {plan.apis.join(' · ')}</p>}
      {plan.dataTargets.length>0&&<p className="req-terms">데이터: {plan.dataTargets.join(' · ')}</p>}
      {plan.tasks.length>0&&<><h3>작업 순서</h3><ol className="req-tasks">{plan.tasks.map(task=><li key={task.order}>
        <b>{task.order}. {task.title}</b>
        {task.layer!=='TEST'&&task.targets.length>0&&<ul className="req-targets">{task.targets.map(t=><li key={t.nodeId}><button type="button" onClick={()=>onInspect(t.nodeId)}>{t.name}</button><small>{t.reason} · {t.sourcePath}:{t.line}</small></li>)}</ul>}
        {task.layer!=='TEST'&&task.omittedTargets>0&&<small>그 외 {task.omittedTargets}개 대상 생략</small>}
        <ul className="req-checks">{task.checks.map(check=><li key={check}>{check}</li>)}</ul>
      </li>)}</ol></>}
      {plan.testPriorities.length>0&&<><h3>회귀 테스트 우선순위</h3><ol className="req-tests">{plan.testPriorities.map(t=><li key={t.nodeId}><span className="req-rank">{t.rank}</span><button type="button" onClick={()=>onInspect(t.nodeId)}>{t.name}</button><em>{t.score}</em><small>{t.reason}</small></li>)}</ol></>}
      {plan.testGaps.length>0&&<p className="req-gap">테스트가 연결되지 않은 대상: {plan.testGaps.join(', ')}</p>}
      <ul className="req-notes">{plan.notes.map(note=><li key={note}>{note}</li>)}</ul>
    </div>}
  </section>
}
