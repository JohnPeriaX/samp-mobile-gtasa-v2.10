import {useEffect, useRef, useState} from "react";
import {Music, Play, Pause, SkipBack, SkipForward, Repeat, ListMusic, Volume2} from "lucide-react";
import {currentTrack, nextIndex, type MusicState} from "./music";
import type {Translate} from "../panels";

export function MusicPlayerWidget({t,state,onChange,onOpenList}:{
  t:Translate;
  state:MusicState;
  onChange:(next:MusicState)=>void;
  onOpenList:()=>void;
}){
  const audio=useRef<HTMLAudioElement|null>(null);
  const [playing,setPlaying]=useState(false);
  const [error,setError]=useState("");
  const track=currentTrack(state);

  useEffect(()=>{
    const el=audio.current;
    if(!el)return;
    el.volume=state.volume;
  },[state.volume]);

  useEffect(()=>{
    const el=audio.current;
    if(!el||!track){setPlaying(false);return;}
    if(el.src!==track.src){el.src=track.src;el.load();}
    setError("");
  },[track?.id,track?.src]);

  const toggle=async()=>{
    const el=audio.current;
    if(!el||!track)return;
    try{
      if(playing){el.pause();setPlaying(false);}
      else{await el.play();setPlaying(true);}
      setError("");
    }catch{
      setPlaying(false);
      setError("Playback blocked");
    }
  };

  const step=(delta:number)=>{
    if(!state.tracks.length)return;
    onChange({...state,index:nextIndex(state,delta)});
  };

  const onEnded=()=>{
    if(state.loop){const el=audio.current;if(el){el.currentTime=0;void el.play().catch(()=>setPlaying(false));return;}}
    if(state.tracks.length>1){step(1);}
    else setPlaying(false);
  };

  return <div className="xn-music xn-glass" role="region" aria-label="Music player">
    <span className="xn-music-cover" aria-hidden="true"><Music size={18}/></span>
    <div className="xn-music-main">
      <div className="xn-music-meta">
        <b title={track?.name}>{track?.name||t("No music","ยังไม่มีเพลง","暂无音乐")}</b>
        <small>{error||(track?(playing?t("Playing","กำลังเล่น","正在播放"):t("Paused","หยุดชั่วคราว","已暂停")):t("Local music","เพลงในเครื่อง","本地音乐"))}</small>
      </div>
      <div className="xn-music-controls">
        <button type="button" className={"xn-music-btn "+(state.loop?"active":"")} aria-label="Repeat" aria-pressed={state.loop}
          onClick={()=>onChange({...state,loop:!state.loop})}>
          <Repeat size={14}/>
        </button>
        <button type="button" className="xn-music-btn" aria-label="Previous track" disabled={!state.tracks.length} onClick={()=>step(-1)}>
          <SkipBack size={15}/>
        </button>
        <button type="button" className={"xn-music-btn play"} aria-label={playing?"Pause":"Play"} disabled={!track} onClick={()=>void toggle()}>
          {playing?<Pause size={16}/>:<Play size={16}/>}
        </button>
        <button type="button" className="xn-music-btn" aria-label="Next track" disabled={!state.tracks.length} onClick={()=>step(1)}>
          <SkipForward size={15}/>
        </button>
        <button type="button" className="xn-music-btn" aria-label="Playlist" onClick={onOpenList}>
          <ListMusic size={15}/>
        </button>
      </div>
      <div className="xn-music-volume">
        <Volume2 size={14} aria-hidden="true"/>
        <input className="xn-music-vol" type="range" min={0} max={1} step={0.01} value={state.volume}
          aria-label="Volume" onChange={e=>onChange({...state,volume:Number(e.target.value)})}/>
      </div>
    </div>
    <audio ref={audio} onEnded={onEnded} onPause={()=>setPlaying(false)} onPlay={()=>setPlaying(true)} preload="none"/>
  </div>;
}
