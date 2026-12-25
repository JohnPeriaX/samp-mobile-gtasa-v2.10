import React,{useCallback,useEffect,useMemo,useRef,useState} from "react";
import {createRoot} from "react-dom/client";
import {
  Activity,ArrowDownUp,ArrowLeft,ArrowRight,ChevronDown,Clock,Copy,ExternalLink,Images,
  Filter,Gamepad2,Globe,Heart,Lock,Minus,Moon,PanelRight,
  Play,Plus,Radio,Search,Settings,Shield,Star,Sun,Unlock,UserRound,Users,X
} from "lucide-react";
import {request,type Server,type ServerDetails,type Snapshot} from "./bridge";
import "./style.css";
import "./editorial.css";
import "./launcher-shell.css";
import {ServerProfile} from "./serverProfile";
import {ProfilePanel,SettingsPanel} from "./panels";
import {DataPanel} from "./dataPanel";
import {Workshop} from "./workshop";
import {GalleryPanel} from "./galleryPanel";
import {DiagnosticsPanel} from "./diagnosticsPanel";
import {installDialogFocus,installSpatialFocus} from "./focus";
import {metric,normalizeServerAddress,sortPage,type SortMode} from "./serverTools";

type Page="servers"|"profile"|"mods"|"data"|"gallery"|"diagnostics";
type Modal="none"|"add"|"join"|"settings";
type ModalTab="general"|"languages"|"advanced";
type Profile={nickname:string;history:string[];version:string};
type PingSample={at:number;ping:number|null};

