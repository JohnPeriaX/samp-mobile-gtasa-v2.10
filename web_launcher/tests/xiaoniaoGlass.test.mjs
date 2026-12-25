import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync, readdirSync} from "node:fs";
import ts from "typescript";

const read = path => readFileSync(new URL(path, import.meta.url), "utf8");

async function loadTs(path) {
  const src = read(path).replace(/import\s*\{[^}]*\}\s*from\s*"\.\/store";/,
    "const storeGetJson=async()=>null,storeSetJson=async()=>{},storeRemove=async()=>{};");
  const js = ts.transpileModule(src, {compilerOptions: {target: ts.ScriptTarget.ES2020, module: ts.ModuleKind.ESNext}}).outputText;
  return import("data:text/javascript;base64," + Buffer.from(js).toString("base64"));
}

const music = await loadTs("../src/xiaoniao/music.ts");
const wallpaper = await loadTs("../src/xiaoniao/wallpaper.ts");

test("music: current track wraps around the playlist", () => {
  const state = {tracks: [{id: "a", name: "A", src: "x"}, {id: "b", name: "B", src: "y"}], index: 0, volume: 0.5, loop: false};
  assert.equal(music.currentTrack(state).id, "a");
  assert.equal(music.currentTrack({...state, index: 5}).id, "b");
  assert.equal(music.currentTrack({...state, index: -1}).id, "b");
  assert.equal(music.currentTrack({...state, tracks: []}), null);
});

test("music: next index wraps in both directions", () => {
  const state = {tracks: [{id: "a"}, {id: "b"}, {id: "c"}], index: 0, volume: 0.5, loop: false};
  assert.equal(music.nextIndex(state, 1), 1);
  assert.equal(music.nextIndex(state, -1), 2);
  assert.equal(music.nextIndex({...state, index: 2}, 1), 0);
  assert.equal(music.nextIndex({...state, tracks: []}, 1), 0);
});

test("music: track ids are stable for the same name and size", () => {
  assert.equal(music.trackId("song.mp3", 1234), music.trackId("song.mp3", 1234));
  assert.notEqual(music.trackId("song.mp3", 1234), music.trackId("song.mp3", 1235));
});

test("music: persisted state is validated before use", () => {
  assert.equal(music.isMusicState({tracks: [], index: 0, volume: 0.7, loop: false}), true);
  assert.equal(music.isMusicState({tracks: "nope", index: 0, volume: 0.7, loop: false}), false);
  assert.equal(music.isMusicState(null), false);
  assert.equal(music.isMusicState({tracks: [], index: 0}), false);
});

test("wallpaper: only image and video files are accepted", () => {
  assert.equal(wallpaper.kindForFile({type: "image/png"}), "image");
  assert.equal(wallpaper.kindForFile({type: "video/mp4"}), "video");
  assert.equal(wallpaper.kindForFile({type: "application/zip"}), null);
  assert.equal(wallpaper.kindForFile({type: ""}), null);
});

test("wallpaper: persisted descriptor is validated", () => {
  assert.equal(wallpaper.isWallpaper({kind: "image", src: "data:x", name: "a", dim: 20}), true);
  assert.equal(wallpaper.isWallpaper({kind: "none", src: "", name: "", dim: 0}), true);
  assert.equal(wallpaper.isWallpaper({kind: "html", src: "x", name: "a", dim: 0}), false);
  assert.equal(wallpaper.isWallpaper({kind: "image", src: "x", name: "a"}), false);
});

test("glass shell never uses inline style attributes (blocked by page CSP)", () => {
  const dir = new URL("../src/xiaoniao/", import.meta.url);
  const files = ["XiaoNiaoShell.tsx", "TopStatusBar.tsx", "SidebarRail.tsx", "MusicPlayerWidget.tsx", "primitives.tsx",
    ...readdirSync(new URL("screens/", dir)).filter(f => f.endsWith(".tsx")).map(f => "screens/" + f)];
  for (const file of files) {
    const src = readFileSync(new URL(file, dir), "utf8");
    assert.doesNotMatch(src, /style=\{\{/, file + " uses an inline style attribute");
  }
});

test("nested glass surfaces drop backdrop-filter so WebView does not drop rows until repaint", () => {
  const tokens = read("../src/xiaoniao/tokens.css");
  assert.match(tokens, /\.xn-glass \.xn-glass,[\s\S]*?backdrop-filter:none/);
  assert.match(tokens, /\.xn-modal-body \.xn-glass/);
  const css = read("../src/xiaoniao/glass.css");
  const backdrop = css.match(/\.xn-modal-backdrop\{[^}]*\}/)?.[0] ?? "";
  assert.doesNotMatch(backdrop, /backdrop-filter/, "modal backdrop must not blur: the modal shell inside it already does");
});

test("settings footer stays pinned while the settings list scrolls", () => {
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-settings-foot\{[^}]*position:sticky/);
});

