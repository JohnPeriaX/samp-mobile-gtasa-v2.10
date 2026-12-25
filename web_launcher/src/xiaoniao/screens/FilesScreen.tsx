import {useCallback, useEffect, useState} from "react";
import {HardDrive, RefreshCw, CheckCircle2, AlertTriangle, ArrowUpRight} from "lucide-react";
import {request} from "../../bridge";
import type {Translate} from "../../panels";

type Report={edition:string;ok:number;missing:number;invalid:number;skipped:number;coreReady:boolean;size:string;free:string;fullAudio:boolean;items:{path:string;label:string;status:string;size:string}[]};
type ImportStatus={state:string;percent:number;files:number;message:string;bundled:boolean};

function parseSize(text:string):number|null{
  const m=/^\s*([\d.]+)\s*([KMGT]?i?B)\s*$/i.exec(text||"");
  if(!m)return null;
  const n=Number(m[1]);const unit=m[2].toUpperCase();
  const mult:Record<string,number>={"B":1,"KB":1024,"KIB":1024,"MB":1024**2,"MIB":1024**2,"GB":1024**3,"GIB":1024**3,"TB":1024**4,"TIB":1024**4};
  return Number.isFinite(n)?n*(mult[unit]??1):null;
}

export function FilesScreen({t,onBusy}:{t:Translate;onBusy:(busy:boolean)=>void}){
  const [edition,setEdition]=useState("LITE");
  const [report,setReport]=useState<Report|null>(null);
  const [busy,setBusy]=useState(true);
  const [error,setError]=useState("");
  const [issues,setIssues]=useState(false);
  const [refresh,setRefresh]=useState(0);
  const [job,setJob]=useState<ImportStatus|null>(null);
  const [confirm,setConfirm]=useState<"pick"|"bundle"|null>(null);
  const [starting,setStarting]=useState(false);

  const importing=starting||job?.state==="picking"||job?.state==="running";
  useEffect(()=>{onBusy(!!importing||busy);return()=>onBusy(false);},[importing,busy,onBusy]);

  useEffect(()=>{let alive=true;setBusy(true);setError("");setReport(null);
    request<Report>("data.report",{edition}).then(r=>{if(alive)setReport(r);})
      .catch(e=>{if(alive)setError(e instanceof Error?e.message:"Unavailable");})
      .finally(()=>{if(alive)setBusy(false);});
    return()=>{alive=false;};
  },[edition,refresh]);

  useEffect(()=>{let alive=true;
    const poll=()=>{if(document.visibilityState!=="visible")return;
      void request<ImportStatus>("data.import.status").then(j=>{if(alive)setJob(j);}).catch(()=>{});};
    poll();
    const timer=window.setInterval(()=>{if(importing)poll();},1000);
    return()=>{alive=false;window.clearInterval(timer);};
  },[importing]);

  const start=async()=>{if(!confirm||busy||importing)return;setStarting(true);setError("");
    try{const j=await request<ImportStatus>("data.import."+confirm,{confirmed:true});setJob(j);setConfirm(null);}
    catch(e){setError(e instanceof Error?e.message:"Unavailable");}
    finally{setStarting(false);}
  };

  const used=report?parseSize(report.size):null;
  const free=report?parseSize(report.free):null;
  /* The ring class set only exists in 5% steps; snap so the class always resolves. */
  const pct=used!==null&&free!==null&&used+free>0?Math.min(100,Math.round((used/(used+free))*20)*5):0;

  return <section className="xn-panel xn-glass" aria-label="Files">
    <div className="xn-panel-head">
      <div><h1>{t("Files","ไฟล์","文件")}</h1><p>{t("Game files and storage","ไฟล์เกมและพื้นที่จัดเก็บ","游戏文件与存储")}</p></div>
      <div className="xn-row">
        <button type="button" className="xn-btn" disabled={busy||importing} onClick={()=>setRefresh(v=>v+1)}><RefreshCw size={15}/>{t("Verify","ตรวจสอบ","校验")}</button>
        <button type="button" className="xn-btn primary" disabled={busy||importing} onClick={()=>setConfirm("pick")}><ArrowUpRight size={15}/>{t("Import ZIP","นำเข้า ZIP","导入 ZIP")}</button>
      </div>
    </div>
    <div className="xn-panel-body">
      {error&&<div role="alert" className="xn-badge bad xn-alert-row">{error}</div>}
      {confirm&&<div className="xn-card xn-glass">
        <p className="xn-fs12 xn-muted">{t("Import may overwrite existing game files. Continue only with game data you are entitled to use.","การนำเข้าอาจเขียนทับไฟล์เกมเดิม ใช้เฉพาะไฟล์ที่คุณมีสิทธิ์ใช้งาน","导入可能覆盖现有游戏文件，请仅使用您有权使用的数据。")}</p>
        <div className="xn-row-end">
          <button type="button" className="xn-btn" onClick={()=>setConfirm(null)}>{t("Cancel","ยกเลิก","取消")}</button>
          <button type="button" className="xn-btn primary" disabled={busy||importing} onClick={()=>void start()}>{t("Confirm import","ยืนยันนำเข้า","确认导入")}</button>
        </div>
      </div>}
      {job&&job.state!=="idle"&&<div className="xn-card xn-glass">
        <b className="xn-fs12">{job.state} · {job.files} {t("files","ไฟล์","文件")}</b>
        {importing&&<progress max={100} value={job.percent>=0?job.percent:undefined} className="xn-progress"/>}
        <p className="xn-fs11 xn-muted xn-mt6">{job.message}</p>
      </div>}
      {busy&&!report&&<div className="xn-empty" role="status" aria-live="polite">{t("Checking local game files…","กำลังตรวจไฟล์เกม…","正在检查本地游戏文件…")}</div>}
      {report&&<>
        <div className="xn-card xn-glass xn-card-row16">
          <div className={"xn-ring xn-ring-pct xn-pct-"+pct}><span>{pct}%</span></div>
          <div className="xn-grow">
            <div className="xn-center">
              {report.missing+report.invalid===0?<CheckCircle2 size={18} color="var(--xn-ok)"/>:<AlertTriangle size={18} color="var(--xn-warn)"/>}
              <b className="xn-fs14">{report.missing+report.invalid===0?t("Verification passed","ตรวจสอบผ่าน","校验通过"):t("Files need attention","มีไฟล์ที่ต้องตรวจสอบ","文件需要处理")}</b>
            </div>
            <div className="xn-stat-row"><span>{t("Installed","ติดตั้งแล้ว","已安装")}</span><b>{report.size}</b></div>
            <div className="xn-stat-row"><span>{t("Free space","พื้นที่ว่าง","可用空间")}</span><b>{report.free}</b></div>
            <div className="xn-stat-row"><span>{t("Core files","ไฟล์หลัก","核心文件")}</span>
              <span className={"xn-badge "+(report.coreReady?"ok":"bad")}>{report.coreReady?t("Ready","พร้อม","就绪"):t("Incomplete","ไม่ครบ","不完整")}</span></div>
          </div>
        </div>
        <div className="xn-grid-4">
          {[[t("Passed","ผ่าน","通过"),report.ok,"ok"],[t("Missing","ขาด","缺失"),report.missing,"bad"],[t("Invalid","เสียหาย","无效"),report.invalid,"warn"],[t("Skipped","ข้าม","跳过"),report.skipped,""]].map(([label,n,tone])=>
            <div key={String(label)} className="xn-card xn-glass xn-card-stat">
              <small className="xn-fs10 xn-muted">{label}</small>
              <b className="xn-fs20">{n}</b>
            </div>)}
        </div>
        <div className="xn-card xn-glass xn-card-tight">
          <div className="xn-between-mb">
            <b className="xn-fs12">{t("File report","รายงานไฟล์","文件报告")}</b>
            <label className="xn-check-label">
              <input type="checkbox" checked={issues} onChange={e=>setIssues(e.target.checked)}/>{t("Issues only","เฉพาะปัญหา","仅问题")}
            </label>
          </div>
          {report.items.filter(x=>!issues||x.status==="MISSING"||x.status==="INVALID").map(x=>
            <div key={x.path} className="xn-stat-row">
              <div className="xn-col"><b className="xn-fs11 xn-block xn-wrap-anywhere">{x.path}</b>
                <small className="xn-fs10 xn-muted">{x.size}</small></div>
              <span className={"xn-badge "+(x.status==="OK"?"ok":x.status==="MISSING"||x.status==="INVALID"?"bad":"warn")}>{x.status}</span>
            </div>)}
        </div>
      </>}
    </div>
  </section>;
}
