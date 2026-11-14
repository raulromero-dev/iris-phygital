import { PARTS } from './catalog.js';
import { SCREENS, MOTOR_IDS, DRIVER_IDS } from './options.js';
const add=(s,id,position,rotation=[0,0,0])=>{if(!s.instances.some(i=>i.id===id))s.instances.push({id,position,rotation,dimensions:[...PARTS[id].dimensions]});};
const connect=(s,c)=>{if(!s.connections.some(x=>x.id===c.id||[x.from,x.to].sort().join('|')===[c.from,c.to].sort().join('|')))s.connections.push({type:'Header / jumper',length:150,color:'#555555',status:'Planned',note:'',...c});};
// Compare one external screen at a time. Replacing the previous candidate and
// its cables is deliberate, undoable, and leaves the onboard OLED connected.
export function addScreen(s,id){
 const screen=SCREENS.find(p=>p.id===id);if(!screen)throw Error('Unknown display');
 const ids=new Set(SCREENS.map(p=>p.id));
 s.instances=s.instances.filter(i=>!ids.has(i.id));s.connections=s.connections.filter(c=>![c.from,c.to].some(ref=>ids.has(ref.split(':')[0])));
 add(s,id,[0,32,8]);s.decisions[id]=screen.ready?'Investigate':'Hold';
 if(screen.ready)for(const [pin,color]of [['sda','#3679bd'],['scl','#c2a81f'],['vcc','#bd3030'],['gnd','#333333']])connect(s,{id:id+'-'+pin,from:'expansion:i2c2-'+pin,to:id+':'+pin,type:'Grove → STEMMA QT (4528)',bundle:'Display cable',length:100,color,note:'Adafruit 4528: Grove I²C → JST-SH 4-pin STEMMA QT. Black GND, red V+, blue SDA, yellow SCL. Current QT display revision, default 0x3D. Confirm actual connector orientation.'});
}
export function addHaptics(s){
 const signals=['d0','d2','d6','d7'];
 MOTOR_IDS.forEach((id,n)=>{
  const x=n%2?31:-31,z=n<2?-40:40,driver=DRIVER_IDS[n];
  add(s,id,[x,16,z]);add(s,driver,[n%2?28:-28,29,n<2?-16:18],[0,90,0]);
  s.decisions[driver]='Investigate';
  connect(s,{id:driver+'-sig',from:'expansion:h-'+signals[n],to:driver+':sig',bundle:`Motor ${n+1} control`,type:'STEMMA 3-pin → jumper (3893/3894)',note:`Channel ${n+1}: ${signals[n].toUpperCase()} → driver SIG. White signal lead; select jumper gender to fit the carrier header. D2 requires microSD disabled/card removed; D6/D7 require UART unused. Configure PWM in firmware.`});
  for(const [pin,color]of [['vcc','#bd3030'],['gnd','#333333']])connect(s,{id:driver+'-'+pin,from:'motor-rail:'+pin,to:driver+':'+pin,bundle:`Motor ${n+1} control`,type:'STEMMA 3-pin → jumper (3893/3894)',color,note:'Red V+ / black GND from a regulated 3 V distribution rail. Supply SKU, input, splitter terminals and current rating are NOT selected; do not energize this study.'});
  for(const [pin,out]of [['positive','out+'],['negative','out-']])connect(s,{id:driver+'-'+out,from:driver+':'+out,to:id+':'+pin,bundle:`Motor ${n+1} leads`,type:'Motor leads → screw terminals',length:80,note:'Clamp the owned motor leads in the installed driver output screw terminals. No soldering; verify the very fine wires are retained and strain-relieved.'});
 });
 add(s,'motor-rail',[-62,8,20]);s.decisions['motor-rail']='Hold';
 connect(s,{id:'motor-common-ground',from:'motor-rail:gnd',to:'expansion:h-gnd',bundle:'Motor common ground',note:'Connect common ground only after selecting the motor supply and distribution hardware.'});
}
export function planningIssues(s){
 const has=id=>s.instances.some(i=>i.id===id),out=[];
 const screens=SCREENS.filter(p=>has(p.id));
 if(screens.filter(p=>p.address==='0x3D').length>1)out.push({title:'External screens share 0x3D',detail:'Use one of these displays on the shared I²C bus, or add a reviewed multiplexer.',ids:screens.map(p=>p.id)});
 for(const p of screens.filter(p=>!p.ready))out.push({title:`${p.short}: pinout and address pending`,detail:'Fit comparison only. Confirm installed header, pin order and actual I²C address; 0x3C would conflict with the onboard display.',ids:[p.id]});
 if(DRIVER_IDS.some(has))out.push({title:'Motor power design is incomplete',detail:'Four independent driver channels are planned, but the 3 V regulator, input, solderless distribution and combined stall-current budget are unresolved. The supply box remains outside the enclosure. Do not connect it to the battery or GPIO power.',ids:['motor-rail',...DRIVER_IDS]});
 return out;
}
