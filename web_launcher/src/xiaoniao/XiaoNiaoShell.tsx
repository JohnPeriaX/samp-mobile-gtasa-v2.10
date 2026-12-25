import {useCallback, useEffect, useMemo, useRef, useState} from "react";
import {ChevronLeft, ChevronRight, Image as ImageIcon, Images, Music, Plus, Sparkles, Trash2, X} from "lucide-react";
import {request} from "../bridge";
import type {Translate} from "../panels";
import {TopStatusBar} from "./TopStatusBar";
import {SidebarRail, type RailKey} from "./SidebarRail";
import {MusicPlayerWidget} from "./MusicPlayerWidget";
import {MultiplayerScreen} from "./screens/MultiplayerScreen";
import {SingleplayerScreen} from "./screens/SingleplayerScreen";
import {FilesScreen} from "./screens/FilesScreen";
import {ToolsScreen} from "./screens/ToolsScreen";
import {CommunityScreen} from "./screens/CommunityScreen";
import {WallpaperStudio} from "./screens/WallpaperStudio";
import {SettingsScreen} from "./screens/SettingsScreen";
import {DEFAULT_WALLPAPER, loadWallpaper, saveWallpaper, type Wallpaper} from "./wallpaper";
import {DEFAULT_MUSIC, loadMusic, saveMusic, trackId, type MusicState, type Track} from "./music";
import {storeGetJson, storeSetJson} from "./store";
import {ModalPortal} from "./primitives";
import {installSpatialFocus} from "../focus";
import {DEFAULT_ACCENT, isAccentId, type AccentId} from "./accents";

type Modal = "none" | "wallpaper" | "settings" | "playlist" | "community";
type Toast = {text: string; tone: "dark" | "light"; id: number};