function PingChart({values,t}:{values:number[];t:(en:string,th:string,zh:string)=>string}){
 const width=218,height=68,pad=5,max=Math.max(20,...values),min=0;
 const points=values.map((v,i)=>{
   const x=pad+(values.length<2?0:i*(width-pad*2)/(values.length-1));
   const y=height-pad-(Math.max(min,Math.min(max,v))/max)*(height-pad*2);
   return x.toFixed(1)+","+y.toFixed(1);
 }).join(" ");
 return <div className="omp-chart-wrap">
   <div className="omp-chart-label"><span>Ping</span><small>{values.length?t("Recent samples","ค่าล่าสุด","最近采样"):t("Waiting for ping samples","รอค่า Ping","等待延迟采样")}</small></div>
   <svg className="omp-ping-chart" viewBox={"0 0 "+width+" "+height} role="img" aria-label="Recent server ping samples">
     <path d={"M"+pad+" "+(height-pad)+" H"+(width-pad)} stroke="currentColor" strokeOpacity=".22" strokeWidth="1" fill="none"/>
     <path d={"M"+pad+" "+(height/2)+" H"+(width-pad)} stroke="currentColor" strokeOpacity=".12" strokeDasharray="2 4" strokeWidth="1" fill="none"/>
     {values.length>1&&<polyline points={points} fill="none" stroke="var(--omp-accent)" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round"/>}
     {values.map((v,i)=>{
       const x=pad+(values.length<2?0:i*(width-pad*2)/(values.length-1));
       const y=height-pad-(Math.max(min,Math.min(max,v))/max)*(height-pad*2);
       return <circle key={i} cx={x} cy={y} r="2.3" fill="var(--omp-accent)"/>;
     })}
   </svg>
 </div>;
}

function App(){
 const [snapshot,setSnapshot]=useState<Snapshot|null>(null),[snapshotLoading,setSnapshotLoading]=useState(true);
 const [page,setPage]=useState<Page>("servers"),[modal,setModal]=useState<Modal>("none"),[modalTab,setModalTab]=useState<ModalTab>("general");
 const [mode,setMode]=useState(0),[query,setQuery]=useState(""),[offset,setOffset]=useState(0);
 const [selected,setSelected]=useState<string|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState("");
 const [theme,setTheme]=useState<"dark"|"light">("dark");
 const [sort,setSort]=useState<SortMode>("native");
 const [filterOpen,setFilterOpen]=useState(false),[filterMode,setFilterMode]=useState<"regional"|"internet">("internet");
 const [showInfo,setShowInfo]=useState(()=>typeof window==="undefined"||window.matchMedia("(min-width: 621px)").matches);
 const [settingsLocked,setSettingsLocked]=useState(false);
 const [joinServer,setJoinServer]=useState<Server|undefined>();
 const [address,setAddress]=useState("");
 const normalizedAddress=normalizeServerAddress(address);
 const addressInvalid=address.trim().length>0&&normalizedAddress===null;
 const [details,setDetails]=useState<ServerDetails|null>(null),[detailsBusy,setDetailsBusy]=useState(false);
 const detailsRef=useRef<ServerDetails|null>(null);
 detailsRef.current=details;
 const [pingHistory,setPingHistory]=useState<Record<string,number[]>>({});
 const [nick,setNick]=useState(""),[nickHistory,setNickHistory]=useState<string[]>([]),[nickMenu,setNickMenuRaw]=useState(false),[nickBusy,setNickBusy]=useState(false);
 const seq=useRef(0),inFlight=useRef(false),closing=useRef(false),queryInit=useRef(false),selectedRef=useRef<string|null>(null);
 const readySent=useRef(false),savedNick=useRef(""),nickSaving=useRef(false),skipNickMenuOnFocus=useRef(false),filterButton=useRef<HTMLButtonElement|null>(null),dialogReturnFocus=useRef<HTMLElement|null>(null),dialogLocked=useRef(false);
 const filterWasOpen=useRef(false),previousPage=useRef<Page>(page),pageHeadingRef=useRef<HTMLHeadingElement|null>(null);
 dialogLocked.current=busy||settingsLocked;
 const setNickMenu=(open:boolean)=>{
  if(open&&skipNickMenuOnFocus.current){skipNickMenuOnFocus.current=false;return;}
  setNickMenuRaw(open);
 };
 const language=snapshot?.language??"en";
 const t=useCallback((en:string,th:string,zh:string)=>language==="th"?th:language==="zh"?zh:en,[language]);
 const labels={favorites:t("Favorites","รายการโปรด","收藏"),internet:t("Internet","อินเทอร์เน็ต","互联网"),partners:t("Partners","พาร์ทเนอร์","合作伙伴"),recent:t("Recently Joined","ล่าสุดที่เข้า","最近加入")};
 const load=useCallback(async(method="snapshot",args:Record<string,unknown>={})=>{
   const token=++seq.current;
   const snapshotRequest=["snapshot","search","mode","filters.set"].includes(method);
   if(snapshotRequest)setSnapshotLoading(true);
   try{
     const data=await request<Snapshot>(method,args);
     if(token!==seq.current||closing.current)return;
     setSnapshot(data);setOffset(data.offset);setMode(data.mode);setError("");
     if(!queryInit.current){queryInit.current=true;setQuery(data.query||"");}
     const selectedKey=selectedRef.current;
     const current=selectedKey?data.rows.find(row=>row.key===selectedKey):undefined;
     if(current?.queried){
       const value=metric(current.ping);
       if(value!==null)setPingHistory(old=>{
         const previous=old[current.key]??[];
         return {...old,[current.key]:[...previous,value].slice(-30)};
       });
     }
   }catch(e){if(token===seq.current&&!closing.current)setError(e instanceof Error?e.message:"Request unavailable");}
   finally{if(snapshotRequest&&token===seq.current)setSnapshotLoading(false);}
 },[]);
 const goServers=useCallback(()=>{
   setPage("servers");setModal("none");setFilterOpen(false);
   if(mode!==0){setMode(0);void load("mode",{mode:0});}
   else void load("snapshot",{offset:0});
   setOffset(0);setSelected(null);selectedRef.current=null;
 },[load,mode]);
 const closeFilters=useCallback(()=>setFilterOpen(false),[]);

 useEffect(()=>{void load();},[load]);
 useEffect(()=>{
   if(!snapshot||readySent.current)return;
   readySent.current=true;
   void request("ui.ready").catch(()=>{readySent.current=false;});
 },[snapshot]);
 useEffect(installSpatialFocus,[]);
 useEffect(()=>{
  if(modal==="none")return;
  const dialog=document.querySelector<HTMLElement>(".omp-modal-backdrop [role=dialog]");
  if(!dialog)return;
  return installDialogFocus(dialog,()=>{if(!dialogLocked.current)setModal("none");},dialogReturnFocus.current);
 },[modal]);
 useEffect(()=>{
  if(!filterOpen||modal!=="none")return;
  const handle=(event:KeyboardEvent)=>{
   if(event.key!=="Escape")return;
   event.preventDefault();closeFilters();
  };
  document.addEventListener("keydown",handle);
  return()=>document.removeEventListener("keydown",handle);
 },[closeFilters,filterOpen,modal]);
 useEffect(()=>{
  if(!filterOpen||modal!=="none")return;
  const frame=window.requestAnimationFrame(()=>{
   const first=document.querySelector<HTMLElement>("#omp-filter-pop button:not(:disabled),#omp-filter-pop input:not(:disabled)");
   first?.focus({preventScroll:true});
  });
  return()=>window.cancelAnimationFrame(frame);
 },[filterOpen,modal]);
 useEffect(()=>{document.documentElement.dataset.theme=theme;},[theme]);
 useEffect(()=>{
  const wasOpen=filterWasOpen.current;
  filterWasOpen.current=filterOpen;
  if(wasOpen&&!filterOpen)window.requestAnimationFrame(()=>filterButton.current?.focus({preventScroll:true}));
 },[filterOpen]);
 useEffect(()=>{if(snapshot)document.documentElement.lang=snapshot.language;},[snapshot?.language]);
 useEffect(()=>{
  const previous=previousPage.current;
  previousPage.current=page;
  if(previous===page)return;
  const frame=window.requestAnimationFrame(()=>{
   if(page==="servers"){
    document.querySelector<HTMLButtonElement>('.omp-tabs button[role="tab"][aria-selected="true"]:not(:disabled)')?.focus({preventScroll:true});
   }else pageHeadingRef.current?.focus({preventScroll:true});
  });
  return()=>window.cancelAnimationFrame(frame);
 },[page]);
 useEffect(()=>{
   window.__launcherBack=()=>{
     if(busy||settingsLocked)return;
     if(modal!=="none"){setModal("none");return;}
     if(filterOpen){closeFilters();return;}
     if(page!=="servers"){goServers();return;}
     void request("ui.minimize").catch(()=>{});
   };
   return()=>{delete window.__launcherBack;};
 },[busy,closeFilters,filterOpen,goServers,modal,page,settingsLocked]);
 useEffect(()=>{
   if(page!=="servers"||modal!=="none"||busy||closing.current)return;
   const timer=window.setInterval(()=>{
     if(document.visibilityState==="visible"&&!inFlight.current)
       void load("snapshot",{offset});
   },4000);
   return()=>window.clearInterval(timer);
 },[page,modal,busy,offset,load]);
 useEffect(()=>{
   if(page!=="servers"||modal!=="none")return;
   const timer=window.setTimeout(()=>{
     setOffset(0);selectedRef.current=null;setSelected(null);
     void load("search",{query});
   },320);
   return()=>window.clearTimeout(timer);
 },[query,page,modal,load]);
 const selectedPlayerCount=snapshot?.rows.find(row=>row.key===selected)?.players;
 useEffect(()=>{
  if(!selected||!snapshot){setDetails(null);setDetailsBusy(false);return;}
   const activeServer=snapshot.rows.find(row=>row.key===selected);
   if(!activeServer){setDetails(null);setDetailsBusy(false);return;}
   let active=true;
   const hasCurrentDetails=detailsRef.current?.key===selected;
   if(!hasCurrentDetails)setDetails(null);
   setDetailsBusy(!hasCurrentDetails);
   request<ServerDetails>("server.details",{key:selected}).then(value=>{
     if(active&&value.key===selected)setDetails(value);
   }).catch(e=>{if(active)setError(e instanceof Error?e.message:"Server details unavailable");})
   .finally(()=>{if(active)setDetailsBusy(false);});
   return()=>{active=false;};
 },[selected,snapshot?.mode,snapshot?.offset,selectedPlayerCount]);

 useEffect(()=>{
   let active=true;
   request<Profile>("profile").then(p=>{if(active){savedNick.current=p.nickname||"";setNick(savedNick.current);setNickHistory(p.history||[]);}})
     .catch(()=>{});
   return()=>{active=false;};
 },[]);
 const saveNick=async(candidate=nick)=>{
  const value=candidate.trim();
  if(!value||value.length>24||nickSaving.current||value===savedNick.current)return;
  nickSaving.current=true;setNickBusy(true);
  try{
   const result=await request<Profile>("profile.save",{nickname:value});
   savedNick.current=result.nickname||value;
   setNick(savedNick.current);setNickHistory(result.history||[savedNick.current,...nickHistory.filter(x=>x!==savedNick.current)].slice(0,8));
  }catch(e){setError(e instanceof Error?e.message:"Nickname could not be saved");}
  finally{nickSaving.current=false;setNickBusy(false);}
 };
 const rows=useMemo(()=>sortPage(snapshot?.rows??[],sort,false),[snapshot?.rows,sort]);
 const current=rows.find(row=>row.key===selected)??null;
 const history=current?pingHistory[current.key]??[]:[];
 const playerCount=current?.queried?metric(current.players):null;
 const capacity=current?metric(current.capacity):null;
 const pageName=page==="servers"?t("Server Browser","เซิร์ฟเวอร์","服务器"):
   page==="mods"?t("Workshop","ม็อด","模组"):page==="data"?t("Game Data","ไฟล์เกม","游戏文件"):page==="gallery"?t("Gallery","แกลเลอรี","图库"):page==="diagnostics"?t("Diagnostics","การวินิจฉัย","诊断"):t("Profile","โปรไฟล์","档案");

 const changeMode=async(next:number,keepFilterOpen=false)=>{
   if(inFlight.current||busy||closing.current)return;
   inFlight.current=true;setBusy(true);setMode(next);setOffset(0);setSelected(null);selectedRef.current=null;if(!keepFilterOpen)setFilterOpen(false);
   await load("mode",{mode:next});
   inFlight.current=false;setBusy(false);
 };
 const changeFilters=async(ids:string[])=>{
   if(inFlight.current||busy||closing.current)return;
   inFlight.current=true;setBusy(true);setSelected(null);selectedRef.current=null;setOffset(0);
   const nextMode=filterMode==="regional"?1:2;
   if(mode!==nextMode)setMode(nextMode);
   await load("filters.set",{ids});
   inFlight.current=false;setBusy(false);setFilterOpen(false);
 };
 const selectServer=(server:Server)=>{
   setSelected(server.key);selectedRef.current=server.key;setShowInfo(true);
 };
 const pageTo=(next:number)=>{
   setOffset(next);setSelected(null);selectedRef.current=null;
   void load("snapshot",{offset:next});
 };
 const favorite=async(server:Server)=>{
   if(busy||closing.current)return;
   setBusy(true);setError("");
   try{await request("favorite.set",{key:server.key,enabled:!server.favorite});await load("snapshot",{offset});}
   catch(e){setError(e instanceof Error?e.message:"Favorite could not be changed");}
   finally{setBusy(false);}
 };
 const addServer=async()=>{
   const normalized=normalizeServerAddress(address);
   if(!normalized||busy)return;
   setBusy(true);setError("");
   try{
     await request("server.add",{address:normalized});
     setAddress("");setMode(0);setOffset(0);setSelected(null);selectedRef.current=null;setModal("none");
     await load("mode",{mode:0});
   }catch(e){setError(e instanceof Error?e.message:"Address could not be added");}
   finally{setBusy(false);}
 };
 const action=async(kind:string,key?:string,nickname?:string,version?:string,password?:string,useSavedPassword?:boolean)=>{
   if(closing.current)return;
   closing.current=true;setBusy(true);setError("");
   try{await request("launch",{kind,key,nickname,version,password,useSavedPassword,confirmed:true});}
   catch(e){closing.current=false;setBusy(false);setError(e instanceof Error?e.message:"Launch failed");throw e;}
 };
 const openJoin=(server:Server,trigger?:HTMLElement)=>{dialogReturnFocus.current=trigger??(document.activeElement instanceof HTMLElement?document.activeElement:null);setJoinServer(server);setModal("join");};
 const copyAddress=async()=>{
   if(!current)return;
   try{
     if(navigator.clipboard?.writeText)await navigator.clipboard.writeText(current.address);
     else{
       const field=document.createElement("textarea");field.value=current.address;document.body.appendChild(field);
       field.select();document.execCommand("copy");field.remove();
     }
   }catch{setError(t("Could not copy address","คัดลอก Address ไม่สำเร็จ","复制地址失败"));}
 };
 const openExternal=async(value:string)=>{
   const text=value.trim();if(!text)return;
   const url=/^https?:\/\//i.test(text)?text:"https://"+text;
   try{await request("url.open",{url});}
   catch(e){setError(e instanceof Error?e.message:t("Could not open link","เปิดลิงก์ไม่สำเร็จ","无法打开链接"));}
 };
 const tabs=[
  {id:0,label:labels.favorites,icon:Heart,enabled:true},
  {id:2,label:labels.internet,icon:Globe,enabled:true},
  {id:2,label:labels.partners,icon:Shield,enabled:false},
  {id:3,label:labels.recent,icon:Clock,enabled:true}
 ];
 const filterOptions=snapshot?.filters??[];
 const selectedFilters=snapshot?.selectedFilters??[];
 const tabSelected=mode===0?0:mode===1||mode===2?1:mode===3?3:-1;

 return <div className="omp-shell">
   <header className="omp-titlebar">
     <button className="omp-brand" onClick={goServers} aria-label="SA-MP Mobile home">
       <span className="omp-brand-mark">SA</span><span className="omp-brand-text"><b>SA-MP MOBILE</b><small>MULTIPLAYER CLIENT</small></span>
     </button>
     <div className="omp-window-actions">
       <button className="omp-title-icon" aria-label={theme==="dark"?"Switch to light theme":"Switch to dark theme"} onClick={()=>setTheme(theme==="dark"?"light":"dark")}>{theme==="dark"?<Sun size={17}/>:<Moon size={17}/>}</button>
       <button className="omp-title-icon" aria-label={t("Settings","ตั้งค่า","设置")} onMouseDown={e=>{dialogReturnFocus.current=e.currentTarget;}} onClick={e=>{setModalTab("general");dialogReturnFocus.current=e.currentTarget;setModal("settings");}} disabled={busy||settingsLocked}><Settings size={17}/></button>
       <button className="omp-title-icon" aria-label={t("Minimize","ย่อหน้าต่าง","最小化")} onClick={()=>void request("ui.minimize")}><Minus size={17}/></button>
     </div>
   </header>

   <main className="omp-main">
     {error&&<div className="omp-error" role="alert"><span>{error}</span><button type="button" aria-label={t("Dismiss error","ปิดข้อความผิดพลาด","关闭错误")} onClick={()=>setError("")}><X size={14}/></button></div>}
     {page==="servers"?
     <section className="omp-browser">
       <div className="omp-topline">
         <nav className="omp-tabs" role="tablist" aria-label={t("Server lists","ประเภทรายชื่อ","服务器列表")} onKeyDown={event=>{
            if(!["ArrowLeft","ArrowRight","Home","End"].includes(event.key))return;
            if(busy)return;
            const enabled=Array.from(event.currentTarget.querySelectorAll<HTMLButtonElement>("button[role=tab]:not(:disabled)"));
            const target=event.target instanceof HTMLElement?event.target.closest<HTMLButtonElement>('button[role="tab"]'):null;
            const current=target?enabled.indexOf(target):-1;if(current<0)return;
            const next=event.key==="Home"?0:event.key==="End"?enabled.length-1:(current+(event.key==="ArrowRight"?1:-1)+enabled.length)%enabled.length;
            event.preventDefault();enabled[next].focus({preventScroll:true});enabled[next].click();
          }}>
            {tabs.map((tab,i)=><button key={tab.label} id={"omp-server-tab-"+i} data-mode={tab.id} role="tab" aria-controls="omp-server-tabpanel" aria-selected={tabSelected===i} aria-disabled={busy||!tab.enabled} tabIndex={tabSelected===i?0:-1} disabled={!tab.enabled}
              className={(tabSelected===i?"active ":"")+(tab.enabled?"":"disabled")} onClick={()=>{if(tab.enabled&&!busy)void changeMode(tab.id);}}>
              <tab.icon size={18}/><span>{tab.label}</span>
            </button>)}
          </nav>
         <div className="omp-nickname-wrap">
           <button type="button" className="omp-nickname-icon" aria-label={t("Player profile","โปรไฟล์ผู้เล่น","玩家档案")} title={t("Player profile","โปรไฟล์ผู้เล่น","玩家档案")} onClick={()=>setPage("profile")}><UserRound size={16}/></button>
           <div className="omp-nickname-field">
             <input id="omp-nickname-input" role="combobox" aria-autocomplete="list" value={nick} maxLength={24} disabled={nickBusy} aria-haspopup="listbox" aria-expanded={nickMenu&&nickHistory.length>0} aria-controls="omp-nickname-history" onFocus={()=>setNickMenu(true)} onClick={()=>setNickMenu(true)} onBlur={e=>{if((e.relatedTarget instanceof HTMLElement&&e.relatedTarget.closest("#omp-nickname-history")))return;window.setTimeout(()=>{if(!document.querySelector(".omp-nickname-field")?.contains(document.activeElement)){setNickMenu(false);void saveNick();}},120);}}
               onChange={e=>setNick(e.target.value)} onKeyDown={e=>{if(e.key==="Enter"){e.currentTarget.blur();e.preventDefault();}else if(e.key==="ArrowDown"&&nickHistory.length){e.preventDefault();setNickMenu(true);window.requestAnimationFrame(()=>document.querySelector<HTMLButtonElement>("#omp-nickname-history button")?.focus());}else if(e.key==="ArrowUp"&&nickHistory.length){e.preventDefault();setNickMenu(true);window.requestAnimationFrame(()=>document.querySelector<HTMLButtonElement>("#omp-nickname-history button:last-child")?.focus());}else if(e.key==="Escape"&&nickMenu){e.preventDefault();setNickMenu(false);}}}
               placeholder={t("Nickname","ชื่อผู้เล่น","昵称")} aria-label={t("Nickname","ชื่อผู้เล่น","昵称")}/>
             <ChevronDown size={13}/>
             {nickMenu&&nickHistory.length>0&&<div className="omp-nickname-menu" id="omp-nickname-history" role="listbox" aria-label={t("Recent nicknames","ชื่อที่เคยใช้","历史昵称")}>{nickHistory.map((name,index)=><button type="button" role="option" aria-selected={nick===name} key={name} onMouseDown={e=>e.preventDefault()} onBlur={e=>{if(e.relatedTarget?.id==="omp-nickname-input")return;if(!(e.relatedTarget instanceof HTMLElement&&e.relatedTarget.closest("#omp-nickname-history"))){setNickMenu(false);void saveNick();}}} onKeyDown={e=>{if(e.key==="ArrowDown"||e.key==="ArrowUp"){e.preventDefault();const items=Array.from(e.currentTarget.parentElement?.querySelectorAll<HTMLButtonElement>("[role=option]")??[]);const next=index+(e.key==="ArrowDown"?1:-1);if(items[next])items[next].focus();else if(e.key==="ArrowUp")document.getElementById("omp-nickname-input")?.focus();}else if(e.key==="Escape"){e.preventDefault();setNickMenu(false);const input=document.getElementById("omp-nickname-input");skipNickMenuOnFocus.current=input!==document.activeElement;input?.focus({preventScroll:true});}else if(e.key==="Enter"||e.key===" "){e.preventDefault();setNick(name);setNickMenu(false);void saveNick(name);const input=document.getElementById("omp-nickname-input");skipNickMenuOnFocus.current=input!==document.activeElement;input?.focus({preventScroll:true});}}} onClick={()=>{setNick(name);setNickMenu(false);void saveNick(name);const input=document.getElementById("omp-nickname-input");skipNickMenuOnFocus.current=input!==document.activeElement;input?.focus({preventScroll:true});}}>{name}</button>)}</div>}
           </div>
           {nickBusy&&<span className="omp-saving-status" role="status" aria-live="polite">{t("Saving nickname","กำลังบันทึกชื่อผู้เล่น","正在保存昵称")}</span>}
         </div>
       </div>

       <div className="omp-toolbar">
         <button ref={filterButton} id="omp-filter-toggle" className={"omp-tool-icon "+(filterOpen?"active":"")} aria-label={t("Filters","ตัวกรอง","筛选")} title={t("Filters","ตัวกรอง","筛选")} aria-expanded={filterOpen} aria-controls="omp-filter-pop" onClick={()=>{const opening=!filterOpen;const nextMode=mode===1?1:2;setFilterMode(nextMode===1?"regional":"internet");setFilterOpen(opening);if(opening&&mode!==nextMode)void changeMode(nextMode,true);}}>
           <Filter size={17}/>
         </button>
         <label className="omp-search"><Search size={17}/><input aria-label={t("Search servers","ค้นหาเซิร์ฟเวอร์","搜索服务器")} value={query} maxLength={120} onChange={e=>setQuery(e.target.value)} placeholder={t("Search for server hostname/mode","ค้นหาชื่อเซิร์ฟเวอร์/โหมด","搜索服务器名称/模式")}/></label>
         <div className="omp-toolbar-spacer"/>
         {current&&<button className="omp-action purple" title={t("Play","เข้าเล่น","立即游戏")} aria-label="Play" disabled={busy} onClick={e=>openJoin(current,e.currentTarget)}><Play size={17} fill="currentColor"/></button>}
         {current&&<button className={"omp-action red "+(current.favorite?"selected":"")} aria-pressed={current.favorite} title={current.favorite?t("Remove favorite","นำออกจากรายการโปรด","取消收藏"):t("Add favorite","เพิ่มรายการโปรด","添加收藏")} aria-label="Favorite" disabled={busy} onClick={()=>void favorite(current)}><Heart size={17} fill={current.favorite?"currentColor":"none"}/></button>}
         <button className="omp-action green" title={t("Add server","เพิ่มเซิร์ฟเวอร์","添加服务器")} aria-label="Add server" onMouseDown={e=>{dialogReturnFocus.current=e.currentTarget;}} onClick={e=>{setModal("add");dialogReturnFocus.current=e.currentTarget;}} disabled={busy}><Plus size={20}/></button>
         <button className="omp-action square" title={showInfo?t("Hide details","ซ่อนรายละเอียด","隐藏详情"):t("Show details","แสดงรายละเอียด","显示详情")} aria-label={showInfo?t("Hide server details","ซ่อนข้อมูลเซิร์ฟเวอร์","隐藏服务器信息"):t("Show server details","แสดงข้อมูลเซิร์ฟเวอร์","显示服务器信息")} aria-expanded={showInfo} onClick={()=>setShowInfo(v=>!v)}><PanelRight size={16}/></button>
       </div>

       {filterOpen&&<div className="omp-filter-pop" id="omp-filter-pop" role="region" aria-label={t("Server filters","ตัวกรองเซิร์ฟเวอร์","服务器筛选")}>
         <div className="omp-filter-tabs" role="group" aria-label={t("Filter category","ประเภทตัวกรอง","筛选类别")}>
           <button aria-pressed={filterMode==="internet"} className={filterMode==="internet"?"active":""} onClick={()=>{setFilterMode("internet");if(mode!==2)void changeMode(2,true);}}>{t("Internet languages","ภาษา","语言")}</button>
           <button aria-pressed={filterMode==="regional"} className={filterMode==="regional"?"active":""} onClick={()=>{setFilterMode("regional");if(mode!==1)void changeMode(1,true);}}>{t("Regional","ภูมิภาค","地区")}</button>
           <button className="omp-filter-close" aria-label={t("Close filters","ปิดตัวกรอง","关闭筛选")} onClick={()=>setFilterOpen(false)}><X size={15}/></button>
         </div>
         <div className="omp-filter-list">
           {filterOptions.map(option=>{
             const checked=selectedFilters.includes(option.id);
             return <label key={option.id}><input type="checkbox" checked={checked} disabled={busy||(filterMode==="regional"&&checked&&selectedFilters.length===1)}
                onChange={()=>void changeFilters(checked?selectedFilters.filter(id=>id!==option.id):[...selectedFilters,option.id])}/>
               <span>{language==="zh"?option.zh:option.en}</span><small>{option.count}</small></label>;
           })}
         </div>
         <div className="omp-filter-footer"><span>{selectedFilters.length} {t("selected","ที่เลือก","已选")}</span>
           <button onClick={()=>void changeFilters(filterMode==="regional"?filterOptions.map(option=>option.id):[])} disabled={busy||!filterOptions.length||(filterMode==="internet"&&!selectedFilters.length)}>{filterMode==="regional"?t("All regions","ทุกภูมิภาค","所有地区"):t("Clear","ล้าง","清除")}</button>
         </div>
       </div>}

       <div className={"omp-content-grid "+(!showInfo?"no-info":"")}>
         <section className="omp-list-area" id="omp-server-tabpanel" role="tabpanel" aria-labelledby={"omp-server-tab-"+tabSelected} tabIndex={0} aria-label={t("Server list","รายชื่อเซิร์ฟเวอร์","服务器列表")}>
           <div className="omp-list-header">
             <span className="lock-col"><Lock size={15}/></span>
             <button className="name-col" aria-pressed={sort==="name"} onClick={()=>setSort("name")}>{t("Name","ชื่อ","名称")}{sort==="name"&&<ArrowDownUp size={12}/>}</button>
             <button className="ping-col" aria-pressed={sort==="ping"} onClick={()=>setSort("ping")}>Ping{sort==="ping"&&<ArrowDownUp size={12}/>}</button>
             <button className="mode-col" aria-pressed={sort==="mode"} onClick={()=>setSort("mode")}>{t("Mode","โหมด","模式")}{sort==="mode"&&<ArrowDownUp size={12}/>}</button>
             <button className="players-col" aria-pressed={sort==="players"} onClick={()=>setSort("players")}>{t("Players","ผู้เล่น","玩家")}</button>
           </div>
           <div className="omp-list-scroll">
             {rows.map(server=>{
               const ping=server.queried?metric(server.ping):null;
               const count=server.queried?metric(server.players):null;
               const cap=metric(server.capacity);
               return <button key={server.key} className={"omp-server-row "+(selected===server.key?"selected":"")}
                 aria-pressed={selected===server.key} disabled={busy} onClick={()=>selectServer(server)} onDoubleClick={e=>openJoin(server,e.currentTarget)}>
                 <span className={"omp-lock-cell "+(server.locked?"locked":ping!==null&&ping<9999?"unlocked":server.queried?"offline":"unknown")}><span aria-hidden="true">{server.locked?<Lock size={15}/>:<Unlock size={15}/>}</span><span className="omp-visually-hidden">{server.locked?t("Password protected","มีรหัสผ่าน","需要密码"):server.queried?t("Open server","เซิร์ฟเวอร์เปิด","开放服务器"):t("Server status unknown","ไม่ทราบสถานะเซิร์ฟเวอร์","服务器状态未知")}</span></span>
                 <span className="omp-name-cell"><span className="omp-small-server-logo">{server.isOmp?"omp":"SA"}</span><span className="omp-name-text" title={server.name||server.address}>{server.name||server.address}</span>{server.favorite&&<><Star size={11} className="omp-fav-mark" fill="currentColor" aria-hidden="true"/><span className="omp-visually-hidden">{t("Favorite","รายการโปรด","收藏")}</span></>}</span>
                 <span className="omp-ping-cell">{ping===null?"-":String(ping)}</span>
                 <span className="omp-mode-cell" title={server.mode}>{server.mode||"-"}</span>
                 <span className="omp-players-cell">{count===null||cap===null?"-":String(count)+"/"+String(cap)}</span>
               </button>;
             })}
             {snapshot&&!rows.length&&<div className="omp-list-empty" role="status" aria-live="polite">{snapshot.loading||snapshotLoading?t("Loading servers…","กำลังโหลดเซิร์ฟเวอร์…","正在加载服务器…"):t("No servers found","ไม่พบเซิร์ฟเวอร์","没有找到服务器")}</div>}
             {!snapshot&&<div className="omp-list-empty" role="status" aria-live="polite">{snapshotLoading?t("Connecting to server directory…","กำลังเชื่อมต่อรายชื่อเซิร์ฟเวอร์…","正在连接服务器目录…"):<><span>{t("Server directory unavailable","ไม่สามารถโหลดรายชื่อเซิร์ฟเวอร์ได้","服务器列表暂不可用")}</span><button type="button" className="omp-list-retry" onClick={()=>void load("snapshot",{offset:0})}>{t("Retry","ลองอีกครั้ง","重试")}</button></>}</div>}
           </div>
           <div className="omp-list-pagination">
             <span>{t("Page","หน้า","页")} {Math.floor(offset/30)+1} / {Math.max(1,Math.ceil((snapshot?.total??0)/30))} · {snapshot?.total??0} {t("servers","เซิร์ฟเวอร์","服务器")}</span>
             <div><button aria-label="Previous page" disabled={offset===0||busy} onClick={()=>pageTo(Math.max(0,offset-30))}><ArrowLeft size={15}/></button>
               <button aria-label="Next page" disabled={offset+30>=(snapshot?.total??0)||busy} onClick={()=>pageTo(offset+30)}><ArrowRight size={15}/></button></div>
           </div>
         </section>
         {showInfo&&<ServerProfile server={current} details={details} loading={detailsBusy} t={t} onOpenUrl={openExternal}/>}
       </div>

       {current&&<footer className="omp-bottom-info">
         <div className="omp-bottom-server"><span className={"omp-bottom-logo "+(current.isOmp?"omp":"")}>{current.isOmp?"omp":"SA"}</span><b title={current.name}>{current.name||current.address}</b></div>
         <div className="omp-bottom-address"><span>#</span><b>{current.address}</b><button onClick={()=>void copyAddress()}><Copy size={12}/>{t("COPY","คัดลอก","复制")}</button></div>
         <div className="omp-bottom-meta"><span><Globe size={14}/>{current.country||current.language||"-"}</span><span><Gamepad2 size={14}/>{current.mode||"-"}</span><span><Users size={14}/>{playerCount===null||capacity===null?"-":playerCount+"/"+capacity}</span>{details?.discord&&<button className="omp-bottom-discord" onClick={()=>void openExternal(details.discord||"")}><ExternalLink size={12}/>{t("Join Discord","เข้า Discord","加入 Discord")}</button>}</div>
         <div className="omp-bottom-favorite"><button onClick={()=>void favorite(current)} disabled={busy}><Heart size={13} fill={current.favorite?"currentColor":"none"}/>{current.favorite?t("Remove from Favorites","นำออกจากรายการโปรด","从收藏中移除"):t("Add to Favorites","เพิ่มในรายการโปรด","添加到收藏")}</button></div>
         <PingChart values={history} t={t}/>
       </footer>}
       {!current&&<footer className="omp-idle-footer"><span><Radio size={13}/>{t("Select a server to view details","เลือกเซิร์ฟเวอร์เพื่อดูรายละเอียด","选择服务器以查看详情")}</span><span>{snapshot?.loading?t("Refreshing…","กำลังรีเฟรช…","正在刷新…"):<><i className="omp-live-dot"/> {t("Server directory ready","พร้อมใช้งาน","服务器列表就绪")}</>}</span></footer>}
     </section>:
     <section className="omp-subpage">
       <div className="omp-subpage-heading"><button className="omp-back" onClick={goServers}><ArrowLeft size={15}/>{t("Back to server browser","กลับไปหน้ารายชื่อเซิร์ฟเวอร์","返回服务器列表")}</button><h1 ref={pageHeadingRef} tabIndex={-1}>{pageName}</h1></div>
       {page==="mods"?<Workshop t={t} onBusy={setSettingsLocked}/>:
        page==="data"?<DataPanel t={t} onBusy={setSettingsLocked}/>:
        page==="gallery"?<GalleryPanel t={t} onBusy={setSettingsLocked}/>:
        page==="diagnostics"?<DiagnosticsPanel t={t}/>:
        <ProfilePanel t={t} onClose={goServers} onSaved={()=>void load()} action={action}/>}
     </section>}
   </main>

   <footer className="omp-statusbar"><span><i className="omp-status-led"/>{snapshot?t("Backend connected","เชื่อมต่อ Backend แล้ว","后端已连接"):snapshotLoading?t("Connecting to backend","กำลังเชื่อมต่อ Backend","正在连接后端"):t("Backend unavailable","Backend ใช้งานไม่ได้","后端不可用")}</span><span>SA-MP Mobile · {snapshot?.version||"-"}</span></footer>

   {modal!=="none"&&<div className="omp-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget&&!dialogLocked.current)setModal("none");}}>
     {modal==="add"&&<section className="omp-modal omp-add-modal" role="dialog" aria-modal="true" aria-label={t("Add server","เพิ่มเซิร์ฟเวอร์","添加服务器")}>
       <button className="omp-modal-close" onClick={()=>setModal("none")} disabled={busy||settingsLocked} aria-label={t("Close","ปิด","关闭")}><X size={19}/></button>
       <Heart className="omp-modal-heart" size={34} fill="currentColor"/>
       <div className="omp-modal-copy">{t("Add server manually to favorite list.","เพิ่มเซิร์ฟเวอร์ในรายการโปรดด้วยตนเอง","手动将服务器添加到收藏列表。")}<small>{t("Example: 127.0.0.1:7777","ตัวอย่าง: 127.0.0.1:7777","示例：127.0.0.1:7777")}</small></div>
       <label className="omp-add-field" htmlFor="omp-add-address">{t("Server address","ที่อยู่เซิร์ฟเวอร์","服务器地址")}
         <input id="omp-add-address" value={address} maxLength={260} autoComplete="off" autoCapitalize="none" spellCheck={false} inputMode="url" aria-invalid={addressInvalid} aria-describedby={addressInvalid?"omp-add-address-help":"omp-add-address-hint"} onChange={e=>setAddress(e.target.value)} onKeyDown={e=>{if(e.key==="Enter")void addServer();}} autoFocus data-dialog-autofocus/>
       </label>
       <small id={addressInvalid?"omp-add-address-help":"omp-add-address-hint"} className={"omp-add-address-help"+(addressInvalid?" invalid":"")} role={addressInvalid?"alert":undefined}>{addressInvalid?t("Enter a valid hostname or IPv4 address and a port from 1 to 65535.","กรอกชื่อโฮสต์หรือ IPv4 และพอร์ตระหว่าง 1 ถึง 65535","请输入有效主机名或 IPv4 地址，端口范围为 1 到 65535"):t("Use a hostname or IPv4 address. The default port is 7777.","ใช้ชื่อโฮสต์หรือ IPv4 ได้ โดยพอร์ตเริ่มต้นคือ 7777","可输入主机名或 IPv4 地址，默认端口为 7777")}</small>
       <button className="omp-modal-primary" disabled={busy||!normalizedAddress} onClick={()=>void addServer()}>{busy?t("Adding…","กำลังเพิ่ม…","正在添加…"):t("Add","เพิ่ม","添加")}</button>
     </section>}
     {modal==="join"&&joinServer&&<section className="omp-modal omp-join-modal" role="dialog" aria-modal="true" aria-label={t("Connect to server","เชื่อมต่อเซิร์ฟเวอร์","连接服务器")}>
       <button className="omp-modal-close" onClick={()=>setModal("none")} disabled={busy||settingsLocked} aria-label={t("Close","ปิด","关闭")}><X size={19}/></button>
       <Play className="omp-modal-play" size={27} fill="currentColor"/>
       <ProfilePanel key={"join-"+joinServer.key} t={t} server={joinServer} action={action} onClose={()=>setModal("none")} onSaved={()=>void load()}/>
     </section>}
     {modal==="settings"&&<section className="omp-modal omp-settings-modal" role="dialog" aria-modal="true" aria-label={t("Settings","ตั้งค่า","设置")}>
       <button className="omp-modal-close" onClick={()=>{if(!settingsLocked)setModal("none");}} disabled={settingsLocked} aria-label={t("Close","ปิด","关闭")}><X size={19}/></button>
       <nav className="omp-settings-tabs" role="tablist" aria-label={t("Settings sections","หมวดการตั้งค่า","设置分类")} onKeyDown={event=>{
          if(!["ArrowLeft","ArrowRight","Home","End"].includes(event.key))return;
          const items=Array.from(event.currentTarget.querySelectorAll<HTMLButtonElement>("button[role=tab]:not(:disabled)"));
          const current=items.indexOf(event.target as HTMLButtonElement);if(current<0)return;
          const next=event.key==="Home"?0:event.key==="End"?items.length-1:(current+(event.key==="ArrowRight"?1:-1)+items.length)%items.length;
          event.preventDefault();items[next].focus();const value=items[next].dataset.tab;if(value)setModalTab(value as ModalTab);
        }}>
          {(["general","languages","advanced"] as const).map(tab=><button key={tab} id={"omp-settings-tab-"+tab} data-tab={tab} role="tab" aria-controls="omp-settings-panel" data-dialog-autofocus={modalTab===tab} aria-selected={modalTab===tab} tabIndex={modalTab===tab?0:-1} className={modalTab===tab?"active":""} onClick={()=>setModalTab(tab)} disabled={settingsLocked}>{tab==="general"?t("General","ทั่วไป","常规"):tab==="languages"?t("Languages","ภาษา","语言"):t("Advanced","ขั้นสูง","高级")}</button>)}
        </nav>
        <div className="omp-settings-content" id="omp-settings-panel" role="tabpanel" aria-labelledby={"omp-settings-tab-"+modalTab} tabIndex={0}>
         {modalTab==="general"?<SettingsPanel t={t} onDirty={setSettingsLocked}/>:
          modalTab==="languages"?<div className="omp-language-panel">
            {([{id:"en",name:"English"},{id:"th",name:"ไทย"},{id:"zh",name:"简体中文"}] as const).map(item=><button key={item.id} className={language===item.id?"active":""} aria-pressed={language===item.id} disabled={settingsLocked} onClick={()=>void request("language.set",{language:item.id}).then(()=>setSnapshot(old=>old?({...old,language:item.id}):old)).catch(e=>setError(e instanceof Error?e.message:"Language could not be changed"))}>
              <span className="omp-radio" aria-hidden="true">{language===item.id&&<i/>}</span>{item.name}
            </button>)}
          </div>:
          <div className="omp-advanced-panel">
            <div className="omp-advanced-intro"><Settings size={22}/><span><b>{t("SA-MP Mobile","SA-MP Mobile","SA-MP Mobile")}</b><small>{t("Launcher tools and diagnostics","เครื่องมือ Launcher และการตรวจสอบ","启动器工具与诊断")}</small></span></div>
            <button onClick={()=>{setModal("none");setPage("mods");}}><Shield size={17}/>{t("Manage Workshop / Mods","จัดการ Workshop / ม็อด","管理模组")}</button>
            <button onClick={()=>{setModal("none");setPage("data");}}><Gamepad2 size={17}/>{t("Game Data / Verify files","ข้อมูลเกม / ตรวจสอบไฟล์","游戏数据 / 校验文件")}</button>
            <button onClick={()=>{setModal("none");setPage("gallery");}}><Images size={17}/>{t("Screenshot Gallery","แกลเลอรีภาพหน้าจอ","截图图库")}</button>
            <button onClick={()=>{setModal("none");setPage("diagnostics");}}><Activity size={17}/>{t("Diagnostics","การวินิจฉัย","诊断")}</button>
            <button onClick={()=>void action("offline").catch(()=>{})} disabled={settingsLocked}><Play size={17}/>{t("Start offline game","เริ่มเกมออฟไลน์","开始离线游戏")}</button>
            <small>{t("Android stores game data in the app's private storage. Desktop path and Windows executable options are not applicable here.","Android จัดเก็บข้อมูลเกมในพื้นที่ของแอป จึงไม่มี path และไฟล์ executable แบบ Windows","Android 将游戏数据保存在应用私有存储中，不适用 Windows 路径和可执行文件选项。")}</small>
          </div>}
       </div>
       <div className="omp-modal-foot"><span>SA-MP Mobile · {snapshot?.version||"-"}</span><button onClick={()=>{if(!settingsLocked)setModal("none");}} disabled={settingsLocked}>{t("Close","ปิด","关闭")}</button></div>
     </section>}
   </div>}
 </div>;
}

createRoot(document.getElementById("root")!).render(<App/>);
