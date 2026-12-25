const focusableSelector="a[href],button:not(:disabled),input:not(:disabled):not([type=hidden]),select:not(:disabled),textarea:not(:disabled),[tabindex]:not([tabindex='-1'])";

function visibleFocusable(root:ParentNode):HTMLElement[]{
 return Array.from(root.querySelectorAll<HTMLElement>(focusableSelector)).filter(node=>{
  const style=getComputedStyle(node);
  return node.getClientRects().length>0&&style.display!=="none"&&style.visibility!=="hidden"&&node.getAttribute("aria-hidden")!=="true";
 });
}

function containsNode(scope:ParentNode,node:HTMLElement){
 return scope===document||scope instanceof HTMLElement&&scope.contains(node);
}

export function installDialogFocus(dialog:HTMLElement,onEscape:()=>void,restoreTarget?:HTMLElement|null){
 const previous=restoreTarget?.isConnected?restoreTarget:document.activeElement instanceof HTMLElement?document.activeElement:null;
 if(!dialog.hasAttribute("tabindex"))dialog.tabIndex=-1;
 const nodes=visibleFocusable(dialog);
 const preferred=dialog.querySelector<HTMLElement>("[autofocus]:not(:disabled),[data-dialog-autofocus]:not(:disabled)");
 (preferred&&nodes.includes(preferred)?preferred:nodes[0]||dialog).focus({preventScroll:true});

 const handler=(event:KeyboardEvent)=>{
  if(event.key==="Escape"){
   event.preventDefault();
   event.stopPropagation();
   onEscape();
   return;
  }
  if(event.key!=="Tab")return;
  const items=visibleFocusable(dialog);
  if(!items.length){event.preventDefault();dialog.focus({preventScroll:true});return;}
  const first=items[0],last=items[items.length-1],active=document.activeElement;
  if(!dialog.contains(active)){
   event.preventDefault();
   (event.shiftKey?last:first).focus();
  }else if(event.shiftKey&&active===first){
   event.preventDefault();last.focus();
  }else if(!event.shiftKey&&active===last){
   event.preventDefault();first.focus();
  }
 };
 document.addEventListener("keydown",handler,true);
 return()=>{
  document.removeEventListener("keydown",handler,true);
  if(previous?.isConnected)previous.focus({preventScroll:true});
 };
}

export function installSpatialFocus(){
 const handler=(event:KeyboardEvent)=>{
  if(event.defaultPrevented||event.altKey||event.ctrlKey||event.metaKey||!["ArrowUp","ArrowDown","ArrowLeft","ArrowRight","Home","End"].includes(event.key))return;
  const active=document.activeElement as HTMLElement|null;
  const activeTab=active?.closest<HTMLButtonElement>('button[role="tab"]');
  const tablist=activeTab?.closest<HTMLElement>('[role="tablist"]');
  if(tablist&&activeTab&&["ArrowLeft","ArrowRight","Home","End"].includes(event.key)){
   const tabs=Array.from(tablist.querySelectorAll<HTMLButtonElement>('button[role="tab"]:not(:disabled)'));
   const current=tabs.indexOf(activeTab);
   if(current>=0&&tabs.length){
    const next=event.key==="Home"?0:event.key==="End"?tabs.length-1:(current+(event.key==="ArrowRight"?1:-1)+tabs.length)%tabs.length;
    event.preventDefault();
    tabs[next].focus({preventScroll:true});
    tabs[next].click();
    return;
   }
  }
  if(!["ArrowUp","ArrowDown","ArrowLeft","ArrowRight"].includes(event.key))return;
  if(active?.matches("input,textarea,select,[contenteditable=true]"))return;
  const dialog=document.querySelector<HTMLElement>("[role=dialog][aria-modal=true]");
  const filter=document.querySelector<HTMLElement>("#omp-filter-pop");
  const scope:ParentNode=dialog||filter||document;
  const nodes=visibleFocusable(scope);
  if(!nodes.length)return;
  if(!active||!containsNode(scope,active)||!nodes.includes(active)){event.preventDefault();nodes[0].focus();return;}
  const rect=active.getBoundingClientRect(),cx=(rect.left+rect.right)/2,cy=(rect.top+rect.bottom)/2;
  const horizontal=event.key==="ArrowLeft"||event.key==="ArrowRight";
  const sign=event.key==="ArrowLeft"||event.key==="ArrowUp"?-1:1;
  let best:HTMLElement|undefined,score=Infinity;
  for(const node of nodes){
   if(node===active)continue;
   const box=node.getBoundingClientRect(),dx=(box.left+box.right)/2-cx,dy=(box.top+box.bottom)/2-cy;
   const forward=(horizontal?dx:dy)*sign,side=Math.abs(horizontal?dy:dx);
   if(forward<=2)continue;
   const rank=forward+side*2.5;
   if(rank<score){score=rank;best=node;}
  }
  if(best){event.preventDefault();best.focus({preventScroll:true});best.scrollIntoView({block:"nearest",inline:"nearest"});}
 };
 document.addEventListener("keydown",handler);
 return()=>document.removeEventListener("keydown",handler);
}