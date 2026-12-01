const {chromium}=require('../frontend/node_modules/playwright');
const assert=require('node:assert/strict');
const path=require('node:path');
const {pathToFileURL}=require('node:url');

async function main(){
  const report=path.resolve(__dirname,'../demo-output/DevSphere_AX_Report.html');
  const browser=await chromium.launch({channel:process.env.BROWSER_CHANNEL||'chrome',headless:true});
  try{
    const context=await browser.newContext({offline:true,viewport:{width:390,height:844}});
    try{
      const page=await context.newPage(),requests=[];
      page.on('request',request=>{if(!request.url().startsWith('file:'))requests.push(request.url());});
      await page.goto(pathToFileURL(report).href);
      await page.getByRole('heading',{name:'Software Change Impact Report'}).waitFor();
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,'Standalone demo must fit 390px width');
      assert.deepEqual(requests,[],'Standalone demo must open offline');
      assert.ok((await page.locator('body').innerText()).includes('DevSphere AX 5.0'));
      console.log('PASS: generated standalone demo opens offline and fits mobile width');
    }finally{await context.close();}
  }finally{await browser.close();}
}
main().catch(error=>{console.error(error);process.exitCode=1});
