import {useEffect,useRef,useState} from "react";
import {HardDrive,RefreshCw,ArrowUpRight,CheckCircle2,AlertTriangle} from "lucide-react";
import {request} from "./bridge";
import type {Translate} from "./panels";
type Report={edition:string;ok:number;missing:number;invalid:number;skipped:number;coreReady:boolean;size:string;free:string;fullAudio:boolean;items:{path:string;label:string;status:string;size:string}[]};
type ImportStatus={state:string;percent:number;files:number;message:string;bundled:boolean};
export function DataPanel({t,onBusy}:{t:Translate;onBusy:(v:boolean)=>void}){
 const [edition,setEdition]=useState("LITE"),[report,setReport]=useState<Report|null>(null),[busy,setBusy]=useState(true),[error,setError]=useState(""),[issues,setIssues]=useState(false),[refresh,setRefresh]=useState(0);
 const [job,setJob]=useState<ImportStatus|null>(null),[confirm,setConfirm]=useState<"pick"|"bundle"|null>(null);
 const [starting,setStarting]=useState(false);
 const importing=starting||job?.state==="picking"||job?.state==="running";
 const previousState=useRef("idle"),statusBusy=useRef(false);
 const updateJob=(j:ImportStatus)=>{
  const previous=previousState.current;previousState.current=j.state;setJob(j);
  if((previous==="picking"||previous==="running")&&j.state!=="picking"&&j.state!=="running")setRefresh(v=>v+1);
 };
 useEffect(()=>{onBusy(!!importing||busy);return()=>onBusy(false);},[importing,busy,onBusy]);
 useEffect(()=>{let alive=true;
  const poll=()=>{if(document.visibilityState!=="visible"||statusBusy.current)return;statusBusy.current=true;
   void request<ImportStatus>("data.import.status").then(j=>{if(alive)updateJob(j);}).catch(()=>{}).finally(()=>{statusBusy.current=false;});
  };
  poll();document.addEventListener("visibilitychange",poll);
  const timer=window.setInterval(()=>{if(importing)poll();},1000);
  return()=>{alive=false;window.clearInterval(timer);document.removeEventListener("visibilitychange",poll);};
 },[importing]);
 const start=async()=>{if(!confirm||busy||importing)return;setStarting(true);setError("");
  try{const j=await request<ImportStatus>("data.import."+confirm,{confirmed:true});updateJob(j);setConfirm(null);}
  catch(e){setError(e instanceof Error?e.message:"Unavailable");try{updateJob(await request<ImportStatus>("data.import.status"));}catch{}}
  finally{setStarting(false);}
 };
 useEffect(()=>{let alive=true;setBusy(true);setError("");setReport(null);
 request<Report>("data.report",{edition}).then(r=>{if(alive)setReport(r);}).catch(e=>{if(alive)setError(e.message);}).finally(()=>{if(alive)setBusy(false);});return()=>{alive=false;};},[edition,refresh]);
 return <section className="content panel-page"><div className="section-heading top"><div><div className="eyebrow"><span/>{t("INSTALLATION","การติดตั้ง","安装")}</div><h1>{t("Game library","คลังไฟล์เกม","游戏库")}</h1></div><button className="outline" onClick={()=>setConfirm("pick")} disabled={busy||importing}>{t("Import ZIP","นำเข้า ZIP","导入 ZIP")}<ArrowUpRight size={16}/></button></div>
 <div className="toolbar"><div className="tabs">{["LITE","FULL"].map(v=><button key={v} className={v===edition?"chosen":""} disabled={busy||importing} onClick={()=>setEdition(v)}>{v}</button>)}</div><button className="outline" disabled={busy||importing} onClick={()=>setRefresh(v=>v+1)}><RefreshCw size={16}/>{t("Verify files","ตรวจไฟล์","校验文件")}</button></div>
 {job?.bundled&&<button className="outline mb-3" disabled={busy||importing} onClick={()=>setConfirm("bundle")}>{t("Extract bundled data","แตกไฟล์ที่มากับ APK","解压内置数据")}</button>}
 {confirm&&<div className="form-card mb-3"><p>{t("Import may overwrite existing game files. Continue only with game data you are entitled to use.","การนำเข้าอาจเขียนทับไฟล์เกมเดิม ใช้เฉพาะไฟล์ที่คุณมีสิทธิ์ใช้งาน","导入可能覆盖游戏文件，请仅使用合法拥有的数据")}</p><div className="form-actions"><button className="outline" onClick={()=>setConfirm(null)}>{t("Cancel","ยกเลิก","取消")}</button><button className="primary" onClick={()=>void start()} disabled={busy||importing}>{t("Confirm import","ยืนยันนำเข้า","确认导入")}</button></div></div>}
 {job&&job.state!=="idle"&&<div className="form-card mb-3"><b>{job.state} · {job.files} {t("files","ไฟล์","文件")}</b>{importing&&<progress max={100} value={job.percent>=0?job.percent:undefined} aria-label={t("Game data import progress","ความคืบหน้าการนำเข้าไฟล์เกม","游戏数据导入进度")}/>}<p>{job.message}</p>{job.state==="running"&&<button className="outline" onClick={()=>void request("data.import.cancel").catch(()=>{})}>{t("Cancel extraction","ยกเลิกแตกไฟล์","取消解压")}</button>}</div>}
 {error&&<div role="alert" className="panel-alert">{error}</div>}
 {busy?<div className="form-card" role="status" aria-live="polite"><HardDrive size={24} aria-hidden="true"/><p>{t("Checking local game files…","กำลังตรวจไฟล์เกม…","正在检查游戏文件…")}</p></div>:report&&<>
 <div className="library-summary"><div className="form-card"><div className="form-intro"><span className="quick-icon">{report.missing+report.invalid===0?<CheckCircle2/>:<AlertTriangle/>}</span><div><h2>{report.missing+report.invalid===0?t("Verification passed","ตรวจสอบผ่าน","校验通过"):t("Files need attention","พบไฟล์ที่ต้องตรวจสอบ","文件需要处理")}</h2><p>{report.coreReady?t("Core files detected","พบไฟล์หลัก","核心文件已检测"):t("Core files incomplete","ไฟล์หลักไม่ครบ","核心文件不完整")}</p></div></div></div><div className="form-card library-size"><small>{t("Installed / Free","ติดตั้งแล้ว / พื้นที่ว่าง","已安装 / 可用")}</small><b>{report.size} / {report.free}</b></div></div>
 <div className="library-metrics">{[[t("Passed","ผ่าน","通过"),report.ok],[t("Missing","ขาด","缺失"),report.missing],[t("Invalid","เสียหาย","无效"),report.invalid],[t("Skipped","ข้าม","跳过"),report.skipped]].map(([label,n])=><div key={label}><small>{label}</small><b>{n}</b></div>)}</div>
 <div className="section-heading"><h2>{t("File report","รายงานไฟล์","文件报告")}</h2><label className="filter-check"><input type="checkbox" checked={issues} onChange={e=>setIssues(e.target.checked)}/>{t("Issues only","เฉพาะปัญหา","仅问题")}</label></div>
 <div className="form-card library-list">{report.items.filter(x=>!issues||x.status==="MISSING"||x.status==="INVALID").map(x=><div className="library-row" key={x.path}><div><b>{x.path}</b><small>{x.size}</small></div><span className={"file-status "+x.status.toLowerCase()}>{x.status}</span></div>)}</div>
 </>}</section>;
}
