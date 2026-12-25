import {useEffect, useState} from "react";
import {Wrench, Shield, Images, Activity, Settings as SettingsIcon} from "lucide-react";
import type {Translate} from "../../panels";
import {Workshop} from "../../workshop";
import {GalleryPanel} from "../../galleryPanel";
import {DiagnosticsPanel} from "../../diagnosticsPanel";

type Tool = "menu" | "mods" | "gallery" | "diagnostics";

export function ToolsScreen({t,onBusy,onOpenSettings,request}:{
  t:Translate;onBusy:(busy:boolean)=>void;onOpenSettings:()=>void;
  request?:{tool:string;n:number}|null;
}){
  const [tool,setTool]=useState<Tool>("menu");
  useEffect(()=>{if(request?.tool)setTool(request.tool as Tool);},[request]);
  const items:{id:Tool;en:string;th:string;zh:string;icon:typeof Wrench;hint:string}[]=[
    {id:"mods",en:"Workshop",th:"ม็อด",zh:"工坊",icon:Shield,hint:t("Manage ModLoader, AML, Monet and CLEO","จัดการ ModLoader, AML, Monet และ CLEO","管理 ModLoader、AML、Monet 和 CLEO")},
    {id:"gallery",en:"Gallery",th:"แกลเลอรี",zh:"图库",icon:Images,hint:t("Screenshots saved by the game","ภาพหน้าจอที่บันทึกจากเกม","游戏保存的截图")},
    {id:"diagnostics",en:"Diagnostics",th:"การวินิจฉัย",zh:"诊断",icon:Activity,hint:t("Device info and recent logs","ข้อมูลอุปกรณ์และ log ล่าสุด","设备信息与最近日志")},
  ];

  return <section className="xn-panel xn-glass" aria-label="Tools">
    <div className="xn-panel-head">
      {tool==="menu"
        ?<div><h1>{t("Tools","เครื่องมือ","工具")}</h1><p>{t("Utilities and extras","ยูทิลิตี้และเครื่องมือเสริม","实用工具与扩展")}</p></div>
        :<div><h1>{tool==="mods"?t("Workshop","ม็อด","工坊"):tool==="gallery"?t("Gallery","แกลเลอรี","图库"):t("Diagnostics","การวินิจฉัย","诊断")}</h1><p>{items.find(item=>item.id===tool)?.hint}</p></div>}
      {tool!=="menu"&&<button type="button" className="xn-btn" onClick={()=>setTool("menu")}>{t("Back","กลับ","返回")}</button>}
    </div>
    <div className="xn-panel-body">
      {tool==="menu"&&<>
        <div className="xn-grid-auto">
          {items.map(item=>{
            const Icon=item.icon;
            return <button key={item.id} type="button" className="xn-card xn-glass xn-tile"
              onClick={()=>setTool(item.id)}>
              <span className="xn-rail-icon" aria-hidden="true"><Icon size={19}/></span>
              <span className="xn-tile-text">
                <b>{t(item.en,item.th,item.zh)}</b>
                <small>{item.hint}</small>
              </span>
            </button>;
          })}
          <button type="button" className="xn-card xn-glass xn-tile" onClick={onOpenSettings}>
            <span className="xn-rail-icon" aria-hidden="true"><SettingsIcon size={19}/></span>
            <span className="xn-tile-text">
              <b>{t("Game settings","ตั้งค่าเกม","游戏设置")}</b>
              <small>{t("Graphics, camera, controls and audio","กราฟิก กล้อง การควบคุม และเสียง","画面、镜头、控制与音频")}</small>
            </span>
          </button>
        </div>
      </>}
      {tool!=="menu"&&<div className="omp-subpage xn-legacy-embed">
        {tool==="mods"&&<Workshop t={t} onBusy={onBusy}/>}
        {tool==="gallery"&&<GalleryPanel t={t} onBusy={onBusy}/>}
        {tool==="diagnostics"&&<DiagnosticsPanel t={t}/>}
      </div>}
    </div>
  </section>;
}
