import type {Impact,ImpactNode} from './api';

export const WAVE_COLUMN_LIMIT=9;
export type WaveNode={id:string;name:string;type:string;depth:number;x:number;y:number};
export type WaveEdge={from:string;to:string;depth:number};
export type Wave={nodes:WaveNode[];edges:WaveEdge[];maxDepth:number;total:number;hidden:number[];cumulative:number[];width:number;height:number};

/**
 * Lays impact candidates out by traversal depth. Edges come from the returned evidence paths,
 * so a line is drawn only where the analyzer reported that step.
 */
export function buildWave(result:Impact):Wave{
  const all=new Map<string,ImpactNode>([...result.directImpact,...result.indirectImpact].map(node=>[node.id,node]));
  const maxDepth=Math.max(0,...[...all.values()].map(node=>node.depth));
  const columns:ImpactNode[][]=Array.from({length:maxDepth+1},()=>[]);
  all.forEach(node=>columns[node.depth].push(node));
  const parentOf=new Map<string,string>();
  result.paths.forEach(path=>{
    const previous=path.steps[path.steps.length-2];
    if(previous)parentOf.set(path.targetId,all.has(previous.id)?previous.id:result.changedNode);
  });
  // Nodes that lead to further candidates stay visible when a column is trimmed.
  const parents=new Set(parentOf.values());
  const width=1080,rowHeight=52;
  const rows=Math.max(1,...columns.map(list=>Math.min(list.length,WAVE_COLUMN_LIMIT)));
  const height=rows*rowHeight+70;
  // Column 0 holds the changed node; zero-cost neighbours of the change share it.
  const columnWidth=width/(maxDepth+1);
  const nodes:WaveNode[]=[{id:result.changedNode,name:result.changedNodeName,type:'CHANGED',depth:0,x:columnWidth/2,y:30}];
  const hidden:number[]=[];
  const drawn=new Set([result.changedNode]);
  columns.forEach((list,depth)=>{
    // Prefer nodes that lead further, then nodes whose line can be drawn from an earlier column.
    const rank=(node:ImpactNode)=>(parents.has(node.id)?2:0)+(drawn.has(parentOf.get(node.id)??'')?1:0);
    const sorted=[...list].sort((a,b)=>rank(b)-rank(a)||b.confidence-a.confidence||a.name.localeCompare(b.name));
    const shown=sorted.slice(0,WAVE_COLUMN_LIMIT);
    hidden[depth]=sorted.length-shown.length;
    shown.forEach(node=>drawn.add(node.id));
    shown.forEach((node,row)=>nodes.push({id:node.id,name:node.name,type:node.type,depth,
      x:depth*columnWidth+columnWidth/2,y:30+(row+(depth===0?1:0))*rowHeight}));
  });
  const visible=new Map(nodes.map(node=>[node.id,node]));
  const edges:WaveEdge[]=[];
  visible.forEach(node=>{
    const parent=parentOf.get(node.id);
    if(parent&&visible.has(parent))edges.push({from:parent,to:node.id,depth:node.depth});
  });
  const cumulative=columns.map((_,depth)=>columns.slice(0,depth+1).reduce((sum,list)=>sum+list.length,0));
  return {nodes,edges,maxDepth,total:all.size,hidden,cumulative,width,height:columns[0].length>=WAVE_COLUMN_LIMIT?height+rowHeight:height};
}
