import {useEffect,useRef,useState} from "react";
import {ArrowRight,ArrowUpRight,Check,UserRound,ShieldCheck,X} from "lucide-react";
import {request,type Server} from "./bridge";
export type Translate=(en:string,th:string,zh:string)=>string;
type Profile={nickname:string;history:string[];version:string;versions:string[];savedPassword:boolean;passwordRequired?:boolean};
import {groups,presets,matches,chatDefaults,changes,dependentDisabled,type SettingReport,type Values} from "./gameSettings";
type Action=(kind:string,key?:string,nickname?:string,version?:string,password?:string,useSavedPassword?:boolean)=>Promise<void>;
export function ProfilePanel({t,server,onClose,onSaved,action}:{t:Translate;server?:Server;onClose:()=>void;onSaved:()=>void;action:Action}){
 const [profile,setProfile]=useState<Profile|null>(null),[nick,setNick]=useState(""),[version,setVersion]=useState(""),[error,setError]=useState(""),[busy,setBusy]=useState(true),[saved,setSaved]=useState(false);
 const [password,setPassword]=useState(""),[useSaved,setUseSaved]=useState(false);
 const nicknameInput=useRef<HTMLInputElement>(null),initialFocusSet=useRef(false);
 const key=server?.key;
 const read=()=>{setBusy(true);setError("");return request<Profile>(key?"join.profile":"profile",key?{key}:{});};
 useEffect(()=>{
  let active=true;
  read().then(value=>{if(active){setProfile(value);setNick(value.nickname);setVersion(value.version);setUseSaved(value.savedPassword);}})
   .catch(e=>{if(active)setError(e instanceof Error?e.message:"Profile unavailable");})
   .finally(()=>{if(active)setBusy(false);});
  return()=>{active=false;};
 },[key]);
 useEffect(()=>{
  if(!server||busy||!profile||initialFocusSet.current)return;
  const dialog=document.querySelector<HTMLElement>(".omp-join-modal, .xn-modal");
  const close=dialog?.querySelector(".omp-modal-close");
  if(dialog&&(document.activeElement===dialog||document.activeElement===close)){
   initialFocusSet.current=true;
   nicknameInput.current?.focus({preventScroll:true});
  }
 },[server,busy,profile]);
 const retry=async()=>{
  try{const value=await read();setProfile(value);setNick(value.nickname);setVersion(value.version);setUseSaved(value.savedPassword);}
  catch(e){setError(e instanceof Error?e.message:"Profile unavailable");}
  finally{setBusy(false);}
 };
 const save=async()=>{
  if(busy||!nick.trim()||nick.length>24)return;
  setBusy(true);setError("");setSaved(false);
  try{if(server){await action("join",server.key,nick.trim(),version,password,useSaved);}
  else{const p=await request<Profile>("profile.save",{nickname:nick.trim()});setProfile(p);setNick(p.nickname);setSaved(true);onSaved();}}
  catch(e){setError(e instanceof Error?e.message:"Unavailable");}finally{setBusy(false);}
 };
 return <section className="content panel-page"><div className="section-heading top"><div><div className="eyebrow"><span/>{server?t("MULTIPLAYER ACCESS","เข้าเซิร์ฟเวอร์","多人游戏"):t("PLAYER IDENTITY","โปรไฟล์ผู้เล่น","玩家身份")}</div><h1>{server?t("Ready to connect","เตรียมเข้าเกม","准备连接"):t("Your profile","โปรไฟล์ของคุณ","你的档案")}</h1></div><button className="outline" onClick={onClose} disabled={busy}><X size={16}/>{t("Back","กลับ","返回")}</button></div>
 {error&&<div role="alert" className="panel-alert"><span>{error}</span>{!profile&&<button className="outline" disabled={busy} onClick={()=>void retry()}>{t("Retry","ลองอีกครั้ง","重试")}</button>}</div>}
 {busy&&!profile?<div className="empty" role="status" aria-live="polite">{t("Loading profile…","กำลังโหลดโปรไฟล์…","正在加载档案…")}</div>:profile&&<div className="form-card">
 <div className="form-intro"><span className="quick-icon">{server?<ShieldCheck size={23}/>:<UserRound size={23}/>}</span><div><h2>{server?.name||t("Player identity","ตัวตนผู้เล่น","玩家身份")}</h2><p>{server?.address||t("Use a nickname across your sessions.","ชื่อที่ใช้ในการเล่น","游戏昵称")}</p></div></div>
 <label className="field"><span>{t("Nickname","ชื่อผู้เล่น","昵称")}</span><input ref={nicknameInput} value={nick} maxLength={24} disabled={busy} autoFocus={!!server} data-dialog-autofocus={!!server} onChange={e=>{setNick(e.target.value);setSaved(false);}}/><small>{nick.length}/24</small></label>
 <div className="field"><span>{t("Recent nicknames","ชื่อที่เคยใช้","历史昵称")}</span><div className="chips" role="group" aria-label={t("Recent nickname choices","ตัวเลือกชื่อผู้เล่นล่าสุด","最近昵称选项")}>{profile.history.map(n=><button key={n} className={nick===n?"active":""} aria-pressed={nick===n} disabled={busy} onClick={()=>{setNick(n);setSaved(false);}}>{n}</button>)}</div></div>
 {server&&<><div className="field"><span>{t("SA-MP version","เวอร์ชัน SA-MP","SA-MP 版本")}</span><div className="chips" role="group" aria-label={t("SA-MP version choices","ตัวเลือกเวอร์ชัน SA-MP","SA-MP 版本选项")}>{profile.versions.map(v=><button key={v} className={version===v?"active":""} aria-pressed={version===v} disabled={busy} onClick={()=>setVersion(v)}>{v}</button>)}</div></div>{profile.passwordRequired&&<div className="field"><label htmlFor="omp-server-password">{t("Server password","รหัสผ่านเซิร์ฟเวอร์","服务器密码")}</label>{profile.savedPassword&&<label className="filter-check"><input type="checkbox" checked={useSaved} disabled={busy} onChange={e=>setUseSaved(e.target.checked)}/>{t("Use saved password","ใช้รหัสผ่านที่บันทึก","使用已保存密码")}</label>}{!useSaved&&<input id="omp-server-password" type="password" autoComplete="off" maxLength={256} value={password} disabled={busy} onChange={e=>setPassword(e.target.value)}/>}</div>}<p className="notice">{t("Play now saves your connection settings and launches the game.","กดเข้าเล่นเพื่อบันทึกข้อมูลการเชื่อมต่อและเปิดเกม","立即游戏将保存连接设置并启动游戏")}</p></>}
 <div className="form-actions">{saved&&<span role="status" className="saved"><Check size={16}/>{t("Saved and verified","บันทึกและตรวจสอบแล้ว","已保存并验证")}</span>}<button className="primary" disabled={busy||!nick.trim()||(!server&&nick.trim()===profile.nickname)||(!!server&&profile.passwordRequired&&!useSaved&&!password)} onClick={()=>void save()}>{server?t("PLAY NOW","เข้าเล่น","立即游戏"):t("Save profile","บันทึกโปรไฟล์","保存档案")}<ArrowRight size={18}/></button></div>
 </div>}</section>;
}
export function SettingsPanel({t,onDirty}:{t:Translate;onDirty:(v:boolean)=>void}){
 const [report,setReport]=useState<SettingReport|null>(null);
 const [draft,setDraft]=useState<Values>({}),[group,setGroup]=useState(0);
 const [busy,setBusy]=useState(true),[error,setError]=useState(""),[saved,setSaved]=useState(false);
 const [reload,setReload]=useState(0),initialFocusSet=useRef(false);
 useEffect(()=>{
   let active=true;
   setBusy(true);setError("");setSaved(false);
   request<SettingReport>("settings").then(r=>{
     if(active){setReport(r);setDraft(r.values);}
   }).catch(e=>{if(active)setError(e.message);}).finally(()=>{if(active)setBusy(false);});
   return()=>{active=false;};
 },[reload]);
 useEffect(()=>{
  if(!report||busy||initialFocusSet.current)return;
  const panel=document.querySelector<HTMLElement>(".omp-settings-modal");
  const close=panel?.querySelector(".omp-modal-close");
  const content=panel?.querySelector("#omp-settings-panel");
  if(panel&&(document.activeElement===panel||document.activeElement===content||document.activeElement===close)){
   const target=panel.querySelector<HTMLElement>("[data-settings-initial-focus]");
   if(target&&!target.matches(":disabled")){initialFocusSet.current=true;target.focus({preventScroll:true});}
  }
 },[report,busy]);
 const diff=changes(report?.values??{},draft);
 const dirty=Object.keys(diff.values).length>0;
 useEffect(()=>{onDirty(dirty||busy);return()=>onDirty(false);},[dirty,busy,onDirty]);
 const save=async()=>{
   if(!dirty||busy)return;
   setBusy(true);setError("");
   try{
     const next=await request<SettingReport>("settings.save",diff);
     setReport(next);setDraft(next.values);setSaved(true);
   }catch(e){setError(e instanceof Error?e.message:"Unavailable");}
   finally{setBusy(false);}
 };
 const apply=(v:Values)=>{setDraft(old=>({...old,...v}));setSaved(false);};
 const tab=groups[group];
 return <section className="content panel-page">
   <div className="section-heading top"><h1>{t("Preferences","การตั้งค่า","偏好设置")}</h1></div>
   {error&&<div role="alert" className="panel-alert">{error}
     <button className="outline" disabled={busy} onClick={()=>setReload(n=>n+1)}>
       {dirty?t("Discard and reload","ทิ้งการแก้ไขแล้วโหลดใหม่","放弃并重载"):t("Reload","โหลดใหม่","重载")}
     </button></div>}
   {report?<><div className="tabs settings-tabs game-tabs" role="group" aria-label={t("Settings categories","หมวดการตั้งค่า","设置类别")}>
     {groups.map((g,i)=><button key={g.name[0]} disabled={busy} aria-pressed={group===i} className={group===i?"chosen":""}
       onClick={()=>setGroup(i)}>{t(g.name[0],g.name[1],g.name[2])}</button>)}
   </div>
   {tab.name[0]==="Graphics"&&<div className="chips game-presets">
     {presets.map(p=><button key={p.name[0]} aria-pressed={matches(draft,p.values)} disabled={busy}
       className={matches(draft,p.values)?"active":""} onClick={()=>apply(p.values)}>{t(p.name[0],p.name[1],p.name[2])}</button>)}
   </div>}
   {tab.name[0]==="Chat"&&<div className="game-presets"><button className="outline" disabled={busy||matches(draft,chatDefaults)}
     onClick={()=>apply(chatDefaults)}>{t("Reset chat layout","คืนค่าเริ่มต้นของหน้าต่างแชต","重置聊天布局")}</button></div>}
   <div className="form-card settings-card game-settings">
     {tab.items.map(([key,en,th,zh])=>{
       const v=draft[key],opts=report.options[key],range=report.ranges[key],label=t(en,th,zh);
       const disabled=busy||dependentDisabled(key,draft);
       const percent=key!=="font_size"&&!key.startsWith("chat_");
       return <label className="setting-row" key={key}><b>{label}</b>
         {typeof v==="boolean"?<input className="toggle" type="checkbox" checked={v} disabled={disabled}
           onChange={e=>apply({[key]:e.target.checked})}/>:
          opts?<select data-settings-initial-focus={group===0&&key===groups[0].items[0][0]?true:undefined} aria-label={label} value={String(v)} disabled={disabled} onChange={e=>{
            const option=opts.find(item=>String(item.value)===e.target.value);
            if(option)apply({[key]:option.value});
          }}>
            {!opts.some(item=>item.value===v)&&<option disabled value={String(v)}>{String(v)}</option>}
            {opts.map(item=><option key={item.value} value={item.value}>{item.label}</option>)}
          </select>:
          range?<span className="range-wrap"><input aria-label={label} type="range" {...range} value={Number(v)}
            disabled={disabled} onChange={e=>apply({[key]:Number(e.target.value)})}/>
            <span>{v}{percent?"%":""}</span></span>:<span>—</span>}
       </label>;
     })}
   </div>
   <div className="form-actions settings-actions"><span className="saved" role="status">
     {saved?t("Saved and verified","บันทึกและตรวจสอบแล้ว","已保存并验证"):dirty?t("Unsaved changes","ยังไม่บันทึก","未保存修改"):t("No changes","ไม่มีการเปลี่ยนแปลง","无更改")}</span>
     <button className="outline" disabled={busy||!dirty} onClick={()=>{setDraft(report.values);setSaved(false);setError("");}}>{t("Discard","ยกเลิกการแก้ไข","放弃")}</button>
     <button className="primary" disabled={busy||!dirty} onClick={()=>void save()}>{t("Save changes","บันทึกการตั้งค่า","保存设置")}<Check size={17}/></button>
   </div></>:busy?<div className="empty" role="status" aria-live="polite">{t("Loading settings…","กำลังโหลดการตั้งค่า…","正在加载设置…")}</div>:null}
 </section>;
}
