import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";

const main=readFileSync(new URL("../src/main.tsx",import.meta.url),"utf8");
const shell=readFileSync(new URL("../src/launcher-shell.css",import.meta.url),"utf8");
const diagnostics=readFileSync(new URL("../src/diagnosticsPanel.tsx",import.meta.url),"utf8");

test("translator remains stable while the selected language is unchanged",()=>{
  assert.match(main,/const t=useCallback\(\(en:string,th:string,zh:string\)=>[\s\S]*?\[language\]\)/);
});
test("existing player identity icon opens the existing profile page",()=>{
  assert.match(main,/className="omp-nickname-icon"[^>]*onClick=\{\(\)=>setPage\("profile"\)\}/);
  assert.match(main,/page==="diagnostics"[\s\S]*?ProfilePanel/);
});
test("touch devices receive minimum 44px targets independent of viewport width",()=>{
  assert.match(shell,/@media\s*\(pointer:\s*coarse\)/);
  assert.match(shell,/\.omp-server-row[\s\S]*?min-height:44px/);
  assert.match(shell,/\.omp-nickname-field,[\s\S]*?height:44px/);
});
test("gallery and diagnostics error state cannot inherit legacy page spacing",()=>{
  assert.match(shell,/\.omp-gallery-message\.error\{[\s\S]*?margin:0;[\s\S]*?display:block;[\s\S]*?background:var\(--omp-panel\)/);
});
test("diagnostics ignores stale reports and invalidates pending work on unmount",()=>{
  assert.match(diagnostics,/const requestId=useRef\(0\)/);
  assert.match(diagnostics,/if\(id===requestId\.current\)setReport\(value\)/);
  assert.match(diagnostics,/return\(\)=>\{requestId\.current\+=1;\}/);
});
test("short landscape preserves access to server details without shrinking the list",()=>{
  assert.match(shell,/\.omp-content-grid\.no-info \.omp-info-pane,[\s\S]*?display:none/);
  assert.match(shell,/\.omp-content-grid:not\(\.no-info\) \.omp-info-pane\s*\{[\s\S]*?position:absolute;[\s\S]*?z-index:20/);
  assert.doesNotMatch(shell,/@media \(max-width:620px\) and \(max-height:420px\)[\s\S]*?\.omp-action\.square,[\s\S]*?display:none/);
});
test("Light and dark error/active states use paired semantic theme tokens",()=>{
  assert.match(shell,/--omp-active-bg:#37324b/);
  assert.match(shell,/:root\[data-theme=light\]\{[\s\S]*?--omp-active-bg:#ded9f5/);
  assert.match(shell,/--omp-error-bg:#48272c/);
  assert.match(shell,/:root\[data-theme=light\]\{[\s\S]*?--omp-error-bg:#f8e7e9/);
  assert.match(shell,/\.omp-error\{[\s\S]*?background:var\(--omp-error-bg\);[\s\S]*?color:var\(--omp-error-text\)/);
  assert.match(shell,/\.omp-subpage \.tabs \.chosen[\s\S]*?background:var\(--omp-active-bg\)/);
  assert.doesNotMatch(shell,/\.omp-error\{[^}]*#48272c|\.omp-subpage \.tabs \.chosen[^}]*#38324e|\.omp-settings-content \.tabs \.chosen[^}]*#37324b/);
});