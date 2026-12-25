import {useEffect, useMemo, useRef, useState} from "react";
import {Check, ChevronRight, Image as ImageIcon, Languages, RotateCcw, Sparkles, Type, Video} from "lucide-react";
import {request} from "../../bridge";
import type {Translate} from "../../panels";
import {groups, presets, matches, changes, dependentDisabled, type SettingReport, type Values} from "../../gameSettings";
import {
  effectiveFont, encodingProfile, fontAfterEncodingChange, fontForEncoding, fontName, isCustomFont, localized,
  type Lang,
} from "../encodingFont";
import {ACCENTS, DEFAULT_ACCENT, accentName, type AccentId} from "../accents";
import type {Wallpaper} from "../wallpaper";

type TabKey="display"|"appearance"|"camera"|"controls"|"audio";

/* Every group in gameSettings.groups must be reachable from exactly one tab. */
const TAB_GROUPS:Record<TabKey,string[]> = {
  display:["Graphics"],
  appearance:["Interface","Chat"],
  camera:["Camera"],
  controls:["Gameplay"],
  audio:["Audio"],
};

/* Rendered by the linked "Server language & font" card in Appearance instead of a plain row. */
const ENCODING_KEYS=new Set(["charset","font_family"]);

const GROUP_TITLES:Record<string,[string,string,string]> = {
  Graphics:["Graphics","กราฟิก","画面"],
  Interface:["Interface","อินเทอร์เฟซ","界面"],
  Chat:["Chat","แชต","聊天"],
  Camera:["Camera","กล้อง","镜头"],
  Gameplay:["Gameplay","การควบคุม","操控"],
  Audio:["Audio","เสียง","音频"],
};

