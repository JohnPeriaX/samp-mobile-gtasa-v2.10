import {useEffect, useState} from "react";
import {BookOpen, Compass, Gamepad2, Play, Upload, Download, Trash2, RefreshCw} from "lucide-react";
import {request} from "../../bridge";
import type {Translate} from "../../panels";

type SaveSlot={slot:number;exists:boolean;name:string;size:string;modified:string};

export function SingleplayerScreen({t,onLaunch}:{
  t:Translate;
  onLaunch:(kind:string)=>Promise<void>;
}){
  const [mode,setMode]=useState<"story"|"sandbox">("story");
  const [slots,setSlots]=useState<SaveSlot[]|null>(null);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [notice,setNotice]=useState("");
  const [confirm,setConfirm]=useState<{slot:number;op:"delete"|"import"}|null>(null);

  const load=()=>{
    setBusy(true);setError("");
    request<{slots:SaveSlot[]}>("saves.list").then(r=>setSlots(r.slots||[]))
      .catch(e=>{setError(e instanceof Error?e.message:"Saves unavailable");setSlots(null);})
      .finally(()=>setBusy(false));
  };
  useEffect(load,[]);

  const runConfirm=async()=>{
    if(!confirm)return;
    const {slot,op}=confirm;setConfirm(null);
    await act(op==="delete"?"saves.delete":"saves.import",{slot});
  };

  const act=async(method:string,args:Record<string,unknown>={})=>{
    setBusy(true);setError("");setNotice("");
    try{await request(method,args);setNotice(t("Done","สำเร็จ","完成"));load();}
    catch(e){setError(e instanceof Error?e.message:"Unavailable");setBusy(false);}
  };

  const slotsList=slots??Array.from({length:9},(_,i)=>({slot:i+1,exists:false,name:"",size:"",modified:""}));
  const usedCount=slotsList.filter(s=>s.exists).length;
  const modeTitle=mode==="story"?t("Story mode","โหมดเนื้อเรื่อง","故事模式"):t("Sandbox mode","โหมดอิสระ","沙盒模式");
  const modeHint=mode==="story"
    ?t("Story missions · classic touch controls","เนื้อเรื่อง · สัมผัสแบบคลาสสิก","剧情任务 · 经典触控")
    :t("Free roam · multiplayer-style keys","อิสระ · ปุ่มแบบออนไลน์","自由探索 · 联机按键");

  return <section className="xn-panel xn-glass" aria-label="Singleplayer">
    <div className="xn-panel-head">
      <div><h1>{t("Singleplayer","เล่นคนเดียว","单人游戏")}</h1><p>{t("Story mode and sandbox","โหมดเนื้อเรื่องและโหมดอิสระ","故事模式与沙盒模式")}</p></div>
    </div>
    <div className="xn-sp-grid">
      <aside className="xn-sp-side" role="tablist" aria-label="Singleplayer mode">
        <button type="button" role="tab" aria-selected={mode==="story"} className={"xn-sp-mode "+(mode==="story"?"active":"")} onClick={()=>setMode("story")}>
          <span className="xn-sp-mode-icon" aria-hidden="true"><BookOpen size={19}/></span>
          <span className="xn-sp-mode-copy">
            <b>{t("Original singleplayer","ออริจินัลคนเดียว","原版单机")}</b>
            <small>{t("Story missions · classic touch controls","เนื้อเรื่อง · สัมผัสแบบคลาสสิก","剧情任务 · 经典触控")}</small>
          </span>
          <span className="xn-badge soft">{usedCount} {t("saves","เซฟ","存档")}</span>
        </button>
        <button type="button" role="tab" aria-selected={mode==="sandbox"} className={"xn-sp-mode "+(mode==="sandbox"?"active":"")} onClick={()=>setMode("sandbox")}>
          <span className="xn-sp-mode-icon" aria-hidden="true"><Compass size={19}/></span>
          <span className="xn-sp-mode-copy">
            <b>{t("Free sandbox","อิสระ","自由沙盒")}</b>
            <small>{t("Free roam · multiplayer-style keys","อิสระ · ปุ่มแบบออนไลน์","自由探索 · 联机按键")}</small>
          </span>
        </button>
        <div className="xn-sp-side-foot">
          <b>GTA:SA</b>
          <small>{t("Play offline, no server needed","เล่นออฟไลน์ ไม่ต้องเชื่อมเซิร์ฟเวอร์","离线畅玩，无需连接服务器")}</small>
        </div>
      </aside>

      <div className="xn-sp-main">
        {error&&<div role="alert" className="xn-badge bad xn-alert-row">{error}</div>}
        {notice&&<div role="status" className="xn-badge ok xn-alert-row">{notice}</div>}
        {confirm&&<div className="xn-card xn-glass" role="alertdialog" aria-label={t("Confirm save action","ยืนยันการจัดการเซฟ","确认存档操作")}>
          <p className="xn-fs12">{confirm.op==="delete"
            ?t("Delete this save? It cannot be undone.","ลบเซฟนี้? ไม่สามารถกู้คืนได้","删除此存档？此操作无法撤销。")
            :t("Replace the save in this slot?","แทนที่เซฟในช่องนี้?","替换此槽位中的存档？")}</p>
          <div className="xn-row-end">
            <button type="button" className="xn-btn" disabled={busy} onClick={()=>setConfirm(null)}>{t("Cancel","ยกเลิก","取消")}</button>
            <button type="button" className={"xn-btn "+(confirm.op==="delete"?"danger":"primary")} disabled={busy} onClick={()=>void runConfirm()}>
              {confirm.op==="delete"?t("Delete","ลบ","删除"):t("Import","นำเข้า","导入")}
            </button>
          </div>
        </div>}

        <div className="xn-sp-head">
          <span className="xn-sp-mode-icon" aria-hidden="true"><Gamepad2 size={19}/></span>
          <div className="xn-sp-head-copy">
            <b>{modeTitle}</b>
            <small>{modeHint}</small>
          </div>
          <button type="button" className="xn-btn primary" disabled={busy} onClick={()=>void onLaunch("offline")}>
            <Play size={15} fill="currentColor"/>{t("Start game","เริ่มเกม","开始游戏")}
          </button>
        </div>

        <div className="xn-sp-saves-head">
          <b>{t("Singleplayer saves","เซฟโหมดเดี่ยว","单机存档")}</b>
          <span className="xn-badge soft">{usedCount}/9</span>
          <div className="xn-sp-actions">
            <button type="button" className="xn-btn" disabled={busy} onClick={()=>load()}><RefreshCw size={14}/>{t("Refresh","รีเฟรช","刷新")}</button>
          </div>
        </div>

        <div className="xn-sp-list">
          {slotsList.map(slot=>
            <div key={slot.slot} className="xn-sp-save">
              <span className={"xn-sp-save-dot "+(slot.exists?"on":"")} aria-hidden="true"/>
              <div className="xn-sp-save-copy">
                <b>{slot.exists?slot.name||t("Save","บันทึก","存档"):t("Empty slot","ช่องว่าง","空槽")}</b>
                <small>{slot.exists?((slot.modified?slot.modified+" · ":"")+(slot.size||"")):t("Slot","ช่อง","槽位")+" "+slot.slot}</small>
              </div>
              <div className="xn-sp-save-actions">
                <button type="button" className="xn-icon-btn" aria-label="Import save" disabled={busy} onClick={()=>{if(slot.exists)setConfirm({slot:slot.slot,op:"import"});else void act("saves.import",{slot:slot.slot});}}><Upload size={14}/></button>
                <button type="button" className="xn-icon-btn" aria-label="Export save" disabled={busy||!slot.exists} onClick={()=>void act("saves.export",{slot:slot.slot})}><Download size={14}/></button>
                <button type="button" className="xn-icon-btn" aria-label="Delete save" disabled={busy||!slot.exists} onClick={()=>setConfirm({slot:slot.slot,op:"delete"})}><Trash2 size={14}/></button>
              </div>
            </div>)}
        </div>

        <div className="xn-sp-foot">
          <span>{t("All save slots","ช่องบันทึกทั้งหมด","全部存档槽")}</span>
          <b>{t("9 slots","9 ช่อง","9 个槽位")}</b>
        </div>
      </div>
    </div>
  </section>;
}
