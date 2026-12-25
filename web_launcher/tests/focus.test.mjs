import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import ts from "typescript";

const src=readFileSync(new URL("../src/focus.ts",import.meta.url),"utf8");
const js=ts.transpileModule(src,{compilerOptions:{target:ts.ScriptTarget.ES2020,module:ts.ModuleKind.ESNext}}).outputText;
const {installDialogFocus,installSpatialFocus}=await import("data:text/javascript;base64,"+Buffer.from(js).toString("base64"));

class FakeElement{
 constructor(id,rect={left:0,top:0,right:40,bottom:30}){this.id=id;this.rect=rect;this.children=[];this.parent=null;this.role="";this.disabled=false;this.clicked=false;this.tabIndex=0;this.isConnected=true;this.scrolled=false;}
 querySelectorAll(selector){return selector?.startsWith("button[role=\\\"tab\\\"]")?this.children.filter(node=>node.role==="tab"&&!node.disabled):this.children;}
 querySelector(){return null;}
 closest(selector){if(selector==='button[role="tab"]')return this.role==="tab"?this:null;if(selector==='[role="tablist"]')return this.role==="tablist"?this:this.parent?.closest(selector)??null;return null;}
 hasAttribute(){return false;}
 getAttribute(){return null;}
 getClientRects(){return [{}];}
 contains(node){return node===this||this.children.includes(node);}
 getBoundingClientRect(){return this.rect;}
 focus(){globalThis.document.activeElement=this;}
 click(){this.clicked=true;}
 scrollIntoView(){this.scrolled=true;}
 matches(){return false;}
}
function mount(dialog,active,trigger){
 const listeners=new Map();
 globalThis.HTMLElement=FakeElement;
 globalThis.getComputedStyle=()=>({display:"block",visibility:"visible"});
 globalThis.document={
  activeElement:active,
  addEventListener(type,fn){listeners.set(type,fn);},
  removeEventListener(type,fn){if(listeners.get(type)===fn)listeners.delete(type);},
  querySelector(selector){return selector.includes("role=dialog")?dialog:null;},
  querySelectorAll(){return [];}
 };
 return{
  dispatch(type,event){listeners.get(type)?.(event);},
  listener(type){return listeners.get(type);},
  listeners
 };
}
function key(key,shiftKey=false){
 return {key,shiftKey,defaultPrevented:false,preventDefault(){this.defaultPrevented=true;},stopPropagation(){this.stopped=true;}};
}

test("dialog focus starts inside, wraps Tab, handles Escape and restores its trigger",()=>{
 const trigger=new FakeElement("trigger"),first=new FakeElement("first"),last=new FakeElement("last"),dialog=new FakeElement("dialog");
 dialog.children=[first,last];
 const env=mount(dialog,trigger);
 let closed=0;
 const cleanup=installDialogFocus(dialog,()=>closed++,trigger);
 assert.equal(document.activeElement,first);
 document.activeElement=last;
 const forward=key("Tab");env.dispatch("keydown",forward);
 assert.equal(forward.defaultPrevented,true);assert.equal(document.activeElement,first);
 const backward=key("Tab",true);env.dispatch("keydown",backward);
 assert.equal(backward.defaultPrevented,true);assert.equal(document.activeElement,last);
 const escape=key("Escape");env.dispatch("keydown",escape);
 assert.equal(escape.defaultPrevented,true);assert.equal(escape.stopped,true);assert.equal(closed,1);
 cleanup();
 assert.equal(document.activeElement,trigger);
 assert.equal(env.listeners.has("keydown"),false);
});

test("dialog focus uses an explicit initial target when supplied",()=>{
 const trigger=new FakeElement("trigger"),input=new FakeElement("input"),first=new FakeElement("close"),dialog=new FakeElement("dialog");
 dialog.children=[first,input];
 dialog.querySelector=selector=>selector.includes("data-dialog-autofocus")?input:null;
 mount(dialog,trigger);
 const cleanup=installDialogFocus(dialog,()=>{},trigger);
 assert.equal(document.activeElement,input);
 cleanup();
 assert.equal(document.activeElement,trigger);
});

test("spatial arrow focus stays within the active dialog",()=>{
 const outside=new FakeElement("outside",{left:400,top:0,right:440,bottom:30});
 const left=new FakeElement("left",{left:0,top:0,right:40,bottom:30});
 const right=new FakeElement("right",{left:60,top:0,right:100,bottom:30});
 const dialog=new FakeElement("dialog");dialog.children=[left,right];
 const env=mount(dialog,left);
 const cleanup=installSpatialFocus();
 const event=key("ArrowRight");env.dispatch("keydown",event);
 assert.equal(event.defaultPrevented,true);assert.equal(document.activeElement,right);
 assert.notEqual(document.activeElement,outside);
 assert.equal(right.scrolled,true);
 cleanup();
});

test("tablist arrow and Home/End keys rove among enabled tabs",()=>{
 const dialog=new FakeElement("dialog"),list=new FakeElement("settings-tabs");
 list.role="tablist";
 const general=new FakeElement("general"),languages=new FakeElement("languages"),advanced=new FakeElement("advanced");
 general.role=languages.role=advanced.role="tab";
 general.parent=languages.parent=advanced.parent=list;
 list.children=[general,languages,advanced];dialog.children=[list];
 const env=mount(dialog,general);
 const cleanup=installSpatialFocus();
 const right=key("ArrowRight");env.dispatch("keydown",right);
 assert.equal(right.defaultPrevented,true);assert.equal(document.activeElement,languages);assert.equal(languages.clicked,true);
 const end=key("End");env.dispatch("keydown",end);
 assert.equal(document.activeElement,advanced);assert.equal(advanced.clicked,true);
 const home=key("Home");env.dispatch("keydown",home);
 assert.equal(document.activeElement,general);assert.equal(general.clicked,true);
 const left=key("ArrowLeft");env.dispatch("keydown",left);
 assert.equal(document.activeElement,advanced);assert.equal(advanced.clicked,true);
 cleanup();
});

