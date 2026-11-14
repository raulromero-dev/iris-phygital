import test from 'node:test';
import assert from 'node:assert/strict';
import { defaultState } from '../src/catalog.js';
import { validateState, checks } from '../src/engine.js';
import { addScreen, addHaptics, planningIssues } from '../src/planning.js';
import { HEADER_ROWS, PORTS, harnesses, connectionIssues, endpoint, connectionCsv } from '../src/connections.js';
test('seven physical contacts per side preserve D6 left, D7 right and carrier net order',()=>{
 assert.equal(HEADER_ROWS.length,7);assert.deepEqual(HEADER_ROWS[6],['d6','d7']);assert.deepEqual(HEADER_ROWS[0],['d0','5v']);
 for(const pair of HEADER_ROWS)for(const pin of pair){const x=PORTS.xiao.find(p=>p.id===pin),c=PORTS.expansion.find(p=>p.id==='h-'+pin);assert.equal(x.net,c.net);}
 assert(PORTS.xiao.find(p=>p.id==='d6').anchor[0]<0);assert(PORTS.xiao.find(p=>p.id==='d7').anchor[0]>0);
});
test('thermal harness has four separately anchored wires and antenna has its own bundle',()=>{const s=defaultState('bench'),h=harnesses(s);assert.equal(h.length,3);assert.equal(h[0].connections.length,4);assert.equal(new Set(PORTS.thermal.map(p=>JSON.stringify(p.anchor))).size,4);});
test('screen preview replaces the prior external display and maps a four-wire QT cable',()=>{
 const s=defaultState();addScreen(s,'oled-938');assert.equal(s.connections.filter(c=>c.bundle==='Display cable').length,4);assert.equal(s.instances.filter(i=>i.id==='expansion').length,1);
 addScreen(s,'oled-326');assert(!s.instances.some(i=>i.id==='oled-938'));assert(!s.connections.some(c=>c.to.startsWith('oled-938')));assert.equal(s.connections.length,11);
 addScreen(s,'oled-az');assert.equal(s.connections.length,7);assert(planningIssues(s).some(c=>c.title.includes('address pending')));
});
test('four independent channels use four drivers, never GPIO-to-motor, and leave supply input unconnected',()=>{
 const s=defaultState('bench');addHaptics(s);addHaptics(s);
 assert.equal(s.instances.filter(i=>i.id.startsWith('mosfet-')).length,4);assert.equal(s.instances.filter(i=>/^motor(?:-[234])?$/.test(i.id)).length,4);
 const controls=s.connections.filter(c=>c.id.endsWith('-sig'));assert.equal(controls.length,4);assert.equal(new Set(controls.map(c=>c.from)).size,4);
 assert.equal(s.connections.length,28);assert(!s.connections.some(c=>[c.from,c.to].includes('motor-rail:input')));
 for(const c of s.connections){assert(endpoint(s,c.from));assert(endpoint(s,c.to));assert(!connectionIssues(s,c).some(t=>t.includes('not a valid motor drive')));}
 assert(connectionIssues(s,controls[1]).some(t=>t.includes('microSD')));assert(checks(s).some(c=>c.title==='Motor power design is incomplete'));
 assert.deepEqual(validateState(s).connections,s.connections);assert(connectionCsv(s).includes('Motor + screw'));
});
test('two added QT screens are flagged for their shared 0x3D address',()=>{
 const s=defaultState();addScreen(s,'oled-938');s.instances.push({id:'oled-326',position:[0,0,0],rotation:[0,0,0],dimensions:[29.2,6.2,26.7]});assert(planningIssues(s).some(c=>c.title.includes('share 0x3D')));
});
test('a second GPIO source on one motor driver remains a visible wiring conflict',()=>{
 const s=defaultState();addHaptics(s);const c={...s.connections.find(c=>c.id==='mosfet-1-sig'),id:'second-signal',from:'xiao:d8'};
 assert(connectionIssues(s,c).some(t=>t.includes('multiple planned sources')));s.connections.push(c);assert(checks(s).some(c=>c.detail.includes('multiple planned sources')));
});