export function SettingsScreen({t,lang="en",onDirty,onClose,onApplied,accent=DEFAULT_ACCENT,onAccentChange,wallpaper,onApplyWallpaper,onOpenWallpaper}:{
  t:Translate;lang?:Lang;onDirty:(dirty:boolean)=>void;onClose:()=>void;
  onApplied?:(info:{charsetChanged:boolean;charset:string})=>void;
  accent?:AccentId;onAccentChange?:(next:AccentId)=>void;
  wallpaper?:Wallpaper;onApplyWallpaper?:(next:Wallpaper)=>void;onOpenWallpaper?:()=>void;
}){
  const [report,setReport]=useState<SettingReport|null>(null);
  const [draft,setDraft]=useState<Values>({});
  const [tab,setTab]=useState<TabKey>("display");
  const [busy,setBusy]=useState(true);
  const [error,setError]=useState("");
  const [saved,setSaved]=useState(false);
  const [savedEncoding,setSavedEncoding]=useState(false);
  const [toast,setToast]=useState("");
  const toastTimer=useRef(0);

  useEffect(()=>{
    let active=true;setBusy(true);setError("");
    request<SettingReport>("settings").then(r=>{if(active){setReport(r);setDraft(r.values);}})
      .catch(e=>{if(active)setError(e instanceof Error?e.message:"Unavailable");})
      .finally(()=>{if(active)setBusy(false);});
    return()=>{active=false;};
  },[]);
  useEffect(()=>()=>window.clearTimeout(toastTimer.current),[]);

  const showToast=(text:string)=>{
    window.clearTimeout(toastTimer.current);
    setToast(text);
    toastTimer.current=window.setTimeout(()=>setToast(""),2300);
  };

  const diff=changes(report?.values??{},draft);
  const dirty=Object.keys(diff.values).length>0;
  const closeBlocked=busy||dirty;
  useEffect(()=>{onDirty(dirty||busy);return()=>onDirty(false);},[dirty,busy,onDirty]);

  const save=async()=>{
    if(!dirty||busy)return;
    setBusy(true);setError("");
    try{
      const next=await request<SettingReport>("settings.save",diff);
      const charsetChanged=typeof diff.values.charset==="string";
      setReport(next);setDraft(next.values);setSaved(true);setSavedEncoding(charsetChanged);
      showToast(charsetChanged
        ?t("Server encoding applied","ใช้การเข้ารหัสเซิร์ฟเวอร์แล้ว","已应用服务器编码")
        :t("Settings saved","บันทึกการตั้งค่าแล้ว","设置已保存"));
      if(charsetChanged)onApplied?.({charsetChanged:true,charset:String(next.values.charset??"")});
    }
    catch(e){setError(e instanceof Error?e.message:"Unavailable");}
    finally{setBusy(false);}
  };

  const apply=(v:Values)=>{setDraft(old=>({...old,...v}));setSaved(false);setSavedEncoding(false);};
  /* Picking an encoding moves the font with it (custom fonts are kept). */
  const applyEncoding=(nextEncoding:string)=>{
    setDraft(old=>{
      const charset=String(old.charset??report?.values?.charset??"GBK");
      if(charset===nextEncoding&&effectiveFont(nextEncoding,old.font_family)===old.font_family)return old;
      return {...old,charset:nextEncoding,font_family:fontAfterEncodingChange(old.font_family,nextEncoding)};
    });
    setSaved(false);setSavedEncoding(false);
  };
  const applyFontMode=(mode:string)=>{
    setDraft(old=>({...old,font_family:mode==="custom"?"custom":fontForEncoding(old.charset)}));
    setSaved(false);setSavedEncoding(false);
  };
  const discard=()=>{setDraft(report?.values??{});setSaved(false);setSavedEncoding(false);setError("");};

  const charset=String(draft.charset??report?.values?.charset??"GBK");
  const storedFont=String(draft.font_family??report?.values?.font_family??"chinese");
  const customFont=isCustomFont(storedFont);
  const activeFont=effectiveFont(charset,storedFont);
  const profile=encodingProfile(charset);
  const charsetOptions=report?.options?.charset??[];
  const activeGroups=useMemo(()=>groups
    .filter(g=>TAB_GROUPS[tab].includes(g.name[0]))
    .map(g=>({...g,items:g.items.filter(([key])=>!ENCODING_KEYS.has(key))})), [tab]);

  const wpLabel=!wallpaper||wallpaper.kind==="none"
    ?t("Default gradient","ค่าเริ่มต้น","默认渐变")
    :(wallpaper.kind==="video"?t("Video","วิดีโอ","视频"):t("Image","รูปภาพ","图片"))+(wallpaper.name?" · "+wallpaper.name:"");

  return <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget&&!closeBlocked)onClose();}}>
    <section className="xn-modal xn-glass-strong wide" role="dialog" aria-modal="true" aria-labelledby="xn-settings-title">
      <h2 id="xn-settings-title" className="xn-sr-only">{t("Settings","ตั้งค่า","设置")}</h2>
      <header className="xn-modal-head xn-settings-head">
        <nav className="xn-tabs" role="tablist" aria-label="Settings sections">
          {([["display",t("Display","การแสดงผล","显示")],["appearance",t("Appearance","รูปลักษณ์","外观")],["camera",t("Camera","กล้อง","镜头")],["controls",t("Controls","การควบคุม","控制")],["audio",t("Audio","เสียง","音频")]] as [TabKey,string][]).map(([key,label])=>
            <button key={key} type="button" role="tab" aria-selected={tab===key} disabled={busy}
              className={"xn-tab "+(tab===key?"active":"")} onClick={()=>setTab(key)}>{label}</button>)}
        </nav>
        <div className="xn-row">
          <button type="button" className="xn-icon-btn" aria-label={t("Reset changes","รีเซ็ตการแก้ไข","重置更改")} title={t("Reset changes","รีเซ็ตการแก้ไข","重置更改")}
            disabled={!dirty||busy} onClick={discard}><RotateCcw size={16}/></button>
          <button type="button" className="xn-modal-close" aria-label="Close" disabled={closeBlocked} title={dirty?t("Save or discard changes first","กดบันทึกหรือทิ้งการเปลี่ยนแปลงก่อน","请先保存或放弃更改"):undefined} onClick={onClose}>×</button>
        </div>
      </header>
      <div className="xn-modal-body">
        {error&&<div role="alert" className="xn-badge bad xn-alert-row">{error}</div>}

        {tab==="display"&&<>
          <div className="xn-sec-head">{t("Graphics preset","ภาพกราฟิกสำเร็จรูป","画质预设")}</div>
          <div className="xn-seg-wrap" role="group" aria-label="Graphics presets">
            {presets.map(p=><button key={p.name[0]} type="button" disabled={busy} aria-pressed={matches(draft,p.values)}
              className={"xn-tab xn-seg-btn "+(matches(draft,p.values)?"active":"")} onClick={()=>apply(p.values)}>{t(p.name[0],p.name[1],p.name[2])}</button>)}
          </div>
        </>}

        {busy&&!report&&<div className="xn-empty" role="status" aria-live="polite">{t("Loading settings…","กำลังโหลดการตั้งค่า…","正在加载设置…")}</div>}

        {report&&tab==="appearance"&&<>
          <div className="xn-card xn-glass xn-enc-card" role="group" aria-labelledby="xn-enc-title">
            <div className="xn-enc-head">
              <span className="xn-enc-icon" aria-hidden="true"><Languages size={17}/></span>
              <div className="xn-enc-copy">
                <h3 id="xn-enc-title">{t("Server language & font","ภาษาเซิร์ฟเวอร์และฟอนต์","服务器语言与字体")}</h3>
                <p>{t("Changing the encoding re-decodes the server list right away and switches the in-game font to match.","เปลี่ยนการเข้ารหัสแล้วรายชื่อเซิร์ฟเวอร์จะถอดรหัสใหม่ทันที และฟอนต์ในเกมจะเปลี่ยนให้ตรงกันอัตโนมัติ","更改编码后会立即重新解码服务器列表，并自动切换匹配的游戏字体。")}</p>
              </div>
            </div>
            <div className="xn-enc-grid">
              <label className="xn-enc-field">
                <span className="xn-enc-label">{t("Server encoding","การเข้ารหัสเซิร์ฟเวอร์","服务器编码")}</span>
                <select aria-label={t("Server encoding","การเข้ารหัสเซิร์ฟเวอร์","服务器编码")} value={charset} disabled={busy}
                  onChange={e=>applyEncoding(e.target.value)}>
                  {!charsetOptions.some(o=>String(o.value)===charset)&&<option disabled value={charset}>{charset}</option>}
                  {charsetOptions.map(o=><option key={String(o.value)} value={String(o.value)}>{o.label}</option>)}
                </select>
                <small>{localized(profile.script,lang)}</small>
              </label>
              <label className="xn-enc-field">
                <span className="xn-enc-label">{t("Game font","ฟอนต์ในเกม","游戏字体")}</span>
                <select aria-label={t("Game font","ฟอนต์ในเกม","游戏字体")} value={customFont?"custom":"auto"} disabled={busy}
                  onChange={e=>applyFontMode(e.target.value)}>
                  <option value="auto">{t("Auto","อัตโนมัติ","自动")} · {fontName(profile.font,lang)}</option>
                  <option value="custom">{t("Custom (custom.ttf)","กำหนดเอง (custom.ttf)","自定义 (custom.ttf)")}</option>
                </select>
                <small>{customFont
                  ?t("Using SAMP/fonts/custom.ttf","ใช้ไฟล์ SAMP/fonts/custom.ttf","使用 SAMP/fonts/custom.ttf")
                  :t("Follows the server encoding","เปลี่ยนตามการเข้ารหัสเซิร์ฟเวอร์","跟随服务器编码")}</small>
              </label>
            </div>
            <div className="xn-enc-preview">
              <div className="xn-enc-preview-top">
                <span className="xn-enc-route" aria-live="polite"><Type size={13} aria-hidden="true"/>{charset}<span aria-hidden="true">→</span>{fontName(activeFont,lang)}</span>
                <span className="xn-badge ok">{t("Live preview","ตัวอย่าง","预览")}</span>
              </div>
              <p className="xn-font-sample" data-font={activeFont} lang={profile.sampleLang}>{profile.sample}</p>
            </div>
          </div>

          <div className="xn-sec-head">{t("Theme colour","ธีมสี","主题配色")}</div>
          <div className="xn-card xn-glass">
            <div className="xn-swatch-grid" role="group" aria-label={t("Theme colour","ธีมสี","主题配色")}>
              {ACCENTS.map(a=><button key={a.id} type="button" className="xn-swatch" aria-pressed={accent===a.id} disabled={busy}
                onClick={()=>onAccentChange?.(a.id)}><i data-dot={a.id} aria-hidden="true"/><span>{accentName(a.id,lang)}</span></button>)}
            </div>
          </div>

          {wallpaper&&<>
            <div className="xn-sec-head">{t("Background","พื้นหลัง","背景壁纸")}</div>
            <div className="xn-card xn-glass">
              <div className="xn-wp-row">
                <span className="xn-wp-thumb" aria-hidden="true">
                  {wallpaper.kind==="image"&&wallpaper.src?<img src={wallpaper.src} alt=""/>
                    :wallpaper.kind==="video"&&wallpaper.src?<Video size={20}/>
                    :<ImageIcon size={20}/>}
                </span>
                <div className="xn-wp-copy">
                  <b>{t("Background wallpaper","ภาพพื้นหลัง","背景壁纸")}</b>
                  <small title={wpLabel}>{wpLabel}</small>
                </div>
                <div className="xn-wp-actions">
                  {wallpaper.kind!=="none"&&<button type="button" className="xn-btn soft-danger" disabled={busy}
                    onClick={()=>onApplyWallpaper?.({kind:"none",src:"",name:"",dim:0})}>{t("Clear","ล้าง","清除")}</button>}
                  <button type="button" className="xn-btn" disabled={busy} onClick={()=>onOpenWallpaper?.()}>
                    {t("Manage","จัดการ","管理壁纸")}<ChevronRight size={14}/>
                  </button>
                </div>
              </div>
              <div className="xn-wp-dim">
                <label htmlFor="xn-wp-dim">{t("Dim","หรี่พื้นหลัง","背景压暗")}</label>
                <input id="xn-wp-dim" type="range" min={0} max={80} step={5} value={wallpaper.dim} disabled={busy}
                  onChange={e=>onApplyWallpaper?.({...wallpaper,dim:Number(e.target.value)})}/>
                <span>{wallpaper.dim}%</span>
              </div>
            </div>
          </>}
        </>}

        {report&&activeGroups.filter(group=>group.items.length>0).map(group=>{
          const title=GROUP_TITLES[group.name[0]];
          return <div key={group.name[0]} className="xn-group-block">
            {title&&<div className="xn-sec-head">{t(title[0],title[1],title[2])}</div>}
            <div className="xn-card xn-glass xn-card-list">
              {group.items.map(([key,en,th,zh])=>{
                const v=draft[key],opts=report.options[key],range=report.ranges[key],label=t(en,th,zh);
                const disabled=busy||dependentDisabled(key,draft);
                const percent=key!=="font_size"&&!key.startsWith("chat_");
                return <label key={key} className="xn-stat-row xn-settings-row">
                  <b>{label}</b>
                  {typeof v==="boolean"?<input className="toggle" type="checkbox" checked={v} disabled={disabled} onChange={e=>apply({[key]:e.target.checked})}/>:
                    opts?<select aria-label={label} value={String(v)} disabled={disabled} onChange={e=>{const option=opts.find(o=>String(o.value)===e.target.value);if(option)apply({[key]:option.value});}}>
                      {!opts.some(o=>o.value===v)&&<option disabled value={String(v)}>{String(v)}</option>}
                      {opts.map(o=><option key={o.value} value={o.value}>{o.label}</option>)}
                    </select>:
                    range?<span className="range-wrap"><input aria-label={label} type="range" {...range} value={Number(v)} disabled={disabled}
                      onChange={e=>apply({[key]:Number(e.target.value)})}/><span>{v}{percent?"%":""}</span></span>:<span>—</span>}
                </label>;
              })}
            </div>
          </div>;
        })}

        <div className="xn-settings-foot">
          <span aria-live="polite">
            {savedEncoding?t("Saved · server list is re-decoding","บันทึกแล้ว · กำลังถอดรหัสรายชื่อเซิร์ฟเวอร์ใหม่","已保存 · 正在重新解码服务器列表"):saved?t("Saved and verified","บันทึกและตรวจสอบแล้ว","已保存并验证"):dirty?t("Unsaved changes","ยังไม่บันทึก","有未保存的更改"):t("No changes","ไม่มีการเปลี่ยนแปลง","无更改")}
          </span>
          <button type="button" className="xn-btn" disabled={busy||!dirty} onClick={discard}>
            <RotateCcw size={15}/>{t("Discard","ยกเลิกการแก้ไข","放弃")}
          </button>
          <button type="button" className="xn-btn primary" disabled={busy||!dirty} onClick={()=>void save()}>
            {t("Save changes","บันทึกการตั้งค่า","保存设置")}<Check size={15}/>
          </button>
        </div>
      </div>
      {toast&&<div className="xn-toast light" role="status" aria-live="polite">
        <span className="xn-toast-mark" aria-hidden="true"><Sparkles size={14}/></span><span>{toast}</span>
      </div>}
    </section>
  </div>;
}
