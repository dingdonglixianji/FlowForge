import { readFile } from "node:fs/promises";
import { join } from "node:path";
import assert from "node:assert/strict";

const read = async (dir, file) => JSON.parse(await readFile(join(dir, file), "utf8"));
assert(process.argv.length > 2, "请指定压测结果目录");
for (const dir of process.argv.slice(2)) {
 const r = await read(dir,"summary.json");
 const n=r.count;
 assert.deepEqual([r.before,r.after,r.flows,r.net,r.sources,r.audit,r.remaining],[6*n,0,n+1,0,n+1,n,0]);
 assert.deepEqual(r.tests.slice(0,5).map(t=>t.name),["ship","warmup","dashboard-1","dashboard-8","dashboard-16"]);
 console.log(dir);
 for(const t of r.tests){
  const rows=await read(dir,t.name+".json");
  assert.equal(rows.length,t.n);
  assert.equal(new Set(rows.map(v=>v.i)).size,t.n);
  assert(rows.every(v=>v.ms>=0&&v.startMs+v.ms<=t.durationMs+0.01));
  assert.equal(rows.filter(v=>v.status!==200).length,t.errors);
  const sorted=rows.map(v=>v.ms).sort((a,b)=>a-b);
  for(const p of [50,95])assert.equal(sorted[Math.ceil(t.n*(p/100))-1],t["p"+p]);
  assert.equal(t.rps,1000*t.n/t.durationMs);
  console.log(t.name,t.n,t.rps.toFixed(2),"req/s",t.p95.toFixed(2),"ms P95",t.errors,"errors");
 }
}
