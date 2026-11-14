// Functional pin names, never guessed left-to-right physical connector order.
// Anchors are normalized proxy coordinates for routing, not PCB CAD coordinates.
const port=(id,label,signal,group,anchor=[0,0,0],rail=null)=>({id,label,signal,group,anchor,rail});
const i2c=(prefix,group,anchor=[1,0,0])=>[
 port(prefix+'sda','SDA','sda',group,anchor),port(prefix+'scl','SCL','scl',group,anchor),
 port(prefix+'vcc','VCC · verify rail','power',group,anchor,'unknown'),port(prefix+'gnd','GND','ground',group,anchor,'0')];
export const PORTS={
 xiao:[...[[0,1],[1,2],[2,3],[3,4],[4,5],[5,6],[6,43],[7,44],[8,7],[9,8],[10,9]].map(([d,g])=>port('d'+d,`D${d} / GPIO${g}${d===4?' · SDA':d===5?' · SCL':d===1?' · button':d===3?' · buzzer':''}`,d===4?'sda':d===5?'scl':d===6?'tx':d===7?'rx':'gpio','Headers',[d<6?-1:1,0,(d%6)/3-.8],'3.3')),
  port('3v3','3V3','power','Power',[1,0,-.7],'3.3'),port('gnd','GND','ground','Power',[1,0,-.4],'0'),port('5v','5V / VBUS','power','Power',[1,0,-1],'5'),port('bat+','BAT+ pad','power','Battery pads',[-.3,-1,0],'cell'),port('bat-','BAT− pad','ground','Battery pads',[.3,-1,0],'0'),port('rf','U.FL · 2.4 GHz','rf','Antenna',[.8,1,.7]),port('usb','USB-C','usb','USB',[-.4,.6,-1])],
 expansion:[...i2c('i2c1-','Grove I²C 1',[1,0,-.5]),...i2c('i2c2-','Grove I²C 2',[1,0,.5]),port('bat+','Battery + · verify','power','Battery socket',[-.6,-.3,1],'cell'),port('bat-','Battery − · verify','ground','Battery socket',[-.6,-.3,1],'0'),port('uart-tx','TX / D6','tx','Grove UART',[.2,0,1],'3.3'),port('uart-rx','RX / D7','rx','Grove UART',[.2,0,1],'3.3'),port('uart-vcc','VCC · verify rail','power','Grove UART',[.2,0,1],'unknown'),port('uart-gnd','GND','ground','Grove UART',[.2,0,1],'0'),port('a0','A0 / D0','gpio','Analog / digital',[-1,0,.5],'3.3'),port('analog-spare','Second signal · unverified','unknown','Analog / digital',[-1,0,.5]),port('analog-vcc','VCC · verify rail','power','Analog / digital',[-1,0,.5],'unknown'),port('analog-gnd','GND','ground','Analog / digital',[-1,0,.5],'0'),port('3v3','3V3 header','power','Headers',[-1,0,0],'3.3'),port('gnd','GND header','ground','Headers',[-1,0,.3],'0')],
 thermal:i2c('','Breakout · physical pin order unverified',[.6,-.4,.7]),
 battery:[port('positive','Pack + · meter polarity','power','JST-PH 2.0',[.4,0,-1],'cell'),port('negative','Pack − · meter polarity','ground','JST-PH 2.0',[-.4,0,-1],'0')],
 rod:[port('rf','RP-SMA feed via U.FL pigtail','rf','Antenna feed',[0,0,1])],
 strip:[port('rf','RF feed · confirm U.FL variant','rf','Antenna feed',[-1,0,0])],
 rf:[port('in','RF IN · SMA','rf','RF input',[-1,0,0]),port('out','VOUT · measure range','analog','Detector output',[1,0,0],'unknown'),port('supply','Supply · board unverified','power','Power',[0,0,-1],'unknown'),port('gnd','GND','ground','Power',[.3,0,-1],'0'),port('vset','VSET · mode dependent','analog','Control',[1,0,.4],'unknown')],
 motor:[port('positive','Motor + lead','motor','Motor leads',[.3,0,-1]),port('negative','Motor − lead','motor','Motor leads',[-.3,0,-1])],
 driver:[...i2c('','Driver breakout',[0,0,-1]),port('out+','OUT+','motor','Motor output',[.3,0,1]),port('out-','OUT−','motor','Motor output',[-.3,0,1]),port('trigger','IN / TRIG · confirm breakout','gpio','Control',[-1,0,0],'3.3')],
 charger:[port('in','Input +5V','power','Input',[-1,0,0],'5'),port('gnd','GND','ground','Common',[-1,0,.3],'0'),port('bat+','BAT+','power','Battery',[1,0,.4],'cell'),port('bat-','BAT−','ground','Battery',[1,0,.7],'0'),port('load+','System / load + · verify','power','Load',[1,0,-.5],'unknown'),port('load-','System / load −','ground','Load',[1,0,-.8],'0')],
 jst:['A','B'].flatMap((end,e)=>[1,2].map((pin,n)=>port(`${end}${pin}`,`${end} contact ${pin} · meter continuity`,'unknown',`Cable end ${end}`,[n*.6-.3,0,e?1:-1]))),
 headers:Array.from({length:40},(_,n)=>port('p'+(n+1),`Pin ${n+1}`,'unknown','Unassigned header',[n/19.5-1,0,0])),
};
PORTS.grove=['A','B'].flatMap((end,e)=>Array.from({length:4},(_,n)=>port(`${end}${n+1}`,`${end} contact ${n+1} · trace function`,'unknown',`Cable end ${end}`,[(n-1.5)/2,0,e?1:-1])));
PORTS['grove-tail']=['A','wire'].flatMap((end,e)=>Array.from({length:4},(_,n)=>port(`${end}${n+1}`,`${end} ${n+1} · trace function`,'unknown',e?'Exposed conductors':'Grove contacts',[(n-1.5)/2,0,e?1:-1])));
PORTS.jumper=[port('a','End A','unknown','Jumper',[0,0,-1]),port('b','End B','unknown','Jumper',[0,0,1])];
export const INTERNALS={
 expansion:[
  {name:'XIAO socket',route:'14-pin socket seats the XIAO. D4/D5 join the shared I²C bus.',evidence:'Project + Seeed'},
  {name:'128 × 64 OLED',route:'SDA ← D4 / GPIO5; SCL ← D5 / GPIO6. Power is onboard.',evidence:'Phygital.ino · SSD1306'},
  {name:'User button',route:'Button signal → D1 / GPIO2; active-low input with pull-up in firmware.',evidence:'Phygital.ino'},
  {name:'Passive buzzer',route:'Drive ← A3 / D3 / GPIO4. Existing firmware uses tone().',evidence:'Phygital.ino'},
  {name:'2 × Grove I²C',route:'Both sockets share SDA D4 and SCL D5. VCC rail must be checked on the actual board.',evidence:'Project + Seeed'},
  {name:'RTC + coin cell',route:'PCF8563 clock uses the I²C bus. Coin cell is RTC backup, not the main device supply.',evidence:'Seeed expansion example'},
  {name:'microSD',route:'SPI peripheral. Exact chip-select and shared pin allocation need the carrier schematic.',evidence:'Seeed · pin audit pending'},
  {name:'Charger + battery socket',route:'1S LiPo socket and onboard charge circuit. Verify polarity and power path before adding a separate charger.',evidence:'Seeed · board revision pending'},
 ],
 xiao:[{name:'ESP32-S3',route:'2.4 GHz Wi-Fi + BLE; 3.3 V logic. D4 / GPIO5 SDA; D5 / GPIO6 SCL.',evidence:'Seeed pin map'}, {name:'USB-C + onboard charger',route:'USB data/power and 1S battery pads. Do not assume a second charger can be connected in parallel.',evidence:'Seeed battery guidance'}, {name:'U.FL radio connector',route:'RF feed for one matched 2.4 GHz antenna.',evidence:'Seeed U.FL-R-SMT1 / LNA_IN'}],
 thermal:[{name:'MLX90640 array',route:'32 × 24 pixels; I²C address 0x33. Bare IC needs 3.3 V.',evidence:'Melexis'}, {name:'Seller breakout + 4-pin cable',route:'VCC, GND, SCL, SDA labels visible in the screenshot. Physical pin order, regulator and pull-ups need verification.',evidence:'User screenshot'}],
 battery:[{name:'1S pouch + protection PCB',route:'3.7 V nominal, 4.2 V full. Positive and negative reach the JST through the pack protection board.',evidence:'Screenshot listing; circuit unverified'}],
 rf:[{name:'AD8317 + shield',route:'RF IN → logarithmic detector → analog VOUT. VSET configures measurement/control; exact board wiring unverified.',evidence:'Analog Devices + screenshot'}],
 motor:[{name:'ERM motor',route:'Two leads power the eccentric rotating mass. Requires a driver, not a GPIO supply.',evidence:'Screenshot 3 V motor'}],
 strip:[{name:'Flexible antenna + coax',route:'RF conductor and shield feed the antenna. Exact product and connector have not been chosen.',evidence:'Candidate'}],
 rod:[{name:'Antenna + adapter cable',route:'U.FL → coax → RP-SMA bulkhead → antenna. Confirm centre contact and gender at each mating interface.',evidence:'Screenshot listing'}],
 jst:[{name:'Two conductors',route:'Meter A1/A2 to B1/B2 and mark polarity. Straight-through mapping is not assumed.',evidence:'Continuity test required'}],
 headers:[{name:'40 independent pins',route:'Separate conductors on a 2.54 mm pitch. No two pins are connected unless soldered or wired.',evidence:'Screenshot listing'}],
 driver:[{name:'DRV2605L',route:'I²C controls OUT+/OUT− for ERM/LRA. Supply, breakout pinout and motor configuration need review.',evidence:'TI + candidate breakout'}],
 charger:[{name:'BQ24074 power path',route:'USB input → charger / managed system output; BAT connects to one protected 1S pack. Breakout not selected.',evidence:'TI + project plan'}],
};
export const CABLE_TYPES=['Grove / 4-wire harness','JST-PH pigtail','U.FL coax / adapter','Hook-up wire','Header / jumper','Custom cable'];
export function portsFor(state,id){return PORTS[id]||state.custom?.find(p=>p.id===id)?.ports||[];}
export function endpoint(state,ref){const [id,pin]=ref.split(':');const p=portsFor(state,id).find(p=>p.id===pin);return p?{...p,part:id,ref}:null;}
export function endpointLabel(state,ref){const p=endpoint(state,ref);return p?`${p.group} · ${p.label}`:ref;}
export function seedConnections(preset='compact'){
 const antenna=preset==='bench'?'rod':'strip';
 return [
 ...['sda','scl','vcc','gnd'].map((pin,i)=>({id:'thermal-'+pin,from:'expansion:i2c1-'+pin,to:'thermal:'+pin,type:'Grove / 4-wire harness',bundle:'Thermal harness',length:100,color:['#47a6a0','#d5ae49','#ce7560','#65716e'][i],status:'Planned',note:'Functional map from project. Verify connector order, supply and pull-ups.'})),
 {id:'battery-positive',from:'battery:positive',to:'expansion:bat+',type:'JST-PH pigtail',bundle:'Battery cable',length:80,color:'#ce7560',status:'Planned',note:'Verify both connector polarities with a meter.'},
 {id:'battery-negative',from:'battery:negative',to:'expansion:bat-',type:'JST-PH pigtail',bundle:'Battery cable',length:80,color:'#65716e',status:'Planned',note:'Verify both connector polarities with a meter.'},
 {id:'antenna-rf',from:'xiao:rf',to:antenna+':rf',type:'U.FL coax / adapter',bundle:'Antenna coax',length:preset==='bench'?150:80,color:'#8d7cb4',status:'Planned',note:preset==='bench'?'15 cm pigtail per listing; RP-SMA mating to verify.':'Placeholder length; select exact strip and U.FL variant.'}
 ];
}
export function activeConnections(state){const ids=new Set(state.instances.map(i=>i.id));return (state.connections||[]).filter(c=>ids.has(c.from.split(':')[0])&&ids.has(c.to.split(':')[0]));}
export function connectionIssues(state,c){
 const a=endpoint(state,c.from),b=endpoint(state,c.to);const out=[];
 if(!a||!b)return ['Unknown endpoint.'];
 const ids=new Set(state.instances.map(i=>i.id));if(!ids.has(a.part)||!ids.has(b.part))out.push('One endpoint is outside the assembly.');
 if((a.signal==='ground'&&b.signal==='power')||(b.signal==='ground'&&a.signal==='power'))out.push('Power-to-ground short. Do not wire this.');
 if((a.signal==='motor')!==(b.signal==='motor'))out.push('Motor requires a driver output; this is not a valid motor drive pair.');
 if((a.signal==='rf')!==(b.signal==='rf'))out.push('RF coax must connect RF endpoints.');
 if((a.signal==='sda'&&b.signal==='scl')||(a.signal==='scl'&&b.signal==='sda'))out.push('I²C data and clock are crossed.');
 if(a.signal==='power'&&b.signal==='power'&&a.rail!==b.rail&&a.rail!=='unknown'&&b.rail!=='unknown')out.push('Power rails differ. A regulator or reviewed power path is required.');
 if((a.signal==='power'&&['gpio','sda','scl','tx','rx','analog'].includes(b.signal))||(b.signal==='power'&&['gpio','sda','scl','tx','rx','analog'].includes(a.signal)))out.push('Power connected to a signal pin. Check the circuit before wiring.');
 if(a.rail==='unknown'||b.rail==='unknown')out.push('Voltage range or breakout supply is unverified.');
 if(a.signal==='unknown'||b.signal==='unknown')out.push('Unassigned contact. Record continuity and signal purpose.');
 if(a.signal==='analog'||b.signal==='analog')out.push('Verify ADC range, protection, pin availability and calibration.');
 if([a,b].some(p=>p.part==='xiao'&&['d1','d3'].includes(p.id)))out.push('Pin already serves the onboard button or buzzer. Review that connection before reuse.');
 if([a,b].some(p=>p.part==='xiao'&&['d8','d9','d10'].includes(p.id)))out.push('SPI pins may be shared with the carrier microSD. Audit the carrier schematic.');
 const conflicts=(state.connections||[]).filter(other=>other.id!==c.id&&[other.from,other.to].some(ref=>ref===c.from||ref===c.to));
 if([a,b].some(p=>p.signal==='power')&&conflicts.length)out.push('Power contact has multiple planned connections. Verify sources and the charging path.');
 if(a.signal==='rf'&&conflicts.length)out.push('RF feed has more than one cable; a reviewed switch/splitter would be needed.');
 if(a.part==='battery'||b.part==='battery')out.push('Meter polarity and verify the single charging path.');
 const ai=state.instances.find(i=>i.id===a.part),bi=state.instances.find(i=>i.id===b.part);
 if(ai&&bi){const dist=Math.hypot(...ai.position.map((v,i)=>v-bi.position[i]));if(c.length&&c.length<dist/2)out.push('Cable is short relative to the part centres; measure the routed path.');}
 if(c.status!=='Bench checked')out.push('Planned wiring; not physically verified.');
 return [...new Set(out)];
}
export function connectionCsv(state){const rows=[['From component','From pin','To component','To pin','Cable','Harness','Length mm','Status','Notes']];for(const c of state.connections||[]){const a=endpoint(state,c.from),b=endpoint(state,c.to);rows.push([a?.part||'',a?.label||c.from,b?.part||'',b?.label||c.to,c.type,c.bundle,c.length,c.status,c.note]);}return rows.map(r=>r.map(v=>'"'+String(v??'').replaceAll('"','""')+'"').join(',')).join('\n');}
