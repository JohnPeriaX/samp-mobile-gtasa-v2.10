import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import ts from "typescript";
const src=readFileSync(new URL("../src/serverTools.ts",import.meta.url),"utf8");
const js=ts.transpileModule(src,{compilerOptions:{target:ts.ScriptTarget.ES2020,module:ts.ModuleKind.ESNext}}).outputText;
const {metric,sortPage,normalizeServerAddress}=await import("data:text/javascript;base64,"+Buffer.from(js).toString("base64"));
const a={key:"a",name:"Alpha",ping:"45",players:"9",queried:true,locked:false};
const b={key:"b",name:"Beta",ping:"12",players:"20",queried:true,locked:true};
const c={key:"c",name:"Gamma",ping:"0",players:"0",queried:false,locked:false};
test("unknown metrics are never interpreted as zero",()=>{for(const x of ["","-","unknown","12 ms","-1"])assert.equal(metric(x),null);assert.equal(metric("0"),0);});
test("sort page by latency, unqueried last",()=>assert.deepEqual(sortPage([a,c,b],"ping",false).map(x=>x.key),["b","a","c"]));
test("sort by players without mutating native rows",()=>{const rows=[c,a,b];assert.deepEqual(sortPage(rows,"players",false).map(x=>x.key),["b","a","c"]);assert.deepEqual(rows.map(x=>x.key),["c","a","b"]);});
test("sort by game mode name",()=>{const rows=[{...a,mode:"Freeroam"},{...b,mode:"Roleplay"}];assert.deepEqual(sortPage(rows,"mode",false).map(x=>x.mode),["Freeroam","Roleplay"]);});
test("unlocked filter and native ordering",()=>assert.deepEqual(sortPage([c,b,a],"native",true).map(x=>x.key),["c","a"]));
test("normalizes hostnames and IPv4 using native defaults",()=>{
 assert.equal(normalizeServerAddress(" SA-MP.Example.COM "),"sa-mp.example.com:7777");
 assert.equal(normalizeServerAddress("127.0.0.1"),"127.0.0.1:7777");
 assert.equal(normalizeServerAddress("127.0.0.1:00001"),"127.0.0.1:1");
 assert.equal(normalizeServerAddress("255.255.255.255:65535"),"255.255.255.255:65535");
});
test("rejects malformed hosts and IPv4 addresses",()=>{
 for(const value of ["","not_ip","https://example.com","-host.example","host..example","127.0.0","1.2.3.4.5","256.1.2.3","1.2.3.999","[::1]","host.example:7777:2"])assert.equal(normalizeServerAddress(value),null,value);
});
test("rejects empty, nonnumeric and out-of-range ports",()=>{
 for(const value of ["host.example:","host.example:abc","host.example:-1","host.example:0","host.example:65536","host.example:99999"])assert.equal(normalizeServerAddress(value),null,value);
 assert.equal(normalizeServerAddress("host.example:1"),"host.example:1");
});