test("glass shell stylesheet is scoped and keeps the frosted surface tokens", () => {
  const css = read("../src/xiaoniao/tokens.css");
  assert.match(css, /--xn-accent:#6C5CE7/);
  assert.match(css, /--xn-ok:#10B981/);
  assert.match(css, /--xn-danger:#EF4444/);
  assert.match(css, /--xn-glass-1:rgba\(255,249,235,\.92\)/);
  assert.match(css, /backdrop-filter:blur\(/);
  assert.match(css, /prefers-reduced-transparency/);
  assert.match(css, /prefers-reduced-motion/);
});

test("shell entry points at the glass launcher and keeps legacy styles loaded for reused panels", () => {
  const html = read("../index.html");
  assert.match(html, /src="\/src\/xiaoniao\/main\.tsx"/);
  const entry = read("../src/xiaoniao/main.tsx");
  assert.match(entry, /import "\.\.\/style\.css"/);
  assert.match(entry, /import "\.\.\/launcher-shell\.css"/);
});

test("native bridge registers the shell store, music picker and save slot methods", () => {
  const activity = read("../../app/src/main/java/com/sampmobile/launcher/web/WebLauncherActivity.java");
  for (const method of ["store.get", "store.set", "store.remove", "blob.get", "blob.set", "blob.remove", "music.pick", "saves.list", "saves.import", "saves.export", "saves.delete"]) {
    assert.match(activity, new RegExp('"' + method.replace(".", "\\.") + '"\\.equals\\(method\\)'), method);
  }
  assert.match(activity, /PICK_MUSIC=713,PICK_SAVE=714/);
});

test("legacy panels are embedded inside an .omp-subpage ancestor so their styles resolve", () => {
  const tools = read("../src/xiaoniao/screens/ToolsScreen.tsx");
  assert.match(tools, /className="omp-subpage xn-legacy-embed"/);
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-legacy-embed \.toggle\{/);
  assert.match(css, /\.xn-legacy-embed \.section-heading\.top\{display:none\}/);
});

test("hardware Back closes a modal, then hides the panel, then minimizes", () => {
  const shell = read("../src/xiaoniao/XiaoNiaoShell.tsx");
  assert.match(shell, /window\.__launcherBack=\(\)=>\{/);
  assert.match(shell, /if\(modal!=="none"\)\{setModal\("none"\);return;\}/);
  assert.match(shell, /if\(panelOpen\)\{setPanelOpen\(false\);return;\}/);
  assert.match(shell, /request\("ui\.minimize"\)/);
});

test("large wallpaper and music payloads use the blob store, not the 512 KB key-value store", () => {
  const wallpaper = read("../src/xiaoniao/wallpaper.ts");
  const music = read("../src/xiaoniao/music.ts");
  assert.match(wallpaper, /from "\.\/store"/);
  assert.match(wallpaper, /blobGetJson|blobSetJson|blobRemove/);
  assert.doesNotMatch(wallpaper, /storeGetJson|storeSetJson|storeRemove/);
  assert.match(music, /blobGetJson|blobSetJson/);
  assert.doesNotMatch(music, /storeGetJson|storeSetJson/);
});

test("every settings group is reachable from a settings tab", () => {
  const screen = read("../src/xiaoniao/screens/SettingsScreen.tsx");
  const settings = read("../src/gameSettings.ts");
  const groups = [...settings.matchAll(/\{name:\["([A-Za-z]+)"[^\]]*\],items:\[/g)].map(m => m[1]);
  for (const group of groups) {
    assert.match(screen, new RegExp('"' + group + '"'), "settings group not reachable: " + group);
  }
});

test("storage ring percentage snaps to a class that exists in the stylesheet", () => {
  const files = read("../src/xiaoniao/screens/FilesScreen.tsx");
  assert.match(files, /Math\.round\(\(used\/\(used\+free\)\)\*20\)\*5/);
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-pct-100\{--xn-pct:100%\}/);
});

test("join and add dialogs portal to the shell root instead of staying inside a blurred panel", () => {
  const primitives = read("../src/xiaoniao/primitives.tsx");
  const screen = read("../src/xiaoniao/screens/MultiplayerScreen.tsx");
  assert.match(primitives, /createPortal\(children,host\)/);
  assert.match(primitives, /querySelector\("\.xn-root"\)/);
  assert.match(screen, /import \{ModalPortal\} from "\.\.\/primitives"/);
  assert.equal((screen.match(/<ModalPortal\b/g) || []).length, 2, "both add and join dialogs must be portaled");
});

test("join dialog embeds ProfilePanel with compact glass styles and drops its duplicate heading", () => {
  const screen = read("../src/xiaoniao/screens/MultiplayerScreen.tsx");
  const css = read("../src/xiaoniao/glass.css");
  const panels = read("../src/panels.tsx");
  assert.match(screen, /className="xn-legacy-embed xn-join-embed"/);
  assert.match(css, /\.xn-join-embed>\s*\.content\.panel-page\{[^}]*padding:0/);
  assert.match(css, /\.xn-join-embed \.form-card\{[^}]*background:transparent/);
  assert.match(css, /\.xn-join-embed \.form-actions \.primary\{[^}]*min-height:var\(--xn-tap\)/);
  assert.match(css, /\.xn-legacy-embed \.section-heading\.top\{display:none\}/);
  assert.match(panels, /querySelector<HTMLElement>\("\.omp-join-modal, \.xn-modal"\)/);
});

test("CSP allows data: media for wallpaper video and local music playback", () => {
  const html = read("../index.html");
  const activity = read("../../app/src/main/java/com/sampmobile/launcher/web/WebLauncherActivity.java");
  for (const [name, src] of [["index.html", html], ["WebLauncherActivity.java", activity]]) {
    assert.match(src, /media-src 'self' data:/, name + " CSP must allow data: media");
    assert.match(src, /img-src 'self' data:/, name + " CSP must keep data: images");
  }
});

test("footer keeps music and gallery outside the stage and compact details remain reachable", () => {
  const shell = read("../src/xiaoniao/XiaoNiaoShell.tsx");
  const css = read("../src/xiaoniao/glass.css");
  assert.match(shell, /id="xn-active-panel" className="xn-stage" hidden=\{!panelOpen\}/);
  assert.match(shell, /aria-controls="xn-active-panel"\s+aria-expanded=\{panelOpen\}/);
  assert.match(shell, /className="xn-footer">\s*<MusicPlayerWidget/);
  assert.match(css, /\.xn-stage\[hidden\]\{display:none\}/);
  assert.match(css, /\.xn-footer\{[^}]*flex:none/);
  assert.match(css, /@media \(max-width:880px\)\{[\s\S]*?\.xn-detail\[data-selected="false"\]\{display:none\}/);
  assert.match(css, /@media \(max-height:480px\)\{[\s\S]*?\.xn-rail\{[^}]*overflow-y:auto/);
});

test("wallpaper preset resolves the bundled asset URL instead of a hand-written path", () => {
  const wallpaper = read("../src/xiaoniao/wallpaper.ts");
  assert.match(wallpaper, /new URL\("\.\.\/assets\/launcher-city\.webp", import\.meta\.url\)/);
  assert.doesNotMatch(wallpaper, /src: "\.\/assets\/launcher-city\.webp"/);
});

test("destructive save actions ask for confirmation before deleting or overwriting", () => {
  const screen = read("../src/xiaoniao/screens/SingleplayerScreen.tsx");
  assert.match(screen, /role="alertdialog"/);
  assert.match(screen, /onClick=\{\(\)=>setConfirm\(\{slot:slot\.slot,op:"delete"\}\)\}/);
  assert.match(screen, /op==="delete"\?"saves\.delete":"saves\.import"/);
});

test("settings modal cannot be dismissed with unsaved edits from close or backdrop", () => {
  const screen = read("../src/xiaoniao/screens/SettingsScreen.tsx");
  assert.match(screen, /const closeBlocked=busy\|\|dirty;/);
  assert.match(screen, /disabled=\{closeBlocked\}/);
  assert.match(screen, /if\(e\.target===e\.currentTarget&&!closeBlocked\)onClose\(\)/);
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-settings-foot\{[^}]*background:linear-gradient\(180deg,#FFF9EC,#F0E3CB\)/);
  assert.match(css, /\.xn-modal-close:disabled\{opacity:\.45/);
});

test("tools subpages show the panel subtitle and hide the duplicate diagnostics title", () => {
  const tools = read("../src/xiaoniao/screens/ToolsScreen.tsx");
  const css = read("../src/xiaoniao/glass.css");
  assert.match(tools, /items\.find\(item=>item\.id===tool\)\?\.hint/);
  assert.match(css, /\.xn-legacy-embed \.omp-diagnostics-toolbar>div\{display:none\}/);
});

test("multiplayer tab highlight matches native mode ids (Regional=1, Internet=2)", () => {
  const screen = read("../src/xiaoniao/screens/MultiplayerScreen.tsx");
  assert.match(screen, /const tabSelected=mode===0\|\|mode===1\|\|mode===2\|\|mode===3\?mode:0;/);
  assert.match(screen, /\{id:2,label:t\("Internet"/);
  assert.match(screen, /\{id:1,label:t\("Regional"/);
});

test("top status bar reflects offline state in text, not only the icon", () => {
  const bar = read("../src/xiaoniao/TopStatusBar.tsx");
  assert.match(bar, /<span>\{online\?"Online":"Offline"\}<\/span>/);
});

test("glass.css loads after legacy stylesheets and styles JPatch header copy", () => {
  const main = read("../src/xiaoniao/main.tsx");
  const style = main.indexOf('import "../style.css"');
  const shell = main.indexOf('import "../launcher-shell.css"');
  const glass = main.indexOf('import "./glass.css"');
  assert.ok(style >= 0 && shell >= 0 && glass > style && glass > shell, "glass.css must be imported after legacy CSS");
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-legacy-embed \.jpatch-master-copy\{display:grid;gap:5px;min-width:0\}/);
});

test("legacy embed neutralizes Tailwind .outline collision and styles AML name input", () => {
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /\.xn-legacy-embed \.outline,\.xn-legacy-embed \.icon-btn\{[^}]*outline:none\}/);
  assert.match(css, /\.xn-legacy-embed \.aml-name\{[^}]*min-height:40px[^}]*max-width:60%/);
});

test("compact modal settings footer matches compact body padding without horizontal overflow", () => {
  const css = read("../src/xiaoniao/glass.css");
  assert.match(css, /@media \(max-height:480px\)\{[\s\S]*?\.xn-settings-foot\{bottom:-14px;margin:0 -16px -14px;padding:10px 16px 14px\}/);
});

const encodingFont = await loadTs("../src/xiaoniao/encodingFont.ts");

test("server encoding maps to the matching in-game font (same table as native/Java)", () => {
  assert.equal(encodingFont.fontForEncoding("GBK"), "chinese");
  assert.equal(encodingFont.fontForEncoding("UTF-8"), "arial_bold");
  assert.equal(encodingFont.fontForEncoding("BIG5"), "chinese_traditional");
  assert.equal(encodingFont.fontForEncoding("CP1251"), "arial_bold");
  assert.equal(encodingFont.fontForEncoding("CP874"), "thai");
  assert.equal(encodingFont.fontForEncoding("TIS-620"), "thai");
  assert.equal(encodingFont.fontForEncoding("gb2312"), "chinese");
  assert.equal(encodingFont.fontForEncoding("windows-874"), "thai");
  assert.equal(encodingFont.fontForEncoding("nonsense"), "chinese");
});

test("font follows encoding changes and custom font stays custom", () => {
  assert.equal(encodingFont.fontAfterEncodingChange("chinese", "CP874"), "thai");
  assert.equal(encodingFont.fontAfterEncodingChange("chinese", "TIS-620"), "thai");
  assert.equal(encodingFont.fontAfterEncodingChange("thai", "BIG5"), "chinese_traditional");
  assert.equal(encodingFont.fontAfterEncodingChange("thai", "UTF-8"), "arial_bold");
  assert.equal(encodingFont.fontAfterEncodingChange("thai", "GBK"), "chinese");
  assert.equal(encodingFont.fontAfterEncodingChange("custom", "CP874"), "custom");
  assert.equal(encodingFont.effectiveFont("CP874", "custom"), "custom");
  assert.equal(encodingFont.effectiveFont("CP874", "chinese"), "thai");
  assert.equal(encodingFont.isCustomFont("CUSTOM"), true);
  assert.equal(encodingFont.isCustomFont("thai"), false);
});

test("every encoding profile has a preview sample and a matching font label", () => {
  for (const id of ["GBK", "UTF-8", "BIG5", "CP1251", "CP874", "TIS-620"]) {
    const profile = encodingFont.encodingProfile(id);
    assert.equal(profile.id, id);
    assert.ok(profile.sample.length > 4, id + " needs a preview sample");
    assert.ok(encodingFont.fontName(profile.font, "th").length > 0, id + " needs a Thai font label");
    assert.ok(encodingFont.fontName(profile.font, "en").length > 0, id + " needs an English font label");
  }
});

test("appearance tab renders the linked encoding/font card with live preview and auto-sync", () => {
  const screen = read("../src/xiaoniao/screens/SettingsScreen.tsx");
  assert.match(screen, /className="xn-card xn-glass xn-enc-card"/);
  assert.match(screen, /data-font=\{activeFont\}/);
  assert.match(screen, /applyEncoding/);
  assert.match(screen, /fontAfterEncodingChange\(old\.font_family,nextEncoding\)/);
  assert.match(screen, /setSavedEncoding\(charsetChanged\)/);
  assert.match(screen, /onApplied\?\.\(\{charsetChanged:true/);
  assert.match(screen, /value=\{customFont\?"custom":"auto"\}/);
  const css = read("../src/xiaoniao/glass.css");
  for (const font of ["thai", "chinese", "chinese_traditional", "arial_bold", "custom"]) {
    assert.match(css, new RegExp('\\.xn-font-sample\\[data-font="' + font + '"\\]\\{font-family:'), "preview stack for " + font);
  }
  assert.match(css, /\.xn-modal \.xn-enc-field select\{[^}]*min-height:var\(--xn-tap\)/);
});

test("encoding change bumps a refresh key that reloads the multiplayer snapshot without restarting", () => {
  const shell = read("../src/xiaoniao/XiaoNiaoShell.tsx");
  assert.match(shell, /const \[encodingRev,setEncodingRev\]=useState\(0\)/);
  assert.match(shell, /onApplied=\{info=>\{if\(info\.charsetChanged\)setEncodingRev\(v=>v\+1\);\}\}/);
  assert.match(shell, /<MultiplayerScreen t=\{t\} refreshKey=\{encodingRev\}/);
  const screen = read("../src/xiaoniao/screens/MultiplayerScreen.tsx");
  assert.match(screen, /refreshSeen\.current===refreshKey/);
  assert.match(screen, /load\("snapshot",\{offset:offsetRef\.current\}\)/);
  assert.match(screen, /\[selected,snapshot\?\.mode,snapshot\?\.offset,refreshKey\]/);
});

test("native bridge re-decodes the server list right after settings.save changes the charset", () => {
  const activity = read("../../app/src/main/java/com/sampmobile/launcher/web/WebLauncherActivity.java");
  assert.match(activity, /savedSettings\?"settings\.save"\.equals\(method\)|final boolean savedSettings="settings\.save"\.equals\(method\)/);
  assert.match(activity, /if\(savedSettings\)host\.webOnSettingsSaved\(\)/);
  const service = read("../../app/src/main/java/com/sampmobile/launcher/web/WebServerService.java");
  assert.match(service, /public boolean webOnSettingsSaved\(\)/);
  assert.match(service, /repository\.onEncodingChanged\(\)/);
  const repo = read("../../app/src/main/java/com/sampmobile/launcher/web/WebServerRepository.java");
  assert.match(repo, /void onEncodingChanged\(\)/);
  assert.match(repo, /ServerListFetcher\.invalidateDirectoryCache\(\)/);
  const prefs = read("../../app/src/main/java/com/sampmobile/launcher/web/WebPreferences.java");
  assert.match(prefs, /checked\.containsKey\("charset"\)&&!checked\.containsKey\("font_family"\)/);
  assert.match(prefs, /EncodingFontPolicy\.fontForCharset/);
});

test("encoding and font rows live only in the linked appearance card, not duplicated in Controls", () => {
  const screen = read("../src/xiaoniao/screens/SettingsScreen.tsx");
  assert.match(screen, /ENCODING_KEYS=new Set\(\["charset","font_family"\]\)/);
  assert.match(screen, /items:g\.items\.filter\(\(\[key\]\)=>!ENCODING_KEYS\.has\(key\)\)/);
  assert.match(screen, /aria-live="polite"><Type/);
});

const accents = await loadTs("../src/xiaoniao/accents.ts");

test("accent themes: twelve ids, gold default and localised names", () => {
  assert.equal(accents.ACCENTS.length, 12);
  assert.equal(accents.DEFAULT_ACCENT, "gold");
  assert.equal(accents.isAccentId("cyan"), true);
  assert.equal(accents.isAccentId("neon"), false);
  assert.equal(accents.accentName("lavender", "th"), "ลาเวนเดอร์");
  assert.equal(accents.accentName("lavender", "zh"), "薰衣草");
  assert.equal(accents.accentName("gold", "en"), "Classic Gold");
  const tokens = read("../src/xiaoniao/tokens.css");
  for (const a of accents.ACCENTS) {
    assert.match(tokens, new RegExp('\\.xn-root\\[data-accent="' + a.id + '"\\]\\{--xn-accent:#'), "accent vars for " + a.id);
  }
});

test("appearance tab offers real accent themes and wallpaper controls", () => {
  const screen = read("../src/xiaoniao/screens/SettingsScreen.tsx");
  assert.match(screen, /className="xn-swatch-grid"/);
  assert.match(screen, /aria-pressed=\{accent===a\.id\}/);
  assert.match(screen, /onClick=\{\(\)=>onAccentChange\?\.\(a\.id\)\}/);
  assert.match(screen, /data-dot=\{a\.id\}/);
  assert.match(screen, /onOpenWallpaper\?\.\(\)/);
  assert.match(screen, /onApplyWallpaper\?\.\(\{kind:"none",src:"",name:"",dim:0\}\)/);
  assert.match(screen, /className="xn-seg-wrap"/);
  const css = read("../src/xiaoniao/glass.css");
  for (const a of accents.ACCENTS) {
    assert.match(css, new RegExp('\\.xn-swatch i\\[data-dot="' + a.id + '"\\]\\{background:#'), "swatch dot for " + a.id);
  }
  assert.match(css, /\.xn-swatch\[aria-pressed="true"\]\{[^}]*border-color:var\(--xn-accent-line\)/);
  assert.match(css, /\.xn-modal select\{appearance:none/);
});

test("shell persists the accent theme, adds the gallery tile and shows toasts", () => {
  const shell = read("../src/xiaoniao/XiaoNiaoShell.tsx");
  assert.match(shell, /data-accent=\{accent\}/);
  assert.match(shell, /storeGetJson<\{online\?:boolean;accent\?:string\}>/);
  assert.match(shell, /const changeAccent=\(next:AccentId\)=>\{setAccent\(next\);savePrefs\(online,next\);\}/);
  assert.match(shell, /className="xn-album-tile xn-glass"/);
  assert.match(shell, /setToolsRequest\(\{tool:"gallery",n:Date\.now\(\)\}\)/);
  assert.match(shell, /className=\{"xn-toast "\+toast\.tone\}/);
  assert.match(shell, /<SettingsScreen t=\{t\} lang=\{language as "en"\|"th"\|"zh"\} onDirty=\{setBusy\} onClose=\{closeSettings\}/);
  assert.match(shell, /onApplied=\{info=>\{if\(info\.charsetChanged\)setEncodingRev\(v=>v\+1\);\}\}/);
});

test("redesigned panels keep their structural hooks (singleplayer master-detail, community two columns, wallpaper rows)", () => {
  const single = read("../src/xiaoniao/screens/SingleplayerScreen.tsx");
  assert.match(single, /className="xn-sp-grid"/);
  assert.match(single, /role="tablist" aria-label="Singleplayer mode"/);
  assert.match(single, /onClick=\{\(\)=>setConfirm\(\{slot:slot\.slot,op:"delete"\}\)\}/);
  const community = read("../src/xiaoniao/screens/CommunityScreen.tsx");
  assert.match(community, /className="xn-community-body"/);
  assert.match(community, /xn-ring xn-ring-pct xn-pct-/);
  assert.match(community, /request<StorageReport>\("data\.report",\{edition:"LITE"\}\)/);
  const studio = read("../src/xiaoniao/screens/WallpaperStudio.tsx");
  assert.match(studio, /className="xn-wp-rows"/);
  assert.match(studio, /className="xn-wp-active"/);
  const multi = read("../src/xiaoniao/screens/MultiplayerScreen.tsx");
  assert.match(multi, /className="xn-panel-body xn-mp-body"/);
  assert.match(multi, /className="xn-detail-avatar"/);
  assert.match(multi, /setDetailTab\("rules"\)/);
  const bar = read("../src/xiaoniao/TopStatusBar.tsx");
  assert.match(bar, /<span>\{online\?"Online":"Offline"\}<\/span>/);
  assert.match(bar, /export function formatWhen/);
});
