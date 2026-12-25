import {Globe, Gamepad2, Wrench, FolderOpen, MessageCircle} from "lucide-react";
import type {Translate} from "../panels";

export type RailKey = "multiplayer" | "singleplayer" | "tools" | "files";

export function SidebarRail({t,active,onSelect,onCommunity,version}:{
  t:Translate;active:RailKey|null;onSelect:(key:RailKey)=>void;onCommunity:()=>void;version:string;
}){
  const items:{key:RailKey;label:string;icon:typeof Globe}[]=[
    {key:"multiplayer",label:t("Multiplayer","ออนไลน์","联机"),icon:Globe},
    {key:"singleplayer",label:t("Singleplayer","คนเดียว","单机"),icon:Gamepad2},
    {key:"tools",label:t("Tools","เครื่องมือ","工具"),icon:Wrench},
    {key:"files",label:t("Files","ไฟล์","文件"),icon:FolderOpen},
  ];
  return <nav className="xn-rail xn-glass" aria-label="Main navigation">
    {items.map(item=>{
      const Icon=item.icon;
      return <button key={item.key} type="button"
        className={"xn-rail-btn "+(active===item.key?"active":"")}
        aria-current={active===item.key?"page":undefined}
        onClick={()=>onSelect(item.key)}>
        <span className="xn-rail-icon"><Icon size={20}/></span>
        <span className="xn-rail-label">{item.label}</span>
      </button>;
    })}
    <div className="xn-rail-spacer"/>
    <button type="button" className="xn-rail-community" onClick={onCommunity} aria-label="Community and logs">
      <MessageCircle size={16}/>
      <b>{t("Community","ชุมชน","社区")}</b>
      <small>v{version||"-"}</small>
    </button>
  </nav>;
}
