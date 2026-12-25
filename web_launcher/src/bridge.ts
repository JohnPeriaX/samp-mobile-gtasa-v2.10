export type Server = {key:string; name:string; address:string; mode:string; players:string; capacity:string; ping:string; language:string; country?:string; website?:string; locked:boolean; favorite:boolean; queried:boolean;isOmp?:boolean};
export type PlayerDetail = {id:string;name:string;score:string;ping:string};
export type RuleDetail = {name:string;value:string};
export type ServerDetails = {key:string;country:string;website:string;discord?:string;players:PlayerDetail[];rules:RuleDetail[]};
export type Snapshot = {nickname:string; version:string; language:string; mode:number; total:number; offset:number; loading:boolean; query:string; rows:Server[]; filters:{id:string;en:string;zh:string;count:number}[]; selectedFilters:string[]};
type Pending = {resolve:(value:unknown)=>void; reject:(error:Error)=>void; timer:number};
declare global {interface Window { NativeLauncher?: {post(message:string):void}; __launcherReply?: (raw:string)=>void; __launcherBack?: ()=>void; }}
const pending = new Map<number,Pending>();
let id = 0;
window.__launcherReply = (raw) => {
  try {
    const msg = JSON.parse(raw) as {id:number;ok:boolean;data:unknown;error?:string};
    const entry = pending.get(msg.id); if(!entry)return;
    pending.delete(msg.id); window.clearTimeout(entry.timer);
    if(msg.ok)entry.resolve(msg.data);else entry.reject(new Error(msg.error || "Request failed"));
  }catch{/* Ignore malformed replies */}
};
export function request<T>(method:string,args:Record<string,unknown>={}):Promise<T>{
  return new Promise((resolve,reject)=>{
    if(!window.NativeLauncher){reject(new Error("Android bridge unavailable"));return;}
    const next=++id;
    const timeout=method==="gallery.image"?20000:method==="gallery.export"||method==="data.report"||method.startsWith("mods.")?30000:method==="gallery.snapshot"||method==="diagnostics.report"||method==="server.details"?12000:5000;
    const timer=window.setTimeout(()=>{pending.delete(next);reject(new Error("Request timed out"));},timeout);
    pending.set(next,{resolve:v=>resolve(v as T),reject,timer});
    try{window.NativeLauncher.post(JSON.stringify({id:next,method,args}));}
    catch(error){window.clearTimeout(timer);pending.delete(next);reject(error);}
  });
}
