import {useRef, useState} from "react";
import {Image as ImageIcon, Video, Trash2, Check, Sparkles} from "lucide-react";
import type {Translate} from "../../panels";
import {WALLPAPER_PRESETS, kindForFile, readFileAsDataUrl, type Wallpaper} from "../wallpaper";

export function WallpaperStudio({t,wallpaper,onApply,onClose}:{
  t:Translate;
  wallpaper:Wallpaper;
  onApply:(next:Wallpaper)=>void;
  onClose:()=>void;
}){
  const [error,setError]=useState("");
  const [busy,setBusy]=useState(false);
  const [dim,setDim]=useState(wallpaper.dim);
  const imageInput=useRef<HTMLInputElement|null>(null);
  const videoInput=useRef<HTMLInputElement|null>(null);

  const pick=async(file:File|undefined)=>{
    if(!file)return;
    setError("");
    const kind=kindForFile(file);
    if(!kind){setError(t("Choose an image or video file","เลือกไฟล์ภาพหรือวิดีโอ","请选择图片或视频文件"));return;}
    setBusy(true);
    try{
      const src=await readFileAsDataUrl(file);
      onApply({kind,src,name:file.name,dim});
    }catch(e){setError(e instanceof Error?e.message:"Could not read file");}
    finally{setBusy(false);}
  };

  const applyPreset=(preset:Wallpaper)=>{setError("");setDim(preset.dim);onApply({...preset});};
  const active=wallpaper.kind!=="none"&&!!wallpaper.src;
  const kindLabel=active
    ?(wallpaper.kind==="video"?t("Video","วิดีโอ","视频"):t("Image","รูปภาพ","图片"))
    :t("Default","ค่าเริ่มต้น","默认星尘");

  return <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)onClose();}}>
    <section className="xn-modal xn-glass-strong wide" role="dialog" aria-modal="true" aria-labelledby="xn-wallpaper-title">
      <header className="xn-modal-head">
        <div className="xn-row">
          <span className="xn-enc-icon" aria-hidden="true"><ImageIcon size={17}/></span>
          <h2 id="xn-wallpaper-title">{t("Wallpaper Studio","Wallpaper Studio","壁纸工作室")}</h2>
          <span className="xn-badge soft">{kindLabel}</span>
        </div>
        <button type="button" className="xn-modal-close" aria-label="Close" onClick={onClose}>×</button>
      </header>
      <div className="xn-modal-body">
        {error&&<div role="alert" className="xn-badge bad xn-alert-row">{error}</div>}

        {active&&<div className="xn-wp-active">
          <span className="xn-wp-thumb" aria-hidden="true">
            {wallpaper.kind==="image"?<img src={wallpaper.src} alt=""/>:<Video size={20}/>}
          </span>
          <div className="xn-wp-copy">
            <b title={wallpaper.name}>{wallpaper.name||t("Custom wallpaper","ภาพพื้นหลังกำหนดเอง","自定义壁纸")}</b>
            <small>{t("Currently active wallpaper","กำลังใช้งานอยู่","当前壁纸生效中")}</small>
          </div>
          <button type="button" className="xn-btn soft-danger" disabled={busy} onClick={()=>{setDim(0);onApply({kind:"none",src:"",name:"",dim:0});}}>
            <Trash2 size={15}/>{t("Clear wallpaper","ล้างภาพพื้นหลัง","清空壁纸")}
          </button>
        </div>}

        <div className="xn-sec-head">{t("Choose a wallpaper source","เลือกแหล่งพื้นหลัง","选择壁纸来源")}</div>
        <div className="xn-wp-rows">
          <div className="xn-wp-row-card">
            <span className="xn-wp-row-icon" aria-hidden="true"><ImageIcon size={19}/></span>
            <div className="xn-wp-row-copy">
              <b>{t("Image / animated image","รูปภาพ / ภาพเคลื่อนไหว","图片 / 动图")}</b>
              <small>PNG · JPG · WebP · GIF</small>
            </div>
            <button type="button" className="xn-btn" disabled={busy} onClick={()=>imageInput.current?.click()}>
              {t("Choose image","เลือกรูปภาพ","选择图片")}
            </button>
          </div>
          <div className="xn-wp-row-card">
            <span className="xn-wp-row-icon" aria-hidden="true"><Video size={19}/></span>
            <div className="xn-wp-row-copy">
              <b>{t("Video wallpaper","วิดีโอพื้นหลัง","视频壁纸")}</b>
              <small>{t("MP4 · WebM loops forever","MP4 · WebM เล่นวนไม่รู้จบ","MP4 · WebM 无限循环")}</small>
            </div>
            <button type="button" className="xn-btn" disabled={busy} onClick={()=>videoInput.current?.click()}>
              {t("Choose video","เลือกวิดีโอ","选择视频")}
            </button>
          </div>
        </div>
        <input ref={imageInput} type="file" accept="image/*" hidden onChange={e=>void pick(e.target.files?.[0])}/>
        <input ref={videoInput} type="file" accept="video/*" hidden onChange={e=>void pick(e.target.files?.[0])}/>

        <div className="xn-sec-head">{t("Built-in wallpapers","พื้นหลังสำเร็จรูป","预设壁纸")}</div>
        <div className="xn-wp-presets">
          {WALLPAPER_PRESETS.map(preset=>
            <button key={preset.name} type="button" className={"xn-card xn-glass xn-card-pad0"+(wallpaper.name===preset.name?" xn-preset-active":"")}
              onClick={()=>applyPreset(preset)}>
              <div className={preset.kind==="image"?"xn-preset-thumb-img":"xn-preset-thumb"} data-preset-image={preset.kind==="image"?"true":undefined}/>
              <div className="xn-preset-foot">
                <b>{preset.name}</b>
                {wallpaper.name===preset.name&&<Check size={14} color="var(--xn-accent)"/>}
              </div>
            </button>)}
        </div>

        <div className="xn-card xn-glass">
          <div className="xn-wp-dim">
            <label htmlFor="xn-wp-studio-dim">{t("Dim","หรี่พื้นหลัง","背景压暗")}</label>
            <input id="xn-wp-studio-dim" type="range" min={0} max={80} step={5} value={dim} aria-label="Wallpaper dim"
              onChange={e=>{const next=Number(e.target.value);setDim(next);onApply({...wallpaper,dim:next});}}/>
            <span>{dim}%</span>
          </div>
        </div>

        <p className="xn-fs11 xn-muted xn-row">
          <Sparkles size={13} aria-hidden="true"/>
          {t("Supported: PNG, JPG, WebP, GIF and MP4/WebM video. Files stay on this device.","รองรับ PNG, JPG, WebP, GIF และวิดีโอ MP4/WebM ไฟล์เก็บอยู่บนอุปกรณ์นี้เท่านั้น","支持 PNG、JPG、WebP、GIF 和 MP4/WebM 视频，文件仅保存在本机。")}
        </p>
      </div>
    </section>
  </div>;
}
