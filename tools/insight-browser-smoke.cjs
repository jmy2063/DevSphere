// Browser check for the project diagnosis panel and the propagation replay. API responses are mocked.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const {richInsights}=require('./insight-test-support.cjs');

async function main(){
  const browser=await chromium.launch({channel:process.env.BROWSER_CHANNEL||'chrome',headless:true});
  try{
    const page=await (await browser.newContext({viewport:{width:1440,height:1000}})).newPage();
    const errors=[];page.on('pageerror',e=>errors.push(e.message));page.on('console',m=>{if(m.type()==='error'&&!m.text().startsWith('Failed to load resource'))errors.push(m.text());});
    const node=(id,name,type)=>({id,name,type,sourcePath:'src/'+name+'.java',line:3,confidence:1,attributes:{}});
    const changed=node('method:save','Repo.save()','METHOD');
    const direct=node('method:create','OrderService.create()','METHOD');
    const far=node('api:POST:/orders','POST /orders','API');
    const crowd=Array.from({length:12},(_,i)=>node('method:crowd'+i,'Crowd.call'+i+'()','METHOD'));
    const nodes=[changed,direct,far,...crowd];
    const impacted=(n,depth)=>({id:n.id,name:n.name,type:n.type,depth,relation:'← CALLS',direction:'UPSTREAM',confidence:.9,sourcePath:n.sourcePath,line:3,endLine:4});
    const step=n=>({id:n.id,name:n.name,type:n.type,sourcePath:n.sourcePath,line:3,endLine:4,viaRelation:'CALLS',direction:'UPSTREAM'});
    const result={changedNode:changed.id,changedNodeName:changed.name,scope:'FEATURE',directImpact:[direct,...crowd].map(n=>impacted(n,1)),indirectImpact:[impacted(far,2)],
      apis:[far.name],entities:[],tests:[],areas:[],riskScore:55,riskLevel:'HIGH',riskReasons:[],riskBreakdown:{},evidenceConfidence:.9,blastRadius:14,maxDepth:4,exploredNodes:15,
      paths:[{targetId:far.id,targetName:far.name,targetType:'API',hopCount:2,pathConfidence:.8,steps:[step(changed),step(direct),step(far)]},
        {targetId:direct.id,targetName:direct.name,targetType:'METHOD',hopCount:1,pathConfidence:.9,steps:[step(changed),step(direct)]}],explanation:'fixture'};
    let insightRequests=0,impactBody=null,fail=true;
    await page.route('**/api/**',async route=>{
      const url=new URL(route.request().url());
      if(url.pathname==='/api/health')return route.fulfill({json:{status:'UP',service:'fixture',time:'',neo4jConfigured:false}});
      if(url.pathname.endsWith('/upload'))return route.fulfill({json:{projectId:'fixture',analyzedClasses:3,nodeCount:nodes.length,edgeCount:0,analysisDurationMs:5,controllers:0,services:1,repositories:0,entities:0,methods:14,apis:1,tests:0,nodes,edges:[],warnings:[]}});
      if(url.pathname.endsWith('/insights')){
        insightRequests++;
        return fail?route.fulfill({status:500,json:{message:'Fixture diagnosis failed'}}):route.fulfill({json:richInsights(changed.id)});
      }
      if(url.pathname.endsWith('/impact')){impactBody=route.request().postDataJSON();return route.fulfill({json:result});}
      throw new Error('Unexpected API request '+url.pathname);
    });
    await page.goto(process.env.UI_URL||'http://127.0.0.1:5173');
    assert.equal(await page.getByRole('region',{name:'프로젝트 진단'}).count(),0,'The diagnosis needs an uploaded project');
    await page.locator('input[type=file][accept=".zip"]').setInputFiles({name:'fixture.zip',mimeType:'application/zip',buffer:Buffer.from('fixture')});
    const panel=page.getByRole('region',{name:'프로젝트 진단'});
    await panel.getByRole('alert').getByText(/Fixture diagnosis failed/).waitFor();
    await page.locator('#selected-node').waitFor();
    fail=false;
    const failedRequests=insightRequests; // React's development mode may request twice on mount.
    await panel.getByRole('button',{name:'진단 다시 시도'}).click();
    await panel.getByRole('heading',{name:'우선 확인할 일'}).waitFor();
    assert.equal(insightRequests,failedRequests+1,'Retry sends exactly one new request');
    await panel.getByText('1/3').waitFor();
    await panel.getByRole('button',{name:'API 데이터 흐름'}).click();
    await panel.getByRole('cell',{name:'orders',exact:true}).waitFor();
    await panel.getByRole('button',{name:'구조 점검'}).click();
    await panel.getByRole('button',{name:'A → B → A'}).waitFor();
    await panel.getByRole('button',{name:'테스트 연결'}).click();
    await panel.getByRole('button',{name:'AuditService'}).click();
    await page.locator('.graph-inspector').getByText('Repo.save()',{exact:true}).waitFor();
    const pending=page.waitForEvent('download');
    await panel.getByRole('button',{name:'진단 보고서 저장 (Markdown)'}).click();
    const download=await pending;
    assert.equal(download.suggestedFilename(),'DevSphere_AX_fixture_diagnosis.md');
    const markdown=fs.readFileSync(await download.path(),'utf8');
    assert.ok(markdown.includes('## 우선 조치'));
    assert.ok(markdown.includes('Worker.hot\\|spot()'),'Table cells must be escaped');
    assert.ok(markdown.includes('POST /orders \\<x\\>'),'Code names must not open HTML');
    assert.equal(await page.getByRole('region',{name:'영향 전파 재생'}).count(),0,'Replay needs an analysis result');
    await panel.getByRole('button',{name:'핵심 메서드'}).click();
    await panel.getByRole('button',{name:'이 메서드 분석'}).click();
    const wave=page.getByRole('region',{name:'영향 전파 재생'});
    await wave.waitFor();
    assert.equal(impactBody.nodeId,changed.id,'The diagnosis row starts the analysis for that method');
    assert.equal(await page.locator('#selected-node').inputValue(),changed.id);
    await wave.getByText('2/2단계 · 후보 14/14개').waitFor();
    await wave.getByText('+4개 더').waitFor();
    assert.equal(await wave.locator('path.wave-edge').count(),2,'Both evidence steps are drawn even when a column is trimmed');
    const slider=wave.getByLabel('전파 단계');
    await slider.fill('0');
    await wave.getByText('0/2단계 · 후보 0/14개').waitFor();
    assert.equal(await wave.locator('.wave-node.on').count(),1,'Only the changed node is lit at step 0');
    await wave.getByRole('button',{name:'▶ 전파 재생'}).click();
    await wave.getByText('2/2단계 · 후보 14/14개').waitFor({timeout:5000});
    await wave.getByRole('button',{name:'▶ 전파 재생'}).waitFor();
    await wave.getByRole('button',{name:'전파 지도 2단계: POST /orders (API)'}).press('Enter');
    await page.locator('.graph-inspector').getByText('POST /orders',{exact:true}).waitFor();
    const output=path.resolve(__dirname,'../benchmark-output');fs.mkdirSync(output,{recursive:true});
    await page.screenshot({path:path.join(output,'insight-desktop.png'),fullPage:true});
    await page.setViewportSize({width:390,height:844});
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,'Mobile page must not overflow horizontally');
    assert.deepEqual(errors,[]);
    console.log('PASS: project diagnosis, retry, tabs, Markdown export, propagation replay and mobile layout; mocked API');
  }finally{await browser.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
