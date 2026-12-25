import {useEffect,useRef} from "react";
import type {ReactNode} from "react";
import type {JSX} from "react";
import {createPortal} from "react-dom";
import {installDialogFocus} from "../focus";

/* Modals must mount under .xn-root, not inside a backdrop-filtered panel:
   a filtered ancestor becomes the containing block for position:fixed and
   creates a stacking context that lets the music widget paint above dialogs. */
export function ModalPortal({children,onEscape,locked=false}:{children:ReactNode;onEscape?:()=>void;locked?:boolean}){
  const host=typeof document!=="undefined"?(document.querySelector(".xn-root")??document.body):null;
  const lockedRef=useRef(locked);
  lockedRef.current=locked;
  const escapeRef=useRef(onEscape);
  escapeRef.current=onEscape;
  useEffect(()=>{
    if(!host)return;
    const dialogs=host.querySelectorAll<HTMLElement>('[role="dialog"][aria-modal="true"]');
    const dialog=dialogs[dialogs.length-1];
    if(!dialog)return;
    return installDialogFocus(dialog,()=>{if(!lockedRef.current)escapeRef.current?.();});
  },[host]);
  if(!host)return null;
  return createPortal(children,host);
}

/* GlassCard — the base frosted panel. */
export function GlassCard({children,className="",as="div",...rest}:{
  children?:ReactNode;className?:string;as?:keyof JSX.IntrinsicElements;
}&Record<string,unknown>){
  const Tag=as as keyof JSX.IntrinsicElements;
  return <Tag className={"xn-card xn-glass "+className} {...rest}>{children}</Tag>;
}

/* GlassPill — capsule chip: label, optional icon, optional trailing node. */
export function GlassPill({children,className="",icon,trailing,as="div",...rest}:{
  children?:ReactNode;className?:string;icon?:ReactNode;trailing?:ReactNode;
  as?:keyof JSX.IntrinsicElements;
}&Record<string,unknown>){
  const Tag=as as keyof JSX.IntrinsicElements;
  return <Tag className={"xn-pill xn-glass "+className} {...rest}>
    {icon&&<span className="xn-pill-icon" aria-hidden="true">{icon}</span>}
    <span className="xn-pill-label">{children}</span>
    {trailing&&<span className="xn-pill-trailing">{trailing}</span>}
  </Tag>;
}

/* GlassToggle — accessible switch. */
export function GlassToggle({checked,onChange,label,disabled=false,id}:{
  checked:boolean;onChange:(next:boolean)=>void;label:string;disabled?:boolean;id?:string;
}){
  return <button type="button" id={id} role="switch" aria-checked={checked} aria-label={label}
    disabled={disabled} className={"xn-toggle "+(checked?"on":"")}
    onClick={()=>onChange(!checked)}>
    <span className="xn-toggle-thumb" aria-hidden="true"/>
  </button>;
}

/* GlassIconButton — circular icon button with an accessible name. */
export function GlassIconButton({children,label,onClick,className="",disabled=false,active=false,...rest}:{
  children:ReactNode;label:string;onClick?:()=>void;className?:string;disabled?:boolean;active?:boolean;
}&Record<string,unknown>){
  return <button type="button" className={"xn-icon-btn "+(active?"active ":"")+className}
    aria-label={label} title={label} disabled={disabled} onClick={onClick} {...rest}>
    {children}
  </button>;
}

/* GlassModal — floating dialog shell with a title row and a close button. */
export function GlassModal({title,onClose,children,className="",wide=false,labelledBy}:{
  title:string;onClose:()=>void;children:ReactNode;className?:string;wide?:boolean;labelledBy?:string;
}){
  const id=labelledBy??"xn-modal-title";
  return <div className="xn-modal-backdrop" onMouseDown={e=>{if(e.target===e.currentTarget)onClose();}}>
    <section className={"xn-modal xn-glass-strong "+(wide?"wide ":"")+className}
      role="dialog" aria-modal="true" aria-labelledby={id}>
      <header className="xn-modal-head">
        <h2 id={id}>{title}</h2>
        <button type="button" className="xn-modal-close" aria-label="Close" onClick={onClose}>×</button>
      </header>
      <div className="xn-modal-body">{children}</div>
    </section>
  </div>;
}
