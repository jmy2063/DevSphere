// Browser check for requirement impact exploration. API responses are mocked.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {emptyInsights}=require('./insight-test-support.cjs');
const fs=require('node:fs');
const path=require('node:path');

async function main(){
  const browser=await chromium.launch({channel:process.env.BROWSER_CHANNEL||'chrome',headless:true});
  try{
    const page=await (await browser.newContext({viewport:{width:1440,height:1000}})).newPage();
    const errors=[];page.on('pageerror',e=>errors.push(e.message));page.on('console',m=>{if(m.type()==='error'&&!m.text().startsWith('Failed to load resource'))errors.push(m.text());});
    const node={id:'class:demo.OrderService',name:'OrderService',type:'SERVICE',sourcePath:'src/OrderService.java',line:3,confidence:1,attributes:{}};
    const test={id:'class:demo.OrderServiceTest',name:'OrderServiceTest',type:'TEST',sourcePath:'test/OrderServiceTest.java',line:2,confidence:1,attributes:{}};
    const target={nodeId:node.id,name:node.name,type:node.type,sourcePath:node.sourcePath,line:3,basis:'MATCHED',reason:'이름 일치: 주문'};
    const plan={requirement:'주문 취소 <b>',scope:'FEATURE',matchedTerms:['주문'],unmatchedTerms:['취소'],
      candidates:[{nodeId:node.id,name:node.name,type:node.type,sourcePath:node.sourcePath,line:3,score:2,matchedTerms:['주문'],seed:true}],
      apis:['POST /orders'],dataTargets:['orders'],
      tasks:[{order:1,layer:'LOGIC',title:'비즈니스 로직 수정 검토',targets:[target],omittedTargets:2,checks:['정상 흐름과 예외 흐름 정의']},
        {order:2,layer:'TEST',title:'회귀 테스트와 검증',targets:[],omittedTargets:0,checks:['우선순위 순서로 기존 테스트 실행']}],
      testPriorities:[{rank:1,nodeId:test.id,name:test.name,sourcePath:test.sourcePath,line:2,score:98,reason:'최단 1단계'}],
      testGaps:['OrderController'],maxRiskScore:61,riskLevel:'HIGH',notes:['검토 후보입니다.']};
    let requests=0,fail=false;
    await page.route('**/api/**',async route=>{
      const url=new URL(route.request().url());
      if(url.pathname==='/api/health')return route.fulfill({json:{status:'UP',service:'fixture',time:'',neo4jConfigured:false}});
      if(url.pathname.endsWith('/upload'))return route.fulfill({json:{projectId:'fixture',analyzedClasses:2,nodeCount:2,edgeCount:1,analysisDurationMs:5,controllers:0,services:1,repositories:0,entities:0,methods:0,apis:0,tests:1,nodes:[node,test],edges:[{source:test.id,target:node.id,type:'TESTS',confidence:.9}],warnings:[]}});
      if(url.pathname.endsWith('/requirement-plan')){
        requests++;
        assert.deepEqual(route.request().postDataJSON(),{requirement:'주문 취소 <b>',scope:'FEATURE'});
        return fail?route.fulfill({status:400,json:{message:'Fixture plan failed'}}):route.fulfill({json:plan});
      }
      if(url.pathname.endsWith('/insights'))return route.fulfill({json:emptyInsights()});
      throw new Error('Unexpected API request '+url.pathname);
    });
    await page.goto(process.env.UI_URL||'http://127.0.0.1:5173');
    assert.equal(await page.getByRole('region',{name:'요구사항 영향 탐색'}).count(),0,'The explorer needs an uploaded project');
    await page.locator('input[type=file][accept=".zip"]').setInputFiles({name:'fixture.zip',mimeType:'application/zip',buffer:Buffer.from('fixture')});
    const panel=page.getByRole('region',{name:'요구사항 영향 탐색'});
    const run=panel.getByRole('button',{name:'요구사항 분석'});
    await panel.waitFor();
    assert.equal(await run.isDisabled(),true,'Empty requirements cannot be submitted');
    const input=panel.getByLabel('요구사항 설명');
    await input.fill('  주문 취소 <b>  ');
    await run.click();
    await panel.getByRole('heading',{name:'작업 순서'}).waitFor();
    await panel.getByText('1. 비즈니스 로직 수정 검토').waitFor();
    await panel.getByText('그 외 2개 대상 생략').waitFor();
    await panel.getByText('테스트가 연결되지 않은 대상: OrderController').waitFor();
    assert.equal(await panel.locator('.req-tests li').count(),1);
    await panel.locator('.req-targets button').click();
    await page.locator('.graph-inspector').getByText('OrderService',{exact:true}).waitFor();
    const pending=page.waitForEvent('download');
    await panel.getByRole('button',{name:'변경안 저장 (Markdown)'}).click();
    const download=await pending;
    assert.equal(download.suggestedFilename(),'DevSphere_AX_fixture_change_plan.md');
    const markdown=fs.readFileSync(await download.path(),'utf8');
    assert.ok(markdown.includes('### 1. 비즈니스 로직 수정 검토'));
    assert.ok(markdown.includes('- [ ] 정상 흐름과 예외 흐름 정의'));
    assert.ok(markdown.includes('\\<b\\>'),'Requirement text must be escaped');
    const output=path.resolve(__dirname,'../benchmark-output');fs.mkdirSync(output,{recursive:true});
    await page.setViewportSize({width:390,height:844});
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,'Mobile page must not overflow horizontally');
    await page.screenshot({path:path.join(output,'requirement-mobile.png'),fullPage:true});
    fail=true;
    await run.click();
    await panel.getByRole('alert').getByText('Fixture plan failed').waitFor();
    assert.equal(await panel.locator('.req-result').count(),0,'A failed rerun must not leave a stale plan');
    fail=false;
    await run.click();
    await panel.locator('.req-result').waitFor();
    await input.fill('다른 요구사항');
    assert.equal(await panel.locator('.req-result').count(),0,'Editing the requirement must clear the old plan');
    assert.equal(requests,3);
    assert.deepEqual(errors,[]);
    console.log('PASS: requirement plan, evidence navigation, Markdown export, mobile layout and stale-error state; mocked API');
  }finally{await browser.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
