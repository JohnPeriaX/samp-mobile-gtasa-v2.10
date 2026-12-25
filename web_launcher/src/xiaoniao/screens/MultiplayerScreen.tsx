import {useCallback, useEffect, useMemo, useRef, useState} from "react";
import {Heart, Globe, Clock, Shield, Play, Plus, Filter, Search, Lock, Star, X, ArrowLeft, ArrowRight, RefreshCw, Copy, Check, Users, ListChecks} from "lucide-react";
import {request, type Server, type ServerDetails, type Snapshot} from "../../bridge";
import {metric, sortPage, normalizeServerAddress, type SortMode} from "../../serverTools";
import {ProfilePanel, type Translate} from "../../panels";
import {ModalPortal} from "../primitives";

type Modal = "none" | "add" | "join";

export function MultiplayerScreen({t,onBusy,onLaunch,refreshKey=0}:{
  t:Translate;
  refreshKey?:number;
  onBusy:(busy:boolean)=>void;
  onLaunch:(kind:string,key?:string,nickname?:string,version?:string,password?:string,useSavedPassword?:boolean)=>Promise<void>;
}){
  const [snapshot,setSnapshot]=useState<Snapshot|null>(null);
  const [loading,setLoading]=useState(true);
  const [mode,setMode]=useState(0);
  const [query,setQuery]=useState("");
  const [offset,setOffset]=useState(0);
  const [selected,setSelected]=useState<string|null>(null);
  const detailPanel=useRef<HTMLElement>(null);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [sort,setSort]=useState<SortMode>("native");
  const [filterOpen,setFilterOpen]=useState(false);
  const [filterMode,setFilterMode]=useState<"regional"|"internet">("internet");
  const [details,setDetails]=useState<ServerDetails|null>(null);
  const [detailsBusy,setDetailsBusy]=useState(false);
  const [detailTab,setDetailTab]=useState<"players"|"rules">("players");
  const [copied,setCopied]=useState(false);
  const [modal,setModal]=useState<Modal>("none");
  const [joinServer,setJoinServer]=useState<Server|undefined>();
  const [address,setAddress]=useState("");
  const seq=useRef(0),inFlight=useRef(false),queryInit=useRef(false),selectedRef=useRef<string|null>(null);
  const detailsRef=useRef<ServerDetails|null>(null);
  const offsetRef=useRef(0),refreshSeen=useRef(refreshKey);
  detailsRef.current=details;
  offsetRef.current=offset;

  const normalizedAddress=normalizeServerAddress(address);
  const addressInvalid=address.trim().length>0&&normalizedAddress===null;

  const load=useCallback(async(method="snapshot",args:Record<string,unknown>={})=>{
    const token=++seq.current;
    const snapshotRequest=["snapshot","search","mode","filters.set"].includes(method);
    if(snapshotRequest)setLoading(true);
    try{
      const data=await request<Snapshot>(method,args);
      if(token!==seq.current)return;
      setSnapshot(data);setOffset(data.offset);setMode(data.mode);setError("");
      if(!queryInit.current){queryInit.current=true;setQuery(data.query||"");}
    }catch(e){if(token===seq.current)setError(e instanceof Error?e.message:"Request unavailable");}
    finally{if(snapshotRequest&&token===seq.current)setLoading(false);}
  },[]);

  useEffect(()=>{void load();},[load]);
  useEffect(()=>{onBusy(busy);return()=>onBusy(false);},[busy,onBusy]);

  /* The server encoding changed in Settings: the native repository already re-queries
     every row, so pull fresh snapshots as the re-decoded names and pings land. */
  useEffect(()=>{
    if(refreshSeen.current===refreshKey)return;
    refreshSeen.current=refreshKey;
    setSelected(null);selectedRef.current=null;setDetails(null);
    const timers=[0,450,1100,2200].map(ms=>window.setTimeout(()=>{void load("snapshot",{offset:offsetRef.current});},ms));
    return ()=>timers.forEach(timer=>window.clearTimeout(timer));
  },[refreshKey,load]);

  useEffect(()=>{
    if(!selected||!snapshot){setDetails(null);setDetailsBusy(false);return;}
    const activeServer=snapshot.rows.find(row=>row.key===selected);
    if(!activeServer){setDetails(null);setDetailsBusy(false);return;}
    let active=true;
    const hasCurrent=detailsRef.current?.key===selected;
    if(!hasCurrent)setDetails(null);
    setDetailsBusy(!hasCurrent);
    request<ServerDetails>("server.details",{key:selected}).then(value=>{
      if(active&&value.key===selected)setDetails(value);
    }).catch(()=>{}).finally(()=>{if(active)setDetailsBusy(false);});
    return()=>{active=false;};
  },[selected,snapshot?.mode,snapshot?.offset,refreshKey]);

  useEffect(()=>{
    if(modal!=="none")return;
    const timer=window.setTimeout(()=>{void load("search",{query});},320);
    return()=>window.clearTimeout(timer);
  },[query,modal,load]);

  useEffect(()=>{setDetailTab("players");setCopied(false);},[selected]);

  const rows=useMemo(()=>sortPage(snapshot?.rows??[],sort,false),[snapshot?.rows,sort]);
  const current=rows.find(row=>row.key===selected)??null;

  const selectServer=(server:Server)=>{
    setSelected(server.key);
    selectedRef.current=server.key;
    if(window.matchMedia("(max-width: 880px)").matches){
      window.requestAnimationFrame(()=>{
        detailPanel.current?.focus({preventScroll:true});
        detailPanel.current?.scrollIntoView({block:"start"});
      });
    }
  };

  const changeMode=async(next:number,keepFilterOpen=false)=>{
    if(inFlight.current||busy)return;
    inFlight.current=true;setBusy(true);setMode(next);setOffset(0);setSelected(null);selectedRef.current=null;
    if(!keepFilterOpen)setFilterOpen(false);
    await load("mode",{mode:next});
    inFlight.current=false;setBusy(false);
  };

  const changeFilters=async(ids:string[])=>{
    if(inFlight.current||busy)return;
    inFlight.current=true;setBusy(true);setSelected(null);selectedRef.current=null;setOffset(0);
    const nextMode=filterMode==="regional"?1:2;
    if(mode!==nextMode)setMode(nextMode);
    await load("filters.set",{ids});
    inFlight.current=false;setBusy(false);setFilterOpen(false);
  };

  const favorite=async(server:Server)=>{
    if(busy)return;
    setBusy(true);setError("");
    try{await request("favorite.set",{key:server.key,enabled:!server.favorite});await load("snapshot",{offset});}
    catch(e){setError(e instanceof Error?e.message:"Favorite could not be changed");}
    finally{setBusy(false);}
  };

  const addServer=async()=>{
    if(!normalizedAddress||busy)return;
    setBusy(true);setError("");
    try{
      await request("server.add",{address:normalizedAddress});
      setAddress("");setMode(0);setOffset(0);setSelected(null);selectedRef.current=null;setModal("none");
      await load("mode",{mode:0});
    }catch(e){setError(e instanceof Error?e.message:"Address could not be added");}
    finally{setBusy(false);}
  };

  const copyAddress=async()=>{
    if(!current)return;
    try{
      if(navigator.clipboard?.writeText)await navigator.clipboard.writeText(current.address);
      setCopied(true);window.setTimeout(()=>setCopied(false),1500);
    }catch{setCopied(false);}
  };

  const pageTo=(next:number)=>{setOffset(next);setSelected(null);selectedRef.current=null;void load("snapshot",{offset:next});};

  const tabs=[
    {id:0,label:t("Favorites","รายการโปรด","收藏"),icon:Heart,enabled:true},
    {id:2,label:t("Internet","อินเทอร์เน็ต","互联网"),icon:Globe,enabled:true},
    {id:1,label:t("Regional","ภูมิภาค","地区"),icon:Shield,enabled:true},
    {id:3,label:t("Recently Joined","ล่าสุดที่เข้า","最近加入"),icon:Clock,enabled:true},
  ];
  const tabSelected=mode===0||mode===1||mode===2||mode===3?mode:0;
  const filterOptions=snapshot?.filters??[];
  const selectedFilters=snapshot?.selectedFilters??[];
  const playerCount=current?.queried?metric(current.players):null;
  const capacity=current?metric(current.capacity):null;
  const total=snapshot?.total??0;
  const onlineCount=rows.filter(row=>row.queried&&row.ping!=="-").length;

  return <section className="xn-panel xn-glass" aria-label="Multiplayer">
    <div className="xn-panel-head">
      <div>
        <h1>{t("Multiplayer","เล่นออนไลน์","多人游戏")}</h1>
        <p>{t("Server browser","รายชื่อเซิร์ฟเวอร์","服务器列表")}</p>
      </div>
      <button type="button" className="xn-btn" onClick={()=>void load("snapshot",{offset:0})} disabled={busy||loading}>
        <RefreshCw size={15}/>{t("Refresh","รีเฟรช","刷新")}
      </button>
    </div>

    <div className="xn-panel-body xn-mp-body">
      {error&&<div role="alert" className="xn-badge bad xn-alert-row">
        <span>{error}</span>
        <button type="button" aria-label="Dismiss" onClick={()=>setError("")}><X size={14}/></button>
      </div>}

      <nav className="xn-server-tabs" role="tablist" aria-label="Server lists">
        {tabs.map(tab=>{
          const Icon=tab.icon;
          return <button key={tab.id} type="button" role="tab" aria-selected={tabSelected===tab.id}
            disabled={!tab.enabled||busy} className={"xn-server-tab "+(tabSelected===tab.id?"active":"")}
            onClick={()=>{if(tab.enabled&&!busy)void changeMode(tab.id);}}>
            <Icon size={15}/>{tab.label}
          </button>;
        })}
      </nav>

      <div className="xn-toolbar">
        <button type="button" className={"xn-icon-btn "+(filterOpen?"active":"")} aria-label="Filters" aria-expanded={filterOpen}
          onClick={()=>{const opening=!filterOpen;const nextMode=mode===1?1:2;setFilterMode(nextMode===1?"regional":"internet");setFilterOpen(opening);if(opening&&mode!==nextMode)void changeMode(nextMode,true);}}>
          <Filter size={16}/>
        </button>
        <label className="xn-search">
          <Search size={15}/>
          <input aria-label="Search servers" value={query} maxLength={120}
            placeholder={t("Search for server hostname/mode","ค้นหาชื่อเซิร์ฟเวอร์/โหมด","搜索服务器名称/模式")}
            onChange={e=>setQuery(e.target.value)}/>
          <span className="xn-search-count" aria-hidden="true">{total}</span>
        </label>
        <button type="button" className="xn-icon-btn" aria-label="Add server" disabled={busy} onClick={()=>setModal("add")}>
          <Plus size={18}/>
        </button>
      </div>

      {filterOpen&&<div className="xn-card xn-glass" role="region" aria-label="Server filters">
        <div className="xn-tabs" role="group" aria-label="Filter category">
          <button type="button" className={"xn-tab "+(filterMode==="internet"?"active":"")} aria-pressed={filterMode==="internet"}
            onClick={()=>{setFilterMode("internet");if(mode!==2)void changeMode(2,true);}}>{t("Internet languages","ภาษา","语言")}</button>
          <button type="button" className={"xn-tab "+(filterMode==="regional"?"active":"")} aria-pressed={filterMode==="regional"}
            onClick={()=>{setFilterMode("regional");if(mode!==1)void changeMode(1,true);}}>{t("Regional","ภูมิภาค","地区")}</button>
        </div>
        <div className="chips xn-mt10">
          {filterOptions.map(option=>{
            const checked=selectedFilters.includes(option.id);
            return <button key={option.id} type="button" className={checked?"active":""} aria-pressed={checked}
              disabled={busy||(filterMode==="regional"&&checked&&selectedFilters.length===1)}
              onClick={()=>void changeFilters(checked?selectedFilters.filter(id=>id!==option.id):[...selectedFilters,option.id])}>
              {option.en} <small>{option.count}</small>
            </button>;
          })}
        </div>
        <div className="xn-row-between xn-mt10">
          <span className="xn-fs11 xn-muted">{selectedFilters.length} {t("selected","ที่เลือก","已选")}</span>
          <button type="button" className="xn-btn" disabled={busy||!filterOptions.length}
            onClick={()=>void changeFilters(filterMode==="regional"?filterOptions.map(o=>o.id):[])}>
            {filterMode==="regional"?t("All regions","ทุกภูมิภาค","所有地区"):t("Clear","ล้าง","清除")}
          </button>
        </div>
      </div>}

      <div className="xn-status-line">
        <span><span className="xn-dot" aria-hidden="true"/>{t("Online","ออนไลน์","在线")} {onlineCount}/{rows.length}</span>
        <small>{total} {t("servers","เซิร์ฟเวอร์","服务器")}</small>
      </div>

      <div className="xn-server-grid">
        <div className="xn-server-list xn-glass">
          <div className="xn-list-head">
            <button type="button" className="xn-col-name" onClick={()=>setSort("name")}>{t("Name","ชื่อ","名称")}</button>
            <button type="button" className="xn-col-ping" onClick={()=>setSort("ping")}>Ping</button>
            <button type="button" className="xn-col-mode" onClick={()=>setSort("mode")}>{t("Mode","โหมด","模式")}</button>
            <button type="button" className="xn-col-players" onClick={()=>setSort("players")}>{t("Players","ผู้เล่น","玩家")}</button>
          </div>
          <div className="xn-list-scroll">
            {rows.map(server=>{
              const ping=server.queried?metric(server.ping):null;
              const count=server.queried?metric(server.players):null;
              const cap=metric(server.capacity);
              return <button key={server.key} type="button" className={"xn-server-row "+(selected===server.key?"selected":"")}
                aria-pressed={selected===server.key} disabled={busy} onClick={()=>selectServer(server)}
                onDoubleClick={()=>{setJoinServer(server);setModal("join");}}>
                <span className="xn-server-name">
                  <span className={"xn-online-dot "+(ping!==null?"on":"")} aria-hidden="true"/>
                  <span className={"xn-server-logo "+(server.isOmp?"omp":"")}>{server.isOmp?"omp":"SA"}</span>
                  <span className="xn-server-text">
                    <b title={server.name||server.address}>{server.name||server.address}</b>
                    <small>{server.language||t("Server","เซิร์ฟเวอร์","服务器")}</small>
                  </span>
                  {server.favorite&&<Star size={11} fill="currentColor" aria-hidden="true"/>}
                  {server.locked&&<Lock size={11} aria-hidden="true"/>}
                </span>
                <span className={"xn-ping "+(ping===null?"off":ping>200?"warn":"")}>{ping===null?"-":ping+"ms"}</span>
                <span className="xn-col-mode" title={server.mode}>{server.mode||"-"}</span>
                <span className="xn-col-players">{count===null||cap===null?"-":count+"/"+cap}</span>
              </button>;
            })}
            {snapshot&&!rows.length&&<div className="xn-empty" role="status" aria-live="polite">
              {snapshot.loading||loading?t("Loading servers…","กำลังโหลดเซิร์ฟเวอร์…","正在加载服务器…"):t("No servers found","ไม่พบเซิร์ฟเวอร์","未找到服务器")}
            </div>}
            {!snapshot&&<div className="xn-empty" role="status" aria-live="polite">
              {loading?t("Connecting to server directory…","กำลังเชื่อมต่อรายชื่อเซิร์ฟเวอร์…","正在连接服务器目录…"):t("Server directory unavailable","ไม่สามารถโหลดรายชื่อเซิร์ฟเวอร์ได้","服务器目录不可用")}
            </div>}
          </div>
          <div className="xn-pager">
            <span>{t("Page","หน้า","页")} {Math.floor(offset/30)+1} / {Math.max(1,Math.ceil((snapshot?.total??0)/30))} · {snapshot?.total??0} {t("servers","เซิร์ฟเวอร์","服务器")}</span>
            <div className="xn-pager-btns">
              <button type="button" className="xn-icon-btn" aria-label="Previous page" disabled={offset===0||busy} onClick={()=>pageTo(Math.max(0,offset-30))}><ArrowLeft size={14}/></button>
              <button type="button" className="xn-icon-btn" aria-label="Next page" disabled={offset+30>=(snapshot?.total??0)||busy} onClick={()=>pageTo(offset+30)}><ArrowRight size={14}/></button>
            </div>
          </div>
        </div>

        <aside ref={detailPanel} tabIndex={-1} className="xn-detail xn-glass" data-selected={current!==null}
          aria-label={t("Server details","รายละเอียดเซิร์ฟเวอร์","服务器详情")}>
          {current?<>
            <div className="xn-detail-head">
              <span className="xn-detail-avatar" aria-hidden="true">{(((current.name||current.address||"?").replace(/[^\p{L}\p{N}]/gu,"").charAt(0))||"?").toUpperCase()}</span>
              <div className="xn-grow">
                <h2>{current.name||current.address}</h2>
                <p>{current.address}</p>
              </div>
              <button type="button" className="xn-icon-btn" aria-label={t("Copy address","คัดลอกที่อยู่","复制地址")} title={t("Copy address","คัดลอกที่อยู่","复制地址")} onClick={()=>void copyAddress()}>
                {copied?<Check size={15}/>:<Copy size={15}/>}
              </button>
            </div>
            <div className="xn-detail-stats">
              <div><small>{t("Players","ผู้เล่น","玩家")}</small><b>{playerCount===null||capacity===null?"-":playerCount+"/"+capacity}</b></div>
              <div><small>Ping</small><b>{current.queried?current.ping:"-"}</b></div>
              <div><small>{t("Mode","โหมด","模式")}</small><b>{current.mode||"-"}</b></div>
              <div><small>{t("Language","ภาษา","语言")}</small><b>{current.language||"-"}</b></div>
            </div>
            <div className="xn-seg" role="group" aria-label={t("Server details","รายละเอียดเซิร์ฟเวอร์","服务器详情")}>
              <button type="button" className="xn-seg-btn" aria-pressed={detailTab==="players"} onClick={()=>setDetailTab("players")}>
                <Users size={13} aria-hidden="true"/> {t("Players","ผู้เล่น","玩家")} ({details?.players.length??0})
              </button>
              <button type="button" className="xn-seg-btn" aria-pressed={detailTab==="rules"} onClick={()=>setDetailTab("rules")}>
                <ListChecks size={13} aria-hidden="true"/> {t("Rules","กฎ","规则")} ({details?.rules.length??0})
              </button>
            </div>
            {detailsBusy&&<p className="xn-fs11 xn-muted" role="status">{t("Loading details…","กำลังโหลดรายละเอียด…","正在加载详情…")}</p>}
            {!detailsBusy&&detailTab==="players"&&<div className="xn-detail-list">
              {details?.players.length?details.players.slice(0,24).map(p=>
                <div key={p.id} className="xn-detail-row"><b>{p.name}</b><span className="xn-num">{p.score} · {p.ping}ms</span></div>)
                :<p className="xn-fs11 xn-muted">{t("No player list available","ไม่มีรายชื่อผู้เล่น","暂无玩家列表")}</p>}
            </div>}
            {!detailsBusy&&detailTab==="rules"&&<div className="xn-detail-list">
              {details?.rules.length?details.rules.slice(0,16).map(rule=>
                <div key={rule.name} className="xn-detail-row"><b title={rule.name}>{rule.name}</b><span className="xn-num" title={rule.value}>{rule.value}</span></div>)
                :<p className="xn-fs11 xn-muted">{t("No rules reported","ไม่มีกฎจากเซิร์ฟเวอร์","服务器未返回规则")}</p>}
            </div>}
            <div className="xn-detail-actions">
              <button type="button" className={"xn-icon-btn "+(current.favorite?"active":"")} aria-pressed={current.favorite}
                aria-label={current.favorite?"Remove favorite":"Add favorite"} disabled={busy} onClick={()=>void favorite(current)}>
                <Heart size={17} fill={current.favorite?"currentColor":"none"}/>
              </button>
              <button type="button" className="xn-btn primary" onClick={()=>{setJoinServer(current);setModal("join");}} disabled={busy}>
                <Play size={15} fill="currentColor"/>{t("Join server","เข้าเซิร์ฟเวอร์","进入服务器")}
              </button>
            </div>
          </>:<div className="xn-empty">{t("Select a server to view details","เลือกเซิร์ฟเวอร์เพื่อดูรายละเอียด","选择服务器查看详情")}</div>}
        </aside>
      </div>
    </div>

    {modal==="add"&&<ModalPortal onEscape={()=>setModal("none")}>
    <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)setModal("none");}}>
      <section className="xn-modal xn-glass-strong" role="dialog" aria-modal="true" aria-labelledby="xn-add-title">
        <header className="xn-modal-head"><h2 id="xn-add-title">{t("Add server","เพิ่มเซิร์ฟเวอร์","添加服务器")}</h2>
          <button type="button" className="xn-modal-close" aria-label="Close" onClick={()=>setModal("none")}>×</button></header>
        <div className="xn-modal-body">
          <p className="xn-fs12 xn-muted">{t("Add server manually to favorite list.","เพิ่มเซิร์ฟเวอร์ในรายการโปรดด้วยตนเอง","手动将服务器添加到收藏列表。")}</p>
          <label className="field" htmlFor="xn-add-address">{t("Server address","ที่อยู่เซิร์ฟเวอร์","服务器地址")}
            <input id="xn-add-address" value={address} maxLength={260} autoComplete="off" autoCapitalize="none" spellCheck={false}
              inputMode="url" aria-invalid={addressInvalid} onChange={e=>setAddress(e.target.value)}
              onKeyDown={e=>{if(e.key==="Enter")void addServer();}} autoFocus data-dialog-autofocus/>
          </label>
          <small className={"xn-fs11 "+(addressInvalid?"xn-danger-text":"xn-muted")}>
            {addressInvalid?t("Enter a valid hostname or IPv4 address and a port from 1 to 65535.","กรอกชื่อโฮสต์หรือ IPv4 และพอร์ต 1 ถึง 65535","请输入有效主机名或 IPv4 地址，端口 1 到 65535。"):t("Example: 127.0.0.1:7777","ตัวอย่าง: 127.0.0.1:7777","例如：127.0.0.1:7777")}
          </small>
          <button type="button" className="xn-btn primary" disabled={busy||!normalizedAddress} onClick={()=>void addServer()}>
            {busy?t("Adding…","กำลังเพิ่ม…","正在添加…"):t("Add","เพิ่ม","添加")}
          </button>
        </div>
      </section>
    </div>
    </ModalPortal>}

    {modal==="join"&&joinServer&&<ModalPortal onEscape={()=>setModal("none")}>
    <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)setModal("none");}}>
      <section className="xn-modal xn-glass-strong" role="dialog" aria-modal="true" aria-labelledby="xn-join-title">
        <header className="xn-modal-head"><h2 id="xn-join-title">{t("Connect to server","เชื่อมต่อเซิร์ฟเวอร์","连接服务器")}</h2>
          <button type="button" className="xn-modal-close" aria-label="Close" onClick={()=>setModal("none")}>×</button></header>
        <div className="xn-modal-body">
          <div className="xn-legacy-embed xn-join-embed">
            <ProfilePanel key={"join-"+joinServer.key} t={t} server={joinServer} action={onLaunch} onClose={()=>setModal("none")} onSaved={()=>void load()}/>
          </div>
        </div>
      </section>
    </div>
    </ModalPortal>}
  </section>;
}
