import {useEffect, useState} from "react";
import {Copy, MessageCircle, Activity, Check, HardDrive, Hash, Info} from "lucide-react";
import {request} from "../../bridge";
import type {Translate} from "../../panels";
import {DiagnosticsPanel} from "../../diagnosticsPanel";

const QQ_GROUP="1975355556";
const QQ_OWNER="gtasamp2005";

type StorageReport={size?:string;free?:string};

function parseSize(text:string|undefined):number|null{
  const m=/^\s*([\d.]+)\s*([KMGT]?i?B)\s*$/i.exec(text||"");
  if(!m)return null;
  const n=Number(m[1]);const unit=m[2].toUpperCase();
  const mult:Record<string,number>={"B":1,"KB":1024,"KIB":1024,"MB":1024**2,"MIB":1024**2,"GB":1024**3,"GIB":1024**3,"TB":1024**4,"TIB":1024**4};
  return Number.isFinite(n)?n*(mult[unit]??1):null;
}

export function CommunityScreen({t,version}:{t:Translate;version:string}){
  const [copied,setCopied]=useState("");
  const [showLogs,setShowLogs]=useState(false);
  const [report,setReport]=useState<StorageReport|null>(null);

  useEffect(()=>{
    let alive=true;
    request<StorageReport>("data.report",{edition:"LITE"}).then(r=>{if(alive)setReport(r);}).catch(()=>{});
    return()=>{alive=false;};
  },[]);

  const copy=async(value:string,label:string)=>{
    try{
      if(navigator.clipboard?.writeText)await navigator.clipboard.writeText(value);
      else{
        const field=document.createElement("textarea");field.value=value;document.body.appendChild(field);
        field.select();document.execCommand("copy");field.remove();
      }
      setCopied(label);
      window.setTimeout(()=>setCopied(""),1600);
    }catch{setCopied("");}
  };

  const used=parseSize(report?.size),free=parseSize(report?.free);
  const pct=used!==null&&free!==null&&used+free>0?Math.min(100,Math.round((used/(used+free))*20)*5):0;

  return <section className="xn-community" aria-label="Community">
    <div className="xn-community-body">
      <div className="xn-community-col">
        <div className="xn-card xn-glass">
          <div className="xn-community-brand">
            <span className="xn-brand-mark" aria-hidden="true">XN</span>
            <div className="xn-community-name">
              <b>XiaoNiao SAMP</b>
              <p>{t("SA-MP / open.mp mobile client","ไคลเอนต์มือถือ SA-MP / open.mp","SA-MP / open.mp 移动端客户端")} · {version||"-"}</p>
            </div>
          </div>
        </div>

        <div className="xn-card xn-glass">
          <div className="xn-sec-head">{t("Contact","ติดต่อ","联系")}</div>
          <div className="xn-community-link">
            <span className="xn-row-icon" aria-hidden="true"><MessageCircle size={17}/></span>
            <div className="xn-grow">
              <small>{t("Official QQ group","กลุ่ม QQ ทางการ","官方 QQ 群")}</small>
              <b>{QQ_GROUP}</b>
            </div>
            <div className="xn-community-copy">
              <button type="button" className="xn-icon-btn" aria-label="Copy QQ group" onClick={()=>void copy(QQ_GROUP,"qq")}>
                {copied==="qq"?<Check size={14}/>:<Copy size={14}/>}
              </button>
              <span>{copied==="qq"?t("Copied","คัดลอกแล้ว","已复制"):t("Copy","คัดลอก","复制")}</span>
            </div>
          </div>
          <div className="xn-community-link">
            <span className="xn-row-icon" aria-hidden="true"><Hash size={17}/></span>
            <div className="xn-grow">
              <small>{t("QQ channel","ช่อง QQ","QQ 频道")}</small>
              <b>{QQ_OWNER}</b>
            </div>
            <div className="xn-community-copy">
              <button type="button" className="xn-icon-btn" aria-label="Copy QQ owner" onClick={()=>void copy(QQ_OWNER,"owner")}>
                {copied==="owner"?<Check size={14}/>:<Copy size={14}/>}
              </button>
              <span>{copied==="owner"?t("Copied","คัดลอกแล้ว","已复制"):t("Copy","คัดลอก","复制")}</span>
            </div>
          </div>
          <div className="xn-community-link">
            <span className="xn-row-icon" aria-hidden="true"><Info size={17}/></span>
            <div className="xn-grow">
              <small>{t("About","เกี่ยวกับ","关于")}</small>
              <b>{t("SA-MP Mobile client","ไคลเอนต์ SA-MP บนมือถือ","SA-MP 移动端客户端")}</b>
            </div>
          </div>
        </div>
      </div>

      <div className="xn-community-col">
        <div className="xn-card xn-glass">
          <div className="xn-row-between">
            <b className="xn-section-title-row"><HardDrive size={15}/>{t("Storage","พื้นที่จัดเก็บ","存储占用")}</b>
          </div>
          <div className="xn-storage xn-mt10">
            <div className={"xn-ring xn-ring-pct xn-pct-"+pct}><span>{pct}%</span></div>
            <div className="xn-storage-legend">
              <div><i className="xn-dot" aria-hidden="true"/>{t("Game data","ข้อมูลเกม","游戏数据")}<b>{report?.size??"—"}</b></div>
              <div><i className="xn-dot" aria-hidden="true"/>{t("Free space","พื้นที่ว่าง","可用空间")}<b>{report?.free??"—"}</b></div>
            </div>
          </div>
        </div>

        <div className="xn-card xn-glass">
          <div className="xn-row-between">
            <b className="xn-section-title-row"><Activity size={15}/>{t("Runtime logs","บันทึกการทำงาน","运行日志")}</b>
            <button type="button" className="xn-btn" onClick={()=>setShowLogs(v=>!v)}>{showLogs?t("Hide","ซ่อน","隐藏"):t("Show","แสดง","显示")}</button>
          </div>
          {showLogs&&<div className="xn-logs-wrap"><DiagnosticsPanel t={t}/></div>}
        </div>
      </div>
    </div>
  </section>;
}
