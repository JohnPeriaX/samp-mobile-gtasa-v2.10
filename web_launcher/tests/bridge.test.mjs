import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import ts from "typescript";
const src=readFileSync(new URL("../src/bridge.ts",import.meta.url),"utf8");
globalThis.window={setTimeout,clearTimeout};
const js=ts.transpileModule(src,{compilerOptions:{target:ts.ScriptTarget.ES2020,module:ts.ModuleKind.ESNext}}).outputText;
const {request}=await import("data:text/javascript;base64,"+Buffer.from(js).toString("base64"));
test("typed request and response",async()=>{
 let sent;
 window.NativeLauncher={post(raw){sent=JSON.parse(raw);queueMicrotask(()=>window.__launcherReply(JSON.stringify({id:sent.id,ok:true,data:{rows:[]}})));}};
 assert.deepEqual(await request("snapshot",{offset:30}),{rows:[]});
 assert.equal(sent.method,"snapshot");assert.deepEqual(sent.args,{offset:30});
});
test("native rejection is propagated",async()=>{
 window.NativeLauncher={post(raw){const {id}=JSON.parse(raw);queueMicrotask(()=>window.__launcherReply(JSON.stringify({id,ok:false,error:"stale"})));}};
 await assert.rejects(request("open",{action:"join",key:"unknown"}),/stale/);
});
test("missing bridge fails without invented server data",async()=>{
 delete window.NativeLauncher;
 await assert.rejects(request("snapshot"),/Android bridge unavailable/);
});
