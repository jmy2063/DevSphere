// Shared diagnosis fixtures for the browser smokes. The values are illustrative, not real analysis output.
const ref=(nodeId,name,type)=>({nodeId,name,type,sourcePath:'src/'+name+'.java',line:3});
function emptyInsights(){
  return {productionClasses:1,testClasses:0,methods:1,apiCount:0,tableCount:0,rankedMethods:0,hotspots:[],testTargetClasses:1,testLinkedClasses:0,
    unlinkedClasses:[ref('class:OrderService','OrderService','SERVICE')],cycleCount:0,cycles:[],layerIssueCount:0,layerIssues:[],apiFlows:[],hubs:[],actions:[],
    notes:['코드에서 확인한 관계만 점검합니다.']};
}
function richInsights(hotspotId){
  return {productionClasses:4,testClasses:1,methods:6,apiCount:1,tableCount:1,rankedMethods:6,
    hotspots:[{nodeId:hotspotId,name:'Worker.hot|spot()',sourcePath:'src/Worker.java',line:9,apiReach:1,callerReach:4,ownerHasTest:false}],
    testTargetClasses:3,testLinkedClasses:1,unlinkedClasses:[ref(hotspotId,'AuditService','SERVICE')],
    cycleCount:1,cycles:[{size:2,members:[ref(hotspotId,'A','SERVICE'),ref('class:B','B','SERVICE')],examplePath:['A','B','A'],entityOnly:false}],
    layerIssueCount:1,layerIssues:[{severity:'CHECK',rule:'Controller가 Repository를 직접 사용',from:ref(hotspotId,'OrderController','CONTROLLER'),to:ref('class:Repo','OrderRepository','REPOSITORY')}],
    apiFlows:[{apiId:hotspotId,name:'POST /orders <x>',handler:'OrderController.create()',services:['OrderService'],repositories:['OrderRepository'],tables:['orders']}],
    hubs:[{type:ref(hotspotId,'BaseEntity','ENTITY'),dependents:3,dependencies:0}],
    actions:[{severity:'HIGH',title:'테스트 없는 핵심 메서드',detail:'Worker.hot|spot() 확인',nodeId:hotspotId}],
    notes:['정적 분석 결과입니다.']};
}
module.exports={emptyInsights,richInsights};