export function XiaoNiaoShell(){
  const [language,setLanguage]=useState("en");
  const [version,setVersion]=useState("");
  const [nickname,setNickname]=useState("");
  const [online,setOnline]=useState(false);
  const [accent,setAccent]=useState<AccentId>(DEFAULT_ACCENT);
  const [rail,setRail]=useState<RailKey>("multiplayer");
  const [panelOpen,setPanelOpen]=useState(true);
  const [modal,setModal]=useState<Modal>("none");
  const [wallpaperOnTop,setWallpaperOnTop]=useState(false);
  const [toolsRequest,setToolsRequest]=useState<{tool:string;n:number}|null>(null);
  const [busy,setBusy]=useState(false);
  const [wallpaper,setWallpaper]=useState<Wallpaper>(DEFAULT_WALLPAPER);
  const [music,setMusic]=useState<MusicState>(DEFAULT_MUSIC);
  const [error,setError]=useState("");
  const [picking,setPicking]=useState(false);
  const [encodingRev,setEncodingRev]=useState(0);
  const [toast,setToast]=useState<Toast|null>(null);
  const toastTimer=useRef(0);
  const readySent=useRef(false);
  const closing=useRef(false);

  const t=useCallback<Translate>((en,th,zh)=>language==="th"?th:language==="zh"?zh:en,[language]);

  const notify=useCallback((text:string,tone:Toast["tone"]="light")=>{
    window.clearTimeout(toastTimer.current);
    setToast({text,tone,id:Date.now()});
    toastTimer.current=window.setTimeout(()=>setToast(null),2300);
  },[]);

  useEffect(installSpatialFocus,[]);

  /* The legacy launcher stylesheets key their light theme off :root[data-theme]. */
  useEffect(()=>{document.documentElement.dataset.theme="light";},[]);

  /* Initial snapshot: language, version, nickname. */
  useEffect(()=>{
    let alive=true;
    request<{language?:string;version?:string;nickname?:string}>("snapshot",{offset:0})
      .then(s=>{if(!alive)return;if(s?.language)setLanguage(s.language);if(s?.version)setVersion(s.version);})
      .catch(()=>{});
    request<{nickname?:string}>("profile").then(p=>{if(alive&&p?.nickname)setNickname(p.nickname);}).catch(()=>{});
    return()=>{alive=false;};
  },[]);

  /* Acknowledge readiness once the first snapshot has rendered. */
  useEffect(()=>{
    if(readySent.current)return;
    readySent.current=true;
    void request("ui.ready").catch(()=>{readySent.current=false;});
  },[]);

  /* Restore persisted wallpaper, music and shell preferences (online flag, accent theme). */
  useEffect(()=>{
    let alive=true;
    void loadWallpaper().then(w=>{if(alive)setWallpaper(w);});
    void loadMusic().then(m=>{if(alive)setMusic(m);});
    void storeGetJson<{online?:boolean;accent?:string}>("xn.prefs.v1",{}).then(p=>{
      if(!alive)return;
      if(typeof p.online==="boolean")setOnline(p.online);
      if(isAccentId(p.accent))setAccent(p.accent);
    });
    return()=>{alive=false;};
  },[]);
  useEffect(()=>()=>window.clearTimeout(toastTimer.current),[]);

  const savePrefs=(nextOnline:boolean,nextAccent:AccentId)=>{void storeSetJson("xn.prefs.v1",{online:nextOnline,accent:nextAccent});};
  const changeOnline=(next:boolean)=>{setOnline(next);savePrefs(next,accent);};
  const changeAccent=(next:AccentId)=>{setAccent(next);savePrefs(online,next);};

  /* Android hardware Back: close the top modal first, then reveal the wallpaper,
     then hand control back to the native side (which backgrounds the task). */
  useEffect(()=>{
    window.__launcherBack=()=>{
      if(busy)return;
      if(wallpaperOnTop){setWallpaperOnTop(false);return;}
      if(modal!=="none"){setModal("none");return;}
      if(panelOpen){setPanelOpen(false);return;}
      void request("ui.minimize").catch(()=>{});
    };
    return()=>{delete window.__launcherBack;};
  },[busy,modal,panelOpen,wallpaperOnTop]);

  const applyWallpaper=(next:Wallpaper)=>{setWallpaper(next);void saveWallpaper(next);};
  const changeMusic=(next:MusicState)=>{setMusic(next);void saveMusic(next);};
  const closeSettings=()=>{setWallpaperOnTop(false);setModal("none");};

  const launch=useCallback(async(kind:string,key?:string,nickname?:string,version?:string,password?:string,useSavedPassword?:boolean)=>{
    if(closing.current)return;
    closing.current=true;setBusy(true);setError("");
    try{
      await request("launch",{kind,key,nickname,version,password,useSavedPassword,confirmed:true});
    }catch(e){
      closing.current=false;setBusy(false);
      setError(e instanceof Error?e.message:"Launch failed");
      throw e;
    }
  },[]);

  const pickMusic=async()=>{
    if(picking)return;
    setPicking(true);setError("");
    try{
      const result=await request<{tracks?:{name:string;src:string;size?:number}[]}>("music.pick",{});
      const added:Track[]=(result?.tracks??[]).map(item=>({id:trackId(item.name,item.size??item.src.length),name:item.name,src:item.src}));
      if(added.length){
        const existing=new Set(music.tracks.map(x=>x.id));
        const fresh=added.filter(x=>!existing.has(x.id));
        if(fresh.length)changeMusic({...music,tracks:[...music.tracks,...fresh]});
      }
    }catch(e){setError(e instanceof Error?e.message:"Could not add music");}
    finally{setPicking(false);}
  };

  const removeTrack=(id:string)=>{
    const tracks=music.tracks.filter(x=>x.id!==id);
    const index=Math.min(music.index,Math.max(0,tracks.length-1));
    changeMusic({...music,tracks,index});
  };

  const selectPanel=(key:RailKey)=>{
    if(busy)return;
    setPanelOpen(key!==rail||!panelOpen);
    setRail(key);
  };
  const openGallery=()=>{
    if(busy)return;
    setToolsRequest({tool:"gallery",n:Date.now()});
    setRail("tools");
    setPanelOpen(true);
  };
  const panelToggleLabel=panelOpen
    ?t("Hide panel","ซ่อนแผง","隐藏面板")
    :t("Show panel","แสดงแผง","显示面板");

  const wallpaperLayer=useMemo(()=>{
    if(wallpaper.kind==="none"||!wallpaper.src)return null;
    if(wallpaper.kind==="video"){
      return <video src={wallpaper.src} autoPlay muted loop playsInline aria-hidden="true"/>;
    }
    return <img src={wallpaper.src} alt="" aria-hidden="true"/>;
  },[wallpaper]);

  return <div className="xn-root" data-theme="light" data-accent={accent}>
    <div className="xn-wallpaper" aria-hidden="true">
      {wallpaperLayer}
      <div className={"xn-wallpaper-scrim xn-dim-"+Math.min(90,Math.round(wallpaper.dim/10)*10)}/>
    </div>

    <div className="xn-frame">
      <TopStatusBar t={t} lang={language as "en"|"th"|"zh"} nickname={nickname} online={online} onOnlineChange={changeOnline}
        settingsOpen={modal==="settings"} onOpenSettings={()=>setModal("settings")}/>

      {error&&<div role="alert" className="xn-badge bad xn-alert-row">
        <span>{error}</span><button type="button" aria-label="Dismiss" onClick={()=>setError("")}><X size={14}/></button>
      </div>}

      <div className="xn-body">
        <SidebarRail t={t} active={panelOpen?rail:null} onSelect={selectPanel} onCommunity={()=>setModal("community")} version={version}/>

        <div id="xn-active-panel" className="xn-stage" hidden={!panelOpen}>
          {rail==="multiplayer"&&<MultiplayerScreen t={t} refreshKey={encodingRev} onBusy={setBusy} onLaunch={launch}/>}
          {rail==="singleplayer"&&<SingleplayerScreen t={t} onLaunch={kind=>launch(kind)}/>}
          {rail==="tools"&&<ToolsScreen t={t} request={toolsRequest} onBusy={setBusy} onOpenSettings={()=>setModal("settings")}/>}
          {rail==="files"&&<FilesScreen t={t} onBusy={setBusy}/>}
        </div>
        <button type="button" className="xn-panel-toggle xn-glass" aria-controls="xn-active-panel"
          aria-expanded={panelOpen} aria-label={panelToggleLabel} title={panelToggleLabel} disabled={busy}
          onClick={()=>setPanelOpen(open=>!open)}>
          {panelOpen?<ChevronRight size={20} aria-hidden="true"/>:<ChevronLeft size={20} aria-hidden="true"/>}
        </button>
      </div>

      <div className="xn-footer">
        <MusicPlayerWidget t={t} state={music} onChange={changeMusic} onOpenList={()=>setModal("playlist")}/>
        <button type="button" className="xn-album-tile xn-glass" aria-label={t("Gallery","แกลเลอรี","图库")} title={t("Gallery","แกลเลอรี","图库")} onClick={openGallery}>
          <Images size={20} aria-hidden="true"/>
          <span>{t("Gallery","แกลเลอรี","图库")}</span>
        </button>
      </div>
    </div>

    {modal==="wallpaper"&&<ModalPortal onEscape={()=>setModal("none")}>
      <WallpaperStudio t={t} wallpaper={wallpaper} onApply={w=>{applyWallpaper(w);notify(t("Launcher background updated","อัปเดตพื้นหลังแล้ว","启动器背景已更新"),"dark");}} onClose={()=>setModal("none")}/>
    </ModalPortal>}
    {modal==="settings"&&<ModalPortal onEscape={()=>{if(!wallpaperOnTop)closeSettings();}} locked={busy}>
      <SettingsScreen t={t} lang={language as "en"|"th"|"zh"} onDirty={setBusy} onClose={closeSettings}
        accent={accent} onAccentChange={changeAccent} wallpaper={wallpaper} onApplyWallpaper={applyWallpaper}
        onOpenWallpaper={()=>setWallpaperOnTop(true)}
        onApplied={info=>{if(info.charsetChanged)setEncodingRev(v=>v+1);}}/>
    </ModalPortal>}
    {wallpaperOnTop&&<ModalPortal onEscape={()=>setWallpaperOnTop(false)}>
      <WallpaperStudio t={t} wallpaper={wallpaper} onApply={w=>{applyWallpaper(w);notify(t("Launcher background updated","อัปเดตพื้นหลังแล้ว","启动器背景已更新"),"dark");}} onClose={()=>setWallpaperOnTop(false)}/>
    </ModalPortal>}
    {modal==="community"&&<ModalPortal onEscape={()=>setModal("none")}>
    <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)setModal("none");}}>
      <section className="xn-modal xn-glass-strong wide" role="dialog" aria-modal="true" aria-labelledby="xn-community-title">
        <header className="xn-modal-head">
          <h2 id="xn-community-title">{t("Community","ชุมชน","社区")}</h2>
          <button type="button" className="xn-modal-close" aria-label="Close" onClick={()=>setModal("none")}>×</button>
        </header>
        <div className="xn-modal-body"><CommunityScreen t={t} version={version}/></div>
      </section>
    </div>
    </ModalPortal>}

    {modal==="playlist"&&<ModalPortal onEscape={()=>setModal("none")}>
    <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)setModal("none");}}>
      <section className="xn-modal xn-glass-strong" role="dialog" aria-modal="true" aria-labelledby="xn-playlist-title">
        <header className="xn-modal-head">
          <h2 id="xn-playlist-title">{t("Music","เพลง","音乐")}</h2>
          <button type="button" className="xn-modal-close" aria-label="Close" onClick={()=>setModal("none")}>×</button>
        </header>
        <div className="xn-modal-body">
          <div className="xn-row-wrap">
            <button type="button" className="xn-btn primary" disabled={picking} onClick={()=>void pickMusic()}>
              <Plus size={15}/>{picking?t("Choosing…","กำลังเลือก…","正在选择…"):t("Add music","เพิ่มเพลง","添加音乐")}
            </button>
            <button type="button" className="xn-btn" onClick={()=>setModal("wallpaper")}>
              <ImageIcon size={15}/>{t("Wallpaper Studio","Wallpaper Studio","壁纸工作室")}
            </button>
          </div>
          {!music.tracks.length&&<div className="xn-empty">{t("No tracks yet. Add audio files to build a playlist.","ยังไม่มีเพลง เพิ่มไฟล์เสียงเพื่อสร้างรายการเพลง","还没有曲目，添加音频文件来创建播放列表。")}</div>}
          {music.tracks.map((track,i)=>
            <div key={track.id} className="xn-stat-row">
              <button type="button" className="xn-track-btn"
                onClick={()=>changeMusic({...music,index:i})}>
                <span className="xn-server-logo"><Music size={13}/></span>
                <b className="xn-track-name">{track.name}</b>
                {i===music.index&&<span className="xn-badge ok">{t("Current","กำลังเล่น","当前")}</span>}
              </button>
              <button type="button" className="xn-icon-btn" aria-label={"Remove "+track.name} onClick={()=>removeTrack(track.id)}><Trash2 size={14}/></button>
            </div>)}
        </div>
      </section>
    </div>
    </ModalPortal>}

    {toast&&<div key={toast.id} className={"xn-toast "+toast.tone} role="status" aria-live="polite">
      {toast.tone==="dark"&&<span className="xn-toast-mark" aria-hidden="true"><Sparkles size={14}/></span>}
      <span>{toast.text}</span>
    </div>}
  </div>;
}
