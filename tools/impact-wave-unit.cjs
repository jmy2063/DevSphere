const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const Module=require('node:module');
const ts=require('../frontend/node_modules/typescript');
function load(name){
  const file=path.resolve(__dirname,'../frontend/src/lib/'+name);
  const compiled=ts.transpileModule(fs.readFileSync(file,'utf8'),{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText;
  const mod=new Module(file,module);mod.filename=file;mod._compile(compiled,file);return mod.exports;
}
const {buildWave,WAVE_COLUMN_LIMIT}=load('impact-wave.ts');
const node=(id,depth,confidence=.9)=>({id,name:id,type:'METHOD',depth,relation:'CALLS',direction:'UPSTREAM',confidence,sourcePath:'A.java',line:1,endLine:2});
const step=id=>({id,name:id,type:'METHOD'});
const result={changedNode:'start',changedNodeName:'start',
  directImpact:[node('same',0),...Array.from({length:12},(_,i)=>node('crowd'+String(i).padStart(2,'0'),1)),node('zz-parent',1,.1)],
  indirectImpact:[node('far',3),node('orphan',2)],
  paths:[{targetId:'far',steps:[step('start'),step('zz-parent'),step('far')]},
    {targetId:'zz-parent',steps:[step('start'),step('owner-anchor'),step('zz-parent')]}]};
const wave=buildWave(result);
assert.equal(wave.maxDepth,3);
assert.equal(wave.total,16);
assert.deepEqual(wave.cumulative,[1,14,15,16],'Counts include nodes hidden by trimming');
assert.equal(wave.hidden[1],13-WAVE_COLUMN_LIMIT);
assert.ok(wave.nodes.some(n=>n.id==='zz-parent'),'A node leading to another candidate survives trimming');
assert.deepEqual(wave.edges.map(e=>e.from+'>'+e.to).sort(),['start>zz-parent','zz-parent>far'],'Owner anchors connect to the changed node; no invented edges');
assert.equal(new Set(wave.nodes.map(n=>n.x+':'+n.y)).size,wave.nodes.length,'No two nodes share a position');
for(const n of wave.nodes)assert.ok(n.x>0&&n.x<wave.width&&n.y>0&&n.y+24<wave.height,'Node inside the canvas: '+n.id);
const empty=buildWave({changedNode:'start',changedNodeName:'start',directImpact:[],indirectImpact:[],paths:[]});
assert.equal(empty.total,0);assert.deepEqual(empty.edges,[]);assert.deepEqual(empty.cumulative,[0]);

const {buildInsightMarkdown}=load('insight-report.ts');
const {emptyInsights,richInsights}=require('./insight-test-support.cjs');
const rich=buildInsightMarkdown(richInsights('x'),'p<1>');
assert.ok(rich.startsWith('# 프로젝트 진단 · p\\<1\\>'));
assert.ok(rich.includes('Worker.hot\\|spot()'));
assert.ok(rich.includes('- 확인: OrderController → OrderRepository'));
const plain=buildInsightMarkdown(emptyInsights(),'p');
assert.ok(plain.includes('규칙 점검에서 우선 조치 항목이 없습니다.'));
assert.ok(plain.includes('확인된 API가 없습니다.'));
console.log('PASS: replay layout keeps evidence-only edges; diagnosis export escapes names and handles empty results');
