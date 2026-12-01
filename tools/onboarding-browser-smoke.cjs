// Browser check for the first-run flow: offline guidance and the one-click sample. API responses are mocked.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {emptyInsights}=require('./insight-test-support.cjs');

async function main(){
  const browser=await chromium.launch({channel:process.env.BROWSER_CHANNEL||'chrome',headless:true});
  try{
    const page=await (await browser.newContext({viewport:{width:1440,height:1000}})).newPage();
    const errors=[];page.on('pageerror',e=>errors.push(e.message));
    const node=(id,name,type)=>({id,name,type,sourcePath:'src/OrderService.java',line:3,confidence:1,attributes:{}});
    const nodes=[node('class:OrderService','OrderService','SERVICE'),node('method:createOrder','OrderService.createOrder()','METHOD')];
    let online=false,uploads=0,sampleMissing=true;
    await page.route('**/sample-spring-project.zip',route=>sampleMissing?route.fulfill({contentType:'text/html',body:'<!doctype html>'}):route.continue());
    await page.route('**/api/**',async route=>{
      const url=new URL(route.request().url());
      if(url.pathname==='/api/health')return online?route.fulfill({json:{status:'UP',service:'fixture',time:'',neo4jConfigured:false}}):route.abort();
      if(url.pathname.endsWith('/upload')){
        uploads++;
        const body=route.request().postDataBuffer();
        assert.ok(body.includes(Buffer.from('sample-spring-project.zip')),'The bundled sample is uploaded by name');
        assert.ok(body.includes(Buffer.from('PK\u0003\u0004')),'The bundled sample is a real ZIP');
        return route.fulfill({json:{projectId:'sample',analyzedClasses:1,nodeCount:2,edgeCount:0,analysisDurationMs:5,controllers:0,services:1,repositories:0,entities:0,methods:1,apis:0,tests:0,nodes,edges:[],warnings:[]}});
      }
      if(url.pathname.endsWith('/insights'))return route.fulfill({json:emptyInsights()});
      throw new Error('Unexpected API request '+url.pathname);
    });
    await page.goto(process.env.UI_URL||'http://127.0.0.1:5173');
    await page.getByText('분석 서버에 연결할 수 없습니다.').waitFor();
    online=true;
    await page.getByRole('button',{name:'다시 확인'}).click();
    await page.getByText('Backend Connected').waitFor();
    assert.equal(await page.getByText('분석 서버에 연결할 수 없습니다.').count(),0);
    const sample=page.getByRole('button',{name:'샘플로 체험'});
    await sample.click();
    await page.getByRole('alert').filter({hasText:'샘플 프로젝트를 불러오지 못했습니다.'}).waitFor();
    assert.equal(uploads,0,'A missing sample is never uploaded');
    sampleMissing=false;
    await sample.click();
    await page.getByText('준비 완료 · sample').waitFor();
    assert.equal(await page.locator('#selected-node').inputValue(),'method:createOrder','The demo method is preselected');
    assert.equal(await sample.count(),0,'The sample button leaves once a project is loaded');
    assert.equal(uploads,1);
    await page.setViewportSize({width:390,height:800});
    await page.locator('.usage-guide summary').click();
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),'No horizontal overflow on phones');
    assert.deepEqual(errors,[]);
    console.log('PASS first-run flow: offline guidance, retry, sample project and usage guide');
  }finally{await browser.close();}
}
main().catch(e=>{console.error(e);process.exit(1);});
