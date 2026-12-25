export type Setting = boolean | number | string;
export type Values = Record<string, Setting>;
export type SettingReport = {
  values: Values;
  options: Record<string, {label:string;value:number|string}[]>;
  ranges: Record<string, {min:number;max:number;step:number}>;
};

export const groups = [
  {name:["Gameplay","การเล่น","游戏"],items:[
    ["charset","Server encoding","รหัสภาษาเซิร์ฟเวอร์","服务器编码"],
    ["system_keyboard","System keyboard","แป้นพิมพ์ระบบ","系统键盘"],
    ["head_move","Head movement","ขยับศีรษะ","头部动作"],
    ["auto_climb","Auto climb","ปีนอัตโนมัติ","自动攀爬"],
    ["dl_custom_models","Custom models","โมเดลเพิ่มเติม","自定义模型"],
    ["km_enabled","Keyboard and mouse","คีย์บอร์ดและเมาส์","键盘和鼠标"],
    ["vibration","Vibration","การสั่น","振动"],
    ["joypad_invert_x","Invert gamepad X","กลับแกน X ของจอย","反转手柄 X 轴"],
    ["joypad_invert_y","Invert gamepad Y","กลับแกน Y ของจอย","反转手柄 Y 轴"]
  ]},
  {name:["Graphics","กราฟิก","画面"],items:[
    ["fullscreen","Full screen","เต็มหน้าจอ","全屏"],
    ["aspect_ratio","Aspect ratio","อัตราส่วนหน้าจอ","屏幕比例"],
    ["fps_limit","FPS limit","จำกัด FPS","帧率上限"],
    ["frame_limiter","Frame limiter","ตัวจำกัดเฟรม","帧数限制器"],
    ["gta_visual_fx","Visual effects","เอฟเฟกต์ภาพ","视觉效果"],
    ["gta_shadows","Shadows","เงา","阴影"],
    ["gta_car_reflections","Vehicle reflections","เงาสะท้อนรถ","车辆反射"],
    ["gta_traffic_mode","Traffic","ความหนาแน่นของรถ","交通密度"],
    ["gta_resolution","Resolution","ความละเอียด","分辨率"],
    ["gta_draw_distance","Draw distance","ระยะการมองเห็น","视距"],
    ["gta_brightness","Brightness","ความสว่าง","亮度"]
  ]},
  {name:["Camera","กล้อง","镜头"],items:[
    ["free_cam","Free camera","กล้องอิสระ","自由视角"],
    ["first_person_look","First person look","มุมมองบุคคลที่หนึ่ง","第一人称"],
    ["invert_look","Invert look","กลับทิศมุมมอง","反转视角"],
    ["ped_cam_zoom","On-foot zoom","ระยะกล้องตอนเดิน","步行镜头距离"],
    ["veh_cam_height","Vehicle camera","ความสูงกล้องบนรถ","载具镜头高度"],
    ["cam_sens_x","Horizontal sensitivity","ความไวแนวนอน","水平灵敏度"],
    ["cam_sens_y","Vertical sensitivity","ความไวแนวตั้ง","垂直灵敏度"],
    ["cam_sens_foot","On foot","ขณะเดิน","步行灵敏度"],
    ["cam_sens_veh","In vehicle","ขณะขับรถ","驾驶灵敏度"],
    ["cam_sens_aim","Aim sensitivity","ความไวขณะเล็ง","瞄准灵敏度"]
  ]},
  {name:["Interface","หน้าจอ","界面"],items:[
    ["display_fps","FPS counter","แสดง FPS","显示帧率"],
    ["show_gta_hud","Game HUD","HUD เกม","游戏界面"],
    ["show_radar","Radar","เรดาร์","雷达"],
    ["radar_tap_map","Tap radar for map","แตะเรดาร์เพื่อเปิดแผนที่","点击雷达打开地图"],
    ["show_nametags","Player names","ชื่อเหนือผู้เล่น","玩家名牌"],
    ["show_nametag_weapon","Weapon icon by name","ไอคอนข้างชื่อผู้เล่น","名牌武器图标"],
    ["nametag_size","Name tag size","ขนาดชื่อผู้เล่น","名牌大小"],
    ["textlabel_size","3D text size","ขนาดข้อความ 3 มิติ","3D 标签大小"],
    ["show_death_window","Death messages","แจ้งเตือนการตาย","死亡信息"],
    ["crosshair_style","Crosshair","รูปแบบเป้า","准星样式"],
    ["gta_subtitles","Subtitles","คำบรรยาย","字幕"],
    ["show_screenshot_btn","Screenshot button","ปุ่มจับภาพ","截图按钮"],
    ["screenshot_mode","Screenshot contents","สิ่งที่แสดงในภาพ","截图模式"]
  ]},
  {name:["Chat","แชต","聊天"],items:[
    ["timestamp","Timestamps","แสดงเวลา","时间戳"],
    ["chat_shadow","Text shadow","เงาตัวอักษร","文字阴影"],
    ["font_family","Font","แบบอักษร","字体"],
    ["font_size","Font size","ขนาดตัวอักษร","字号"],
    ["chat_strings","Lines","จำนวนบรรทัด","行数"],
    ["chat_posx","Position X","ตำแหน่งแนวนอน","横向位置"],
    ["chat_posy","Position Y","ตำแหน่งแนวตั้ง","纵向位置"],
    ["chat_sizex","Width","ความกว้าง","宽度"],
    ["chat_sizey","Height","ความสูง","高度"]
  ]},
  {name:["Audio","เสียง","音频"],items:[
    ["sfx_volume","Effects","เสียงเอฟเฟกต์","音效"],
    ["music_volume","Music","เพลง","音乐"],
    ["radio_autotune","Radio autotune","จูนวิทยุอัตโนมัติ","自动调频"],
    ["radio_station","Radio station","สถานีวิทยุ","电台"],
    ["voice_chat","Voice chat","แชตเสียง","语音聊天"],
    ["voice_volume","Voice volume","ระดับเสียงพูด","语音音量"],
    ["voice_mic_enable","Microphone","ไมโครโฟน","麦克风"],
    ["voice_mic_mode","Microphone mode","โหมดไมโครโฟน","麦克风模式"],
    ["voice_mic_volume","Microphone volume","ระดับไมโครโฟน","麦克风音量"],
    ["voice_btn_size","Voice button size","ขนาดปุ่มพูด","语音按钮大小"],
    ["voice_speaker_list","Show speakers","รายชื่อคนที่กำลังพูด","说话人列表"],
    ["voice_balancer","Volume balancing","ปรับระดับเสียงให้สมดุล","音量均衡"],
    ["voice_filter","Voice filter","กรองเสียงพูด","语音滤波"]
  ]}
] as const;

