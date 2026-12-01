import {useEffect,useMemo,useState} from 'react';
import type {Impact} from '../lib/api';
import {buildWave} from '../lib/impact-wave';

const COLORS:Record<string,string>={CHANGED:'#ffffff',CONTROLLER:'#3b82f6',SERVICE:'#14b8a6',REPOSITORY:'#8b5cf6',ENTITY:'#0ea5e9',API:'#f59e0b',TEST:'#22c55e',METHOD:'#64748b',TABLE:'#ef4444',CLASS:'#94a3b8'};
const STEP_MS=900;

/** Replays how the change spreads, one traversal depth at a time. */
export default function ImpactWave({result,onInspect}:{result:Impact;onInspect:(id:string)=>void}){
  const wave=useMemo(()=>buildWave(result),[result]);
  const [step,setStep]=useState(wave.maxDepth);
  const [playing,setPlaying]=useState(false);
  // A new result can arrive one render before the step is reset.
  const shown=Math.min(step,wave.maxDepth);

  useEffect(()=>{setStep(wave.maxDepth);setPlaying(false)},[wave]);
  useEffect(()=>{
    if(!playing)return;
    if(step>=wave.maxDepth){setPlaying(false);return}
    const timer=window.setTimeout(()=>setStep(step+1),STEP_MS);
    return ()=>window.clearTimeout(timer);
  },[playing,step,wave]);

  if(!wave.total)return null;
  const position=new Map(wave.nodes.map(node=>[node.id,node]));
  const columnWidth=wave.width/(wave.maxDepth+1);
  const labelLength=Math.max(14,Math.floor(columnWidth/7.2));
  const shorten=(value:string)=>value.length>labelLength?value.slice(0,labelLength-1)+'…':value;
  return <section className="wave-panel" aria-label="영향 전파 재생">
    <div className="wave-head">
      <div><h2>영향 전파 재생</h2><p>{result.changedNodeName}에서 시작해 단계마다 새로 닿는 후보를 보여줍니다.</p></div>
      <div className="wave-controls">
        <button type="button" className="req-run" onClick={()=>{if(playing){setPlaying(false);return}setStep(step>=wave.maxDepth?0:step);setPlaying(true)}}>{playing?'일시정지':'▶ 전파 재생'}</button>
        <input type="range" min={0} max={wave.maxDepth} value={shown} aria-label="전파 단계" onChange={e=>{setPlaying(false);setStep(Number(e.target.value))}}/>
        <output aria-live="polite">{shown}/{wave.maxDepth}단계 · 후보 {wave.cumulative[shown]}/{wave.total}개</output>
      </div>
    </div>
    <div className="wave-scroll"><svg viewBox={`0 0 ${wave.width} ${wave.height}`} role="group" aria-label="단계별 영향 지도">
      {Array.from({length:wave.maxDepth+1},(_,depth)=><text key={depth} x={depth*columnWidth+columnWidth/2} y={12} textAnchor="middle" className={`wave-depth ${depth<=shown?'on':''}`}>{depth===0?'변경':`${depth}단계`}</text>)}
      {wave.edges.map(edge=>{const a=position.get(edge.from)!,b=position.get(edge.to)!;
        const bend=a.x===b.x?-columnWidth*.32:0;
        return <path key={edge.from+edge.to} d={`M ${a.x} ${a.y} Q ${(a.x+b.x)/2+bend} ${(a.y+b.y)/2} ${b.x} ${b.y}`} className={`wave-edge ${edge.depth<=shown?'on':''} ${edge.depth===shown&&playing?'new':''}`}/>})}
      {wave.nodes.map(node=><g key={node.id} className={`wave-node ${node.depth<=shown?'on':''} ${node.depth===shown&&playing?'new':''}`} role="button" tabIndex={0} aria-label={`전파 지도 ${node.depth}단계: ${node.name} (${node.type})`}
        onClick={()=>onInspect(node.id)} onKeyDown={(e:{key:string;preventDefault():void})=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();onInspect(node.id)}}}>
        <title>{node.name} · {node.type}</title>
        <circle cx={node.x} cy={node.y} r={node.type==='CHANGED'?14:10} fill={COLORS[node.type]||'#64748b'}/>
        <text x={node.x} y={node.y+24} textAnchor="middle">{shorten(node.name)}</text>
      </g>)}
      {wave.hidden.map((count,depth)=>count>0?<text key={depth} x={depth*columnWidth+columnWidth/2} y={wave.height-6} textAnchor="middle" className="wave-more">+{count}개 더</text>:null)}
    </svg></div>
    <ul className="wave-legend">{[...new Set(wave.nodes.map(n=>n.type))].map(type=><li key={type}><i style={{background:COLORS[type]||'#64748b'}}/>{type==='CHANGED'?'변경 지점':type}</li>)}</ul>
    <p className="wave-note">선은 대표 근거 경로의 마지막 연결이며, 대표 경로가 없는 후보는 선 없이 표시됩니다. 전체 후보와 근거는 상세 결과에서 확인하세요.</p>
  </section>
}
