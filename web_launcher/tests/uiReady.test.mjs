import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";

const main=readFileSync(new URL("../src/main.tsx",import.meta.url),"utf8");
const native=readFileSync(new URL("../../app/src/main/java/com/sampmobile/launcher/web/WebLauncherActivity.java",import.meta.url),"utf8");

test("React acknowledges native WebView readiness after the first server snapshot",()=>{
  assert.match(main,/const readySent=useRef\(false\)/);
  assert.match(main,/if\(!snapshot\|\|readySent\.current\)return/);
  assert.match(main,/request\("ui\.ready"\)\.catch\(\(\)=>\{readySent\.current=false;\}\)/);
  assert.match(native,/if\("ui\.ready"\.equals\(method\)\)/);
  assert.match(native,/web\.postVisualStateCallback/);
});
