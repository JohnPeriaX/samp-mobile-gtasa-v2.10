import React,{useCallback,useEffect,useRef,useState} from "react";
import {ArrowLeft,ArrowRight,Download,Images,RefreshCw,Share2,X} from "lucide-react";
import {request} from "./bridge";
import {installDialogFocus} from "./focus";

type Translate=(en:string,th:string,zh:string)=>string;
type Shot={id:string;name:string;modified:number};
type Page={offset:number;total:number;pageSize:number;items:Shot[];canExport:boolean};
type ImageResult={mime:string;data:string};

function Tile({shot,onOpen}:{shot:Shot;onOpen:(shot:Shot,trigger:HTMLElement)=>void}){
 const [src,setSrc]=useState("");
 const [failed,setFailed]=useState(false);
 useEffect(()=>{
  let active=true;
  request<ImageResult>("gallery.image",{id:shot.id,preview:false}).then(v=>{if(active)setSrc("data:"+v.mime+";base64,"+v.data);}).catch(()=>{if(active)setFailed(true);});
  return()=>{active=false;};
 },[shot.id]);
 return <button className="omp-gallery-tile" onClick={e=>onOpen(shot,e.currentTarget)} aria-label={"Preview "+shot.name}>
  <span className="omp-gallery-thumb">{src?<img src={src} alt="" loading="lazy"/>:failed?<span>!</span>:<Images size={24}/>}</span>
  <span className="omp-gallery-name" title={shot.name}>{shot.name}</span>
  <time>{new Date(shot.modified).toLocaleString()}</time>
 </button>;
}

