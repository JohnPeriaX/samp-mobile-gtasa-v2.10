import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";

const read=path=>readFileSync(new URL(path,import.meta.url),"utf8");
const shell=read("../src/launcher-shell.css");
const main=read("../src/main.tsx");
const diagnostics=read("../src/diagnosticsPanel.tsx");

test("modal text input styles exclude checkboxes and range controls",()=>{
  assert.match(shell,/\.omp-modal input:not\(\[type=checkbox\]\):not\(\[type=range\]\)\{height:34px;min-height:34px/);
  assert.match(shell,/:root\[data-theme=light\] \.omp-modal input:not\(\[type=checkbox\]\):not\(\[type=range\]\)/);
});

test("settings switches keep a fixed 24px track inside modals",()=>{
  const toggle=shell.match(/\.omp-shell \.toggle\{([^}]*)\}/)?.[1]??"";
  assert.match(toggle,/height:24px/);
  assert.match(toggle,/min-height:24px/);
  assert.match(toggle,/padding:0/);
});

test("selected server details refresh when the selected row's player count changes",()=>{
  assert.match(main,/const selectedPlayerCount=snapshot\?\.rows\.find\(row=>row\.key===selected\)\?\.players/);
  assert.match(main,/\[selected,snapshot\?\.mode,snapshot\?\.offset,selectedPlayerCount\]/);
});

test("server details refresh in the background without clearing the current selection",()=>{
  assert.match(main,/const detailsRef=useRef<ServerDetails\|null>\(null\)/);
  assert.match(main,/const hasCurrentDetails=detailsRef\.current\?\.key===selected/);
  assert.match(main,/if\(!hasCurrentDetails\)setDetails\(null\)/);
  assert.match(main,/setDetailsBusy\(!hasCurrentDetails\)/);
});
test("filter close restores focus to its trigger for every close path",()=>{
  assert.match(main,/const closeFilters=useCallback\(\(\)=>setFilterOpen\(false\),\[\]\)/);
  assert.match(main,/if\(wasOpen&&!filterOpen\)window\.requestAnimationFrame\(\(\)=>filterButton\.current\?\.focus\(\{preventScroll:true\}\)\)/);
  assert.match(main,/onClick=\{\(\)=>setFilterOpen\(false\)\}/);
  assert.match(main,/if\(filterOpen\)\{closeFilters\(\);return;\}/);
});

test("nickname Escape closes history without blurring its input",()=>{
  assert.match(main,/if\(e\.key==="Escape"&&nickMenu\)\{e\.preventDefault\(\);setNickMenu\(false\);\}/);
});

test("nickname history closes when focus leaves the nickname field",()=>{
  assert.ok(main.includes('if(!document.querySelector(".omp-nickname-field")?.contains(document.activeElement)){setNickMenu(false);void saveNick();}'));
  assert.ok(!main.includes('if(!document.querySelector(".omp-nickname-wrap")?.contains(document.activeElement))'));
});

test("diagnostics ignores stale requests and invalidates on unmount",()=>{
  assert.match(diagnostics,/const requestId=useRef\(0\)/);
  assert.match(diagnostics,/if\(id===requestId\.current\)setReport\(value\)/);
  assert.match(diagnostics,/return\(\)=>\{requestId\.current\+=1;\}/);
});