const graphics=(fx:number,shadows:number,reflections:number,res:number,draw:number)=>({
    gta_visual_fx:fx,gta_shadows:shadows,gta_car_reflections:reflections,gta_resolution:res,gta_draw_distance:draw
});
export const presets=[
    {name:["Low","ต่ำ","低"],values:graphics(0,0,0,60,40)},
    {name:["Balanced","สมดุล","均衡"],values:graphics(1,1,1,80,60)},
    {name:["High","สูง","高"],values:graphics(2,1,2,100,75)},
    {name:["Ultra","สูงสุด","极高"],values:graphics(3,2,3,100,100)}
] as const;
export const chatDefaults={font_size:25,chat_strings:8,chat_posx:100,chat_posy:20,chat_sizex:360,chat_sizey:110};

export function changes(original:Values,draft:Values){
    const values:Values={},base:Values={};
    for(const key of Object.keys(original))if(draft[key]!==original[key]&&draft[key]!==undefined){
        values[key]=draft[key];base[key]=original[key];
    }
    return {values,base};
}
export function matches(draft:Values,preset:Values){
    return Object.entries(preset).every(([key,v])=>draft[key]===v);
}
export function dependentDisabled(key:string,draft:Values){
    if(key==="radar_tap_map")return draft.show_radar===false;
    if(key==="show_nametag_weapon"||key==="nametag_size")return draft.show_nametags===false;
    if(key.startsWith("voice_")&&key!=="voice_chat"){
        return draft.voice_chat===false||(key==="voice_mic_mode"||key==="voice_mic_volume")&&draft.voice_mic_enable===false;
    }
    return false;
}
