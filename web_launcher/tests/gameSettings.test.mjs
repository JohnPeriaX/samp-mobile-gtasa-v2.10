import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import ts from "typescript";
const src=readFileSync(new URL("../src/gameSettings.ts",import.meta.url),"utf8");
const js=ts.transpileModule(src,{compilerOptions:{target:ts.ScriptTarget.ES2020,module:ts.ModuleKind.ESNext}}).outputText;
const {changes,groups,presets,dependentDisabled,chatDefaults,matches}=await import("data:text/javascript;base64,"+Buffer.from(js).toString("base64"));
test("each editable key has one control and all three labels",()=>{
 const all=groups.flatMap(g=>g.items);
 assert.equal(all.length,65);assert.equal(new Set(all.map(x=>x[0])).size,65);
 for(const row of all){assert.equal(row.length,4);assert.ok(row.every(Boolean));}
});
test("draft submits only changed keys with their original values",()=>{
 const saved={charset:"GBK",fps_limit:60,voice_chat:true};
 assert.deepEqual(changes(saved,{...saved,charset:"CP874",voice_chat:false,private:"x"}),
   {values:{charset:"CP874",voice_chat:false},base:{charset:"GBK",voice_chat:true}});
 assert.deepEqual(changes(saved,saved),{values:{},base:{}});
});
test("presets update just the five graphics options",()=>{
 const saved={...presets[0].values,charset:"GBK",fps_limit:60};
 const next={...saved,...presets[3].values};
 assert.equal(matches(next,presets[3].values),true);
 assert.equal(matches(saved,presets[3].values),false);
 assert.deepEqual(changes(saved,next).values,presets[3].values);
 assert.equal(next.fps_limit,60);
 assert.equal(chatDefaults.chat_strings,8);
});
test("dependent controls keep the previous value while disabled",()=>{
 const draft={voice_chat:false,voice_mic_enable:true,voice_mic_volume:50,show_radar:false};
 assert.ok(dependentDisabled("voice_mic_volume",draft));
 assert.ok(dependentDisabled("radar_tap_map",draft));
 assert.equal(dependentDisabled("voice_mic_volume",{...draft,voice_chat:true}),false);
 assert.equal(draft.voice_mic_volume,50);
});
