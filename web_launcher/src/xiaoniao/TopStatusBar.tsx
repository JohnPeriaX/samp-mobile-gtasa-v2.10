import {useEffect, useState} from "react";
import {Settings, Sparkles} from "lucide-react";
import {GlassPill, GlassToggle} from "./primitives";
import type {Translate} from "../panels";
import type {Lang} from "./encodingFont";

function useClock(){
  const [now,setNow]=useState(()=>new Date());
  useEffect(()=>{
    const timer=window.setInterval(()=>setNow(new Date()),15000);
    return()=>window.clearInterval(timer);
  },[]);
  return now;
}

const THAI_MONTHS=["ม.ค.","ก.พ.","มี.ค.","เม.ย.","พ.ค.","มิ.ย.","ก.ค.","ส.ค.","ก.ย.","ต.ค.","พ.ย.","ธ.ค."];
const EN_MONTHS=["Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"];
const THAI_DAYS=["อา.","จ.","อ.","พ.","พฤ.","ศ.","ส."];
const ZH_DAYS=["周日","周一","周二","周三","周四","周五","周六"];
const EN_DAYS=["Sun","Mon","Tue","Wed","Thu","Fri","Sat"];

export function formatWhen(d:Date,lang:Lang){
  const pad=(n:number)=>String(n).padStart(2,"0");
  const time=pad(d.getHours())+":"+pad(d.getMinutes());
  if(lang==="th")return THAI_DAYS[d.getDay()]+" "+d.getDate()+" "+THAI_MONTHS[d.getMonth()]+" · "+time;
  if(lang==="zh")return (d.getMonth()+1)+"月"+d.getDate()+"日 "+ZH_DAYS[d.getDay()]+" · "+time;
  return EN_DAYS[d.getDay()]+", "+EN_MONTHS[d.getMonth()]+" "+d.getDate()+" · "+time;
}

export function TopStatusBar({t,lang,nickname,online,onOnlineChange,onOpenSettings,settingsOpen=false}:{
  t:Translate;lang:Lang;nickname:string;online:boolean;onOnlineChange:(next:boolean)=>void;
  onOpenSettings:()=>void;settingsOpen?:boolean;
}){
  const now=useClock();
  const stayOnline=t("Stay online in background","ออนไลน์เบื้องหลัง","后台保持联机");
  return <header className="xn-header">
    <div className="xn-header-left">
      <GlassPill className="xn-brand" icon={<span className="xn-brand-mark" aria-hidden="true"><Sparkles size={20}/></span>}>
        <span className="xn-brand-text">
          <b>XiaoNiao SAMP</b>
          <small>{(nickname||"Player")+" · "+formatWhen(now,lang)}</small>
        </span>
      </GlassPill>
    </div>
    <div className="xn-header-right">
      <GlassPill className="xn-online-toggle"
        trailing={<GlassToggle checked={online} onChange={onOnlineChange} label={stayOnline}/>}>
        <span className="xn-online-copy">
          <b>{stayOnline}</b>
          <small><span>{online?"Online":"Offline"}</span></small>
        </span>
      </GlassPill>
      <button type="button" className="xn-gear xn-glass" aria-label={t("Settings","ตั้งค่า","设置")} title={t("Settings","ตั้งค่า","设置")}
        aria-expanded={settingsOpen} onClick={onOpenSettings}>
        <Settings size={19}/>
      </button>
    </div>
  </header>;
}
