import React,{useCallback,useEffect,useRef,useState} from "react";
import {Activity,RefreshCw,ShieldAlert} from "lucide-react";
import {request} from "./bridge";

type Translate=(en:string,th:string,zh:string)=>string;
type Source="client"|"aml"|"monet"|"cleo";
type Report={version:string;code:number;android:string;sdk:number;abi:string;free:string;present:boolean;log:string};
const sources:{id:Source;en:string;th:string;zh:string}[]=[
 {id:"client",en:"Client",th:"ตัวเกม",zh:"客户端"},
 {id:"aml",en:"Android log",th:"Android log",zh:"Android 日志"},
 {id:"monet",en:"MonetLoader",th:"MonetLoader",zh:"MonetLoader"},
 {id:"cleo",en:"CLEO",th:"CLEO",zh:"CLEO"}
];
export function DiagnosticsPanel({t}:{t:Translate}){
 const [source,setSource]=useState<Source>("client"),[report,setReport]=useState<Report|null>(null);
 const [loading,setLoading]=useState(false),[error,setError]=useState("");
 const requestId=useRef(0),translator=useRef(t);
 translator.current=t;
 const load=useCallback(async(next:Source)=>{
  const id=++requestId.current;
  setLoading(true);setError("");setReport(null);setSource(next);
  try{
   const value=await request<Report>("diagnostics.report",{source:next});
   if(id===requestId.current)setReport(value);
  }catch(e){
   if(id===requestId.current)setError(e instanceof Error?e.message:translator.current("Diagnostics unavailable","อ่านข้อมูลตรวจสอบไม่ได้","诊断信息不可用"));
  }finally{
   if(id===requestId.current)setLoading(false);
  }
 },[]);
 useEffect(()=>{void load("client");return()=>{requestId.current+=1;};},[load]);
 return <section className="omp-diagnostics-page">
  <div className="omp-diagnostics-toolbar"><div><b>{t("Diagnostics","การวินิจฉัย","诊断")}</b><span>{t("Local device information and filtered recent logs","ข้อมูลเครื่องและ log ล่าสุดที่ผ่านการกรอง","设备信息和经过筛选的近期日志")}</span></div><button className="omp-panel-action" onClick={()=>void load(source)} disabled={loading}><RefreshCw size={15}/>{t("Refresh","รีเฟรช","刷新")}</button></div>
  <nav className="omp-diagnostics-sources" aria-label={t("Log source","แหล่ง log","日志来源")}>{sources.map(item=><button key={item.id} className={source===item.id?"active":""} aria-pressed={source===item.id} onClick={()=>void load(item.id)} disabled={loading}>{t(item.en,item.th,item.zh)}</button>)}</nav>
  {error&&<div className="omp-gallery-message error" role="alert">{error}</div>}
  {loading&&!report&&<div className="omp-gallery-empty" role="status" aria-live="polite">{t("Reading diagnostics…","กำลังอ่านข้อมูล…","正在读取诊断信息…")}</div>}
  {report&&<>
   <dl className="omp-diagnostics-facts">
    <div><dt>{t("App version","เวอร์ชันแอป","应用版本")}</dt><dd>{report.version} ({report.code})</dd></div>
    <div><dt>{t("Android","Android","Android")}</dt><dd>{report.android} · API {report.sdk}</dd></div>
    <div><dt>{t("Architecture","สถาปัตยกรรม","架构")}</dt><dd>{report.abi}</dd></div>
    <div><dt>{t("Free storage","พื้นที่ว่าง","可用存储")}</dt><dd>{report.free}</dd></div>
   </dl>
   <div className="omp-diagnostics-log"><header><span><Activity size={15}/>{t("Filtered log excerpt","ข้อความ log ที่กรองแล้ว","筛选后的日志片段")}</span><span>{report.present?t("Log file found","พบไฟล์ log","找到日志文件"):t("No log file","ไม่พบไฟล์ log","没有日志文件")}</span></header>
    {report.log?<pre>{report.log}</pre>:<div className="omp-diagnostics-empty"><ShieldAlert size={18}/>{report.present?t("No matching warning or error lines in the recent log segment.","ไม่พบข้อความเตือนหรือข้อผิดพลาดในช่วง log ล่าสุด","近期日志中没有匹配的警告或错误"):t("This source has no log file yet.","แหล่งนี้ยังไม่มีไฟล์ log","此来源尚无日志文件")}</div>}
   </div>
   <p className="omp-diagnostics-note">{t("Sensitive values, IP addresses, URLs and file paths are removed before logs reach this screen.","ระบบกรองข้อมูลลับ, IP, URL และ path ก่อนส่ง log มาแสดง","日志显示前会移除敏感值、IP 地址、URL 和文件路径")}</p>
  </>}
 </section>;
}
