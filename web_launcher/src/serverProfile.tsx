import {ExternalLink,Globe,Radio} from "lucide-react";
import type {Server,ServerDetails} from "./bridge";
import type {Translate} from "./panels";

export function ServerProfile({server,details,loading,t,onOpenUrl}:{server:Server|null;details:ServerDetails|null;loading:boolean;t:Translate;onOpenUrl:(url:string)=>void}){
 const hasPlayers=!!details?.players?.length;
 const hasRules=!!details?.rules?.length;
 return <aside className="omp-info-pane" aria-label={t("Server information","ข้อมูลเซิร์ฟเวอร์","服务器信息")}>
   <section className="omp-info-block omp-info-player-block">
     <div className="omp-info-head"><span>{t("Player","ผู้เล่น","玩家")}</span><span>{t("Score","คะแนน","分数")}</span></div>
     <div className="omp-info-scroll">
       {!server?<div className="omp-info-empty"/>:loading?<div className="omp-info-hint">{t("Loading player list…","กำลังโหลดรายชื่อผู้เล่น…","正在加载玩家列表…")}</div>:
        hasPlayers?details!.players.map((p,i)=><div className="omp-info-player-row" key={p.id+"-"+i}>
          <span title={p.name}>{p.name||"-"}</span><b>{p.score||"-"}</b>
        </div>):<div className="omp-info-hint">{t("No player details available","ไม่มีข้อมูลผู้เล่น","暂无玩家信息")}</div>}
     </div>
   </section>
   <section className="omp-info-banner">
     {server?.website?<><Globe size={14}/><button type="button" title={server.website} onClick={()=>onOpenUrl(server.website||"")}>{server.website}<ExternalLink size={12}/></button></>:
      server?<><Radio size={14}/><span>{server.country||server.language||t("San Andreas Multiplayer","San Andreas Multiplayer","San Andreas Multiplayer")}</span></>:null}
   </section>
   <section className="omp-info-block omp-info-rules-block">
     <div className="omp-info-head"><span>{t("Rule","กฎ","规则")}</span><span>{t("Value","ค่า","值")}</span></div>
     <div className="omp-info-scroll">
       {!server?<div className="omp-info-empty"/>:loading?<div className="omp-info-hint">{t("Loading server rules…","กำลังโหลดกฎเซิร์ฟเวอร์…","正在加载服务器规则…")}</div>:
        hasRules?details!.rules.map((r,i)=><div className="omp-info-rule-row" key={r.name+"-"+i}>
          <span title={r.name}>{r.name}</span><b title={r.value}>{r.value}</b>
        </div>):<div className="omp-info-hint">{t("No rules supplied by this server","เซิร์ฟเวอร์ไม่ได้ส่งข้อมูลกฎ","服务器未提供规则")}</div>}
     </div>
   </section>
 </aside>;
}