export function GalleryPanel({t,onBusy}:{t:Translate;onBusy:(busy:boolean)=>void}){
 const [data,setData]=useState<Page|null>(null),[offset,setOffset]=useState(0);
 const [loading,setLoading]=useState(false),[working,setWorking]=useState(false);
 const [error,setError]=useState(""),[notice,setNotice]=useState("");
 const [preview,setPreview]=useState<Shot|null>(null),[previewSrc,setPreviewSrc]=useState(""),[previewLoading,setPreviewLoading]=useState(false);
 const previewRequest=useRef(0),workingRef=useRef(false),previewReturnFocus=useRef<HTMLElement|null>(null);
 workingRef.current=working;
 const load=useCallback(async(next=0)=>{
  setLoading(true);setError("");setNotice("");
  try{const value=await request<Page>("gallery.snapshot",{offset:next});setData(value);setOffset(value.offset);}
  catch(e){setError(e instanceof Error?e.message:t("Gallery could not be loaded","โหลดแกลเลอรีไม่สำเร็จ","无法加载图库"));}
  finally{setLoading(false);}
 },[t]);
 useEffect(()=>{void load(0);},[load]);
 const closePreview=useCallback(()=>{setPreview(null);previewRequest.current++;setPreviewSrc("");setPreviewLoading(false);},[]);
 useEffect(()=>()=>{previewRequest.current++;},[]);
 const open=async(shot:Shot,trigger?:HTMLElement)=>{
  previewReturnFocus.current=trigger??(document.activeElement instanceof HTMLElement?document.activeElement:null);
  const token=++previewRequest.current;
  setPreview(shot);setPreviewSrc("");setPreviewLoading(true);setError("");
  try{
   const value=await request<ImageResult>("gallery.image",{id:shot.id,preview:true});
   if(token===previewRequest.current)setPreviewSrc("data:"+value.mime+";base64,"+value.data);
  }catch(e){if(token===previewRequest.current)setError(e instanceof Error?e.message:t("Preview unavailable","เปิดภาพตัวอย่างไม่ได้","预览不可用"));}
  finally{if(token===previewRequest.current)setPreviewLoading(false);}
 };
 useEffect(()=>{
  if(!preview)return;
  const dialog=document.querySelector<HTMLElement>(".omp-gallery-overlay [role=dialog]");
  if(!dialog)return;
  return installDialogFocus(dialog,()=>{if(!workingRef.current)closePreview();},previewReturnFocus.current);
 },[preview,closePreview]);
 const act=async(method:"gallery.share"|"gallery.export")=>{
  if(!preview||working)return;
  workingRef.current=true;setWorking(true);onBusy(true);setError("");setNotice("");
  try{
   await request(method,{id:preview.id,confirmed:true});
   if(method==="gallery.export")setNotice(t("Saved to Pictures / SAMP-Mobile.","บันทึกลง Pictures / SAMP-Mobile แล้ว","已保存到 Pictures / SAMP-Mobile"));
  }catch(e){setError(e instanceof Error?e.message:t("Screenshot action failed","ดำเนินการกับภาพไม่สำเร็จ","截图操作失败"));}
  finally{workingRef.current=false;setWorking(false);onBusy(false);}
 };
 const pageCount=data?Math.max(1,Math.ceil(data.total/data.pageSize)):1;
 return <section className="omp-gallery-page">
  <div className="omp-gallery-toolbar"><div><b>{t("Screenshots","ภาพหน้าจอ","屏幕截图")}</b><span>{data?data.total+" "+t("images","ภาพ","张图片"):t("Reading SAMP/screens","กำลังอ่าน SAMP/screens","正在读取 SAMP/screens")}</span></div><button className="omp-panel-action" onClick={()=>void load(offset)} disabled={loading||working}><RefreshCw size={15}/>{t("Refresh","รีเฟรช","刷新")}</button></div>
  {error&&<div className="omp-gallery-message error" role="alert">{error}</div>}
  {notice&&<div className="omp-gallery-message" role="status">{notice}</div>}
  {loading&&!data&&<div className="omp-gallery-empty" role="status" aria-live="polite">{t("Loading screenshots…","กำลังโหลดภาพหน้าจอ…","正在加载截图…")}</div>}
  {data?.items.length===0&&!loading&&<div className="omp-gallery-empty"><Images size={30}/><b>{t("No screenshots yet","ยังไม่มีภาพหน้าจอ","暂无截图")}</b><span>{t("Screenshots saved by the game will appear here.","ภาพหน้าจอที่เกมบันทึกจะปรากฏในหน้านี้","游戏保存的截图会显示在这里")}</span></div>}
  {!!data?.items.length&&<div className="omp-gallery-grid">{data.items.map(shot=><Tile key={shot.id} shot={shot} onOpen={open}/>)}</div>}
  <div className="omp-gallery-pagination"><span>{t("Page","หน้า","页")} {Math.floor(offset/(data?.pageSize||12))+1} / {pageCount}</span><div>
   <button onClick={()=>void load(Math.max(0,offset-(data?.pageSize||12)))} disabled={loading||working||offset===0} aria-label={t("Previous page","หน้าก่อน","上一页")}><ArrowLeft size={16}/></button>
   <button onClick={()=>void load(offset+(data?.pageSize||12))} disabled={loading||working||!data||offset+(data?.pageSize||12)>=data.total} aria-label={t("Next page","หน้าถัดไป","下一页")}><ArrowRight size={16}/></button>
  </div></div>
  {preview&&<div className="omp-gallery-overlay" onMouseDown={e=>{if(e.target===e.currentTarget&&!working){setPreview(null);previewRequest.current++;setPreviewSrc("");setPreviewLoading(false);}}}>
   <section className="omp-gallery-preview" role="dialog" aria-modal="true" aria-label={preview.name}>
    <header><span title={preview.name}>{preview.name}</span><button onClick={()=>{setPreview(null);previewRequest.current++;setPreviewSrc("");setPreviewLoading(false);}} disabled={working} aria-label={t("Close preview","ปิดภาพตัวอย่าง","关闭预览")}><X size={19}/></button></header>
    <div className="omp-gallery-preview-image">{previewSrc?<img src={previewSrc} alt={preview.name}/>:previewLoading?<span>{t("Loading preview…","กำลังเปิดภาพ…","正在加载预览…")}</span>:<span>{t("Preview unavailable","ภาพตัวอย่างไม่พร้อม","预览不可用")}</span>}</div>
    <footer><button onClick={()=>void act("gallery.share")} disabled={working||!previewSrc}><Share2 size={15}/>{t("Share","แชร์","分享")}</button>
     {data?.canExport&&<button className="primary" onClick={()=>void act("gallery.export")} disabled={working||!previewSrc}><Download size={15}/>{working?t("Saving…","กำลังบันทึก…","正在保存…"):t("Save to Photos","บันทึกลงรูปภาพ","保存到照片")}</button>}
    </footer>
   </section>
  </div>}
 </section>;
}