test("nickname save status uses visible localized text",()=>{
  assert.match(main,/<span className="omp-saving-status" role="status" aria-live="polite">\{t\("Saving nickname"/);
  assert.doesNotMatch(main,/className="omp-saving-dot"/);
  assert.match(shell,/\.omp-saving-status\{[^}]*font-size:10px/);
});

test("join server password is associated with its visible localized label",()=>{
  const panels=read("../src/panels.tsx");
  assert.match(panels,/<label htmlFor="omp-server-password">\{t\("Server password"/);
  assert.match(panels,/<input id="omp-server-password" type="password"/);
});

test("async loading and import progress expose accessible status names",()=>{
  const panels=read("../src/panels.tsx");
  const data=read("../src/dataPanel.tsx");
  const gallery=read("../src/galleryPanel.tsx");
  const diagnostics=read("../src/diagnosticsPanel.tsx");
  const workshop=read("../src/workshop.tsx");
  assert.match(panels,/role="status" aria-live="polite">\{t\("Loading profile…"/);
  assert.match(panels,/role="status" aria-live="polite">\{t\("Loading settings…"/);
  assert.match(data,/role="status" aria-live="polite"><HardDrive/);
  assert.match(data,/aria-label=\{t\("Game data import progress"/);
  assert.match(gallery,/role="status" aria-live="polite">\{t\("Loading screenshots…"/);
  assert.match(diagnostics,/role="status" aria-live="polite">\{t\("Reading diagnostics…"/);
  assert.match(workshop,/role="status" aria-live="polite"><b>\{job\.state\}/);
  assert.match(workshop,/aria-label=\{t\("Workshop import progress"/);
  assert.match(workshop,/role="status" aria-live="polite">\{t\("Reading installed mods…"/);
});

test("disabled launcher controls keep readable theme surfaces without blanket opacity",()=>{
  assert.match(shell,/button:disabled\{cursor:not-allowed\}/);
  assert.match(shell,/\.omp-shell button:disabled:not\(\.omp-server-row\)\{[^}]*opacity:1;[^}]*color:var\(--omp-disabled-text\)/);
  assert.match(shell,/\.omp-shell \.toggle:disabled\{[^}]*opacity:1;[^}]*background:var\(--omp-disabled-bg\)/);
  assert.match(shell,/\.omp-tabs button\.disabled\{opacity:1;color:var\(--omp-disabled-text\)/);
});

const colorToken=(block,name)=>block.match(new RegExp(name+":\\s*(#[0-9a-fA-F]{6})"))?.[1];
const luminance=hex=>{
  const rgb=hex.slice(1).match(/../g).map(value=>parseInt(value,16)/255);
  const channels=rgb.map(value=>value<=.04045?value/12.92:((value+.055)/1.055)**2.4);
  return channels[0]*.2126+channels[1]*.7152+channels[2]*.0722;
};
const contrast=(first,second)=>{
  const a=luminance(first),b=luminance(second);
  return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);
};

test("disabled text and control boundaries meet readable contrast in both themes",()=>{
  const darkStart=shell.indexOf(":root{");
  const lightStart=shell.indexOf(":root[data-theme=light]{");
  const dark=shell.slice(darkStart,lightStart);
  const light=shell.slice(lightStart,shell.indexOf("}",lightStart)+1);
  for(const theme of [dark,light]){
    assert.ok(contrast(colorToken(theme,"--omp-disabled-text"),colorToken(theme,"--omp-disabled-bg"))>=4.5);
    assert.ok(contrast(colorToken(theme,"--omp-disabled-border"),colorToken(theme,"--omp-disabled-bg"))>=3);
  }
});

const cssBlock=selector=>{
  const start=shell.lastIndexOf(selector);
  const open=shell.indexOf("{",start);
  const close=shell.indexOf("}",open);
  assert.ok(start>=0&&open>=0&&close>open,selector+" CSS block should exist");
  return shell.slice(open+1,close);
};

test("server rows and details reflow text instead of clipping at enlarged font sizes",()=>{
  assert.ok(shell.includes("grid-template-columns:2rem minmax(0,3.2fr)"));
  assert.match(cssBlock(".omp-name-text{"),/overflow-wrap:anywhere/);
  assert.match(cssBlock(".omp-name-text{"),/white-space:normal/);
  assert.match(cssBlock(".omp-ping-cell,.omp-mode-cell,.omp-players-cell{"),/text-overflow:clip/);
  assert.match(cssBlock(".omp-ping-cell,.omp-mode-cell,.omp-players-cell{"),/white-space:normal/);
  assert.match(cssBlock(".omp-info-player-row span,.omp-info-player-row b,"),/overflow-wrap:anywhere/);
  assert.match(cssBlock(".omp-info-player-row span,.omp-info-player-row b,"),/white-space:normal/);
  assert.ok(shell.includes("max-height:none;"));
  assert.ok(cssBlock(".omp-brand-mark{").includes("width:2.35em;height:2.35em"));
});

test("launcher titlebar and brand mark scale without fixed-size clipping",()=>{
  const glassOverride=shell.lastIndexOf(".omp-titlebar{height:auto;min-height:45px;flex-wrap:wrap}");
  assert.ok(glassOverride>shell.indexOf("@media(max-width:620px)"));
  assert.match(shell,/\.omp-brand-mark\{width:2\.35em;height:2\.35em;font-size:1em/);
  assert.match(shell,/\.omp-brand-text b\{white-space:normal;line-height:1\.15\}/);
});

test("Liquid Glass keeps blur on the titlebar and modal backdrop only",()=>{
  assert.match(shell,/\.omp-titlebar\{[\s\S]*?backdrop-filter:saturate\(160%\) blur\(18px\)/);
  assert.match(shell,/\.omp-modal-backdrop\{[\s\S]*?backdrop-filter:saturate\(150%\) blur\(18px\)/);
  assert.doesNotMatch(shell,/\.omp-server-row\{[^}]*backdrop-filter/);
  assert.doesNotMatch(shell,/\.omp-info-block\{[^}]*backdrop-filter/);
  assert.match(shell,/@media\(prefers-reduced-transparency:reduce\)/);
  assert.match(shell,/@supports not \(backdrop-filter:blur\(1px\)\)/);
});

test("Liquid Glass has paired dark and light materials with readable selection colors",()=>{
  assert.match(shell,/--omp-glass-nav:rgba\(38,43,57,\.72\)/);
  assert.match(shell,/:root\[data-theme=light\]\{[^}]*--omp-glass-nav:rgba\(249,250,255,\.82\)/);
  assert.match(shell,/--omp-glass-selected-text:#fff/);
  assert.match(shell,/--omp-glass-selected-text:#302768/);
  assert.match(shell,/--omp-glass-selected-muted:#f0ecff/);
  assert.match(shell,/--omp-glass-selected-muted:#43387e/);
});

test("navigation docks, content rows and dialogs use distinct material strengths",()=>{
  assert.match(shell,/\.omp-topline\{[^}]*background:var\(--omp-glass-dock\)/);
  assert.match(shell,/\.omp-server-row\{[^}]*background:var\(--omp-glass-row\)/);
  assert.match(shell,/\.omp-modal\{[^}]*background:var\(--omp-glass-strong\)/);
  assert.match(shell,/\.omp-info-block\{[^}]*background:var\(--omp-glass-surface\)/);
});

test("opening the filter popover moves focus into its controls",()=>{
  assert.match(main,/if\(!filterOpen\|\|modal!=="none"\)return;[\s\S]*?#omp-filter-pop button:not\(:disabled\),#omp-filter-pop input:not\(:disabled\)/);
  assert.match(main,/first\?\.focus\(\{preventScroll:true\}\)/);
});

test("changing SPA pages moves focus to the route heading or selected server tab",()=>{
  assert.match(main,/previousPage=useRef<Page>\(page\),pageHeadingRef=useRef<HTMLHeadingElement\|null>\(null\)/);
  assert.match(main,/if\(previous===page\)return;[\s\S]*?pageHeadingRef\.current\?\.focus\(\{preventScroll:true\}\)/);
  assert.match(main,/<h1 ref=\{pageHeadingRef\} tabIndex=\{-1\}>\{pageName\}<\/h1>/);
  assert.match(main,/\.omp-tabs button\[role="tab"\]\[aria-selected="true"\]:not\(:disabled\)/);
});

test("server list arrow navigation resolves tab children and activates the target tab",()=>{
  assert.match(main,/event\.target instanceof HTMLElement\?event\.target\.closest<HTMLButtonElement>\('button\[role="tab"\]'\):null/);
  assert.match(main,/enabled\[next\]\.focus\(\{preventScroll:true\}\);enabled\[next\]\.click\(\)/);
  assert.match(main,/if\(busy\)return;[\s\S]*?const enabled=Array\.from\(event\.currentTarget\.querySelectorAll/);
  assert.match(main,/aria-disabled=\{busy\|\|!tab\.enabled\} tabIndex=\{tabSelected===i\?0:-1\} disabled=\{!tab\.enabled\}/);
  assert.match(main,/onClick=\{\(\)=>\{if\(tab\.enabled&&!busy\)void changeMode\(tab\.id\);\}\}/);
});

test("join nickname and version choices expose pressed state to assistive technology",()=>{
  const panels=read("../src/panels.tsx");
  assert.ok(panels.includes('role="group" aria-label={t("Recent nickname choices"'));
  assert.ok(panels.includes("aria-pressed={nick===n}"));
  assert.ok(panels.includes('role="group" aria-label={t("SA-MP version choices"'));
  assert.ok(panels.includes("aria-pressed={version===v}"));
});

test("settings and workshop choice clusters have accessible group names",()=>{
  const panels=read("../src/panels.tsx");
  const workshop=read("../src/workshop.tsx");
  assert.ok(panels.includes('role="group" aria-label={t("Settings categories"'));
  assert.ok(workshop.includes('role="group" aria-label={t("Mod categories"'));
  assert.ok(workshop.includes('role="group" aria-label={t("Workshop views"'));
});
test("validation and gallery errors use semantic text/background pairs in both themes",()=>{
  const darkStart=shell.indexOf(":root{");
  const lightStart=shell.indexOf(":root[data-theme=light]{");
  const dark=shell.slice(darkStart,lightStart);
  const light=shell.slice(lightStart,shell.indexOf("}",lightStart)+1);
  for(const theme of [dark,light]){
    assert.ok(contrast(colorToken(theme,"--omp-error-text"),colorToken(theme,"--omp-error-bg"))>=4.5);
    assert.ok(contrast(colorToken(theme,"--omp-error-text"),theme===dark?"#202431":"#fafbff")>=4.5);
  }
  assert.match(shell,/\.omp-add-address-help\.invalid\{color:var\(--omp-error-text\)\}/);
  const galleryError=cssBlock(".omp-gallery-message.error{");
  assert.match(galleryError,/border-color:var\(--omp-error-border\)/);
  assert.match(galleryError,/background:var\(--omp-error-bg\)/);
  assert.match(galleryError,/color:var\(--omp-error-text\)/);
});

test("gallery preview status text remains readable on its fixed dark preview surface",()=>{
  assert.match(shell,/\.omp-gallery-preview-image>span\{[^}]*color:#fff/);
  assert.ok(contrast("#ffffff","#111111")>=4.5);
});

test("action hover preserves each action's semantic foreground color",()=>{
  const hover=cssBlock(".omp-action:hover:not(:disabled){");
  assert.match(hover,/filter:brightness\(1\.1\)/);
  assert.doesNotMatch(hover,/color:/);
  assert.match(shell,/\.omp-action\.green\{background:var\(--omp-green\);color:#133425\}/);
  assert.match(shell,/:root\[data-theme=light\] \.omp-action\.green\{color:#fff\}/);
});

test("glass input boundaries retain at least 3:1 contrast in both themes",()=>{
  const darkStart=shell.indexOf(":root{");
  const lightStart=shell.indexOf(":root[data-theme=light]{");
  const dark=shell.slice(darkStart,lightStart);
  const light=shell.slice(lightStart,shell.indexOf("}",lightStart)+1);
  assert.ok(contrast(colorToken(dark,"--omp-control-border"),"#2a303f")>=3);
  assert.ok(contrast(colorToken(light,"--omp-control-border"),"#eff2f9")>=3);
  const fieldRules=shell.slice(shell.lastIndexOf("/* Contrast audit"));
  assert.match(fieldRules,/\.omp-shell \.omp-nickname-field/);
  assert.match(fieldRules,/\.omp-shell \.omp-search/);
  assert.match(fieldRules,/\.omp-shell \.omp-modal input:not\(\[type=checkbox\]\):not\(\[type=range\]\)/);
  assert.match(fieldRules,/\.omp-shell \.omp-subpage \.field>input/);
  assert.match(fieldRules,/border-color:var\(--omp-control-border\)/);
});
test("selected legacy navigation text meets AA contrast in both themes",()=>{
  const editorial=read("../src/editorial.css");
  const darkStart=editorial.indexOf(":root{");
  const lightStart=editorial.indexOf(":root[data-theme=light]{");
  const dark=editorial.slice(darkStart,editorial.indexOf("}",darkStart)+1);
  const light=editorial.slice(lightStart,editorial.indexOf("}",lightStart)+1);
  assert.ok(contrast(colorToken(dark,"--gold-text"),colorToken(dark,"--active"))>=4.5);
  assert.ok(contrast(colorToken(light,"--gold-text"),colorToken(light,"--active"))>=4.5);
  assert.match(editorial,/\.nav-item\.active\{[^}]*color:var\(--gold-text\)/);
  assert.match(editorial,/\.tabs \.chosen,\.chips button\.active\{[^}]*color:var\(--gold-text\)/);
  assert.match(editorial,/\.profile-tags>span\{[^}]*color:var\(--gold-text\)/);
});

test("disabled game-setting selects and ranges remain legible without opacity fading",()=>{
  const editorial=read("../src/editorial.css");
  const disabled=editorial.slice(editorial.lastIndexOf("/* Contrast audit 2026-12-20: disabled game-setting controls"));
  assert.match(disabled,/\.omp-shell \.game-settings select:disabled\{[^}]*opacity:1;[^}]*color:var\(--omp-disabled-text\);[^}]*background:var\(--omp-disabled-bg\);[^}]*border-color:var\(--omp-disabled-border\)/);
  assert.match(disabled,/\.omp-shell \.game-settings input\[type=range\]:disabled\{[^}]*opacity:1;[^}]*accent-color:var\(--omp-disabled-border\)/);
  assert.match(disabled,/cursor:not-allowed/);
});