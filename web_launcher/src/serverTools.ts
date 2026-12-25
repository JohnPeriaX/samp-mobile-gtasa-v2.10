import type {Server} from "./bridge";
export type SortMode="native"|"ping"|"players"|"name"|"mode";
export function metric(raw:string):number|null{
 const n=raw.trim();if(!/^\d+$/.test(n))return null;
 const v=Number(n);return Number.isSafeInteger(v)?v:null;
}
export function sortPage(rows:Server[],mode:SortMode,unlocked:boolean):Server[]{
 const result=rows.filter(r=>!unlocked||!r.locked);
 if(mode==="native")return result;
 return result.sort((a,b)=>{
  if(mode==="name")return a.name.localeCompare(b.name);
  if(mode==="mode")return a.mode.localeCompare(b.mode);
  const x=a.queried?metric(mode==="ping"?a.ping:a.players):null,y=b.queried?metric(mode==="ping"?b.ping:b.players):null;
  if(x===null)return y===null?0:1;if(y===null)return -1;
  return mode==="ping"?x-y:y-x;
 });
}

/** Mirrors WebServerActions.normalizeAddress; Android remains the authority. */
export function normalizeServerAddress(raw:string):string|null{
 if(raw.length>260)return null;
 const value=raw.trim().toLowerCase();
 if(!value)return null;
 const parts=value.split(":");
 if(parts.length>2||parts[0].length>253||!parts[0])return null;
 const host=parts[0];
 const labels=host.split(".");
 if(labels.some(label=>!/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/.test(label)))return null;
 if(/^[0-9.]+$/.test(host)){
  const octets=host.split(".");
  if(octets.length!==4||octets.some(octet=>octet.length>3||Number(octet)>255))return null;
 }
 if(parts.length===2&&!/^[0-9]{1,5}$/.test(parts[1]))return null;
 const port=parts.length===2?Number(parts[1]):7777;
 if(!Number.isInteger(port)||port<1||port>65535)return null;
 return host+":"+port;
}
