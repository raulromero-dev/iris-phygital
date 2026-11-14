import * as THREE from 'three';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { TransformControls } from 'three/addons/controls/TransformControls.js';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { GLTFExporter } from 'three/addons/exporters/GLTFExporter.js';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { activeConnections, endpoint } from './connections.js';
import { partFor, radians } from './engine.js';
export class AssemblyViewer {
  constructor(host,{onSelect,onMove,onDragStart,onDragEnd,onError}){
    this.host=host;this.callbacks={onSelect,onMove,onDragStart,onDragEnd,onError};this.groups=new Map();this.cache=new Map();this.labels=new Map();this.explode=0;this.showLabels=false;this.showWires=true;this.mode='inspect';
    this.scene=new THREE.Scene();this.scene.background=new THREE.Color('#fafafa');this.scene.fog=new THREE.Fog('#fafafa',650,1300);
    this.renderer=new THREE.WebGLRenderer({antialias:true,alpha:false,preserveDrawingBuffer:true});this.renderer.setPixelRatio(Math.min(devicePixelRatio,2.5));this.renderer.shadowMap.enabled=true;this.renderer.shadowMap.type=THREE.PCFSoftShadowMap;this.renderer.outputColorSpace=THREE.SRGBColorSpace;this.renderer.toneMapping=THREE.ACESFilmicToneMapping;this.renderer.toneMappingExposure=1.1;host.prepend(this.renderer.domElement);
    this.renderer.domElement.setAttribute('aria-label','Interactive 3D assembly. Drag to orbit, scroll to zoom; select parts from the component list for keyboard editing.');this.renderer.domElement.setAttribute('role','img');
    this.camera=new THREE.OrthographicCamera(-130,130,130,-130,.1,2000);this.camera.position.set(150,190,200);this.camera.zoom=1.25;
    this.orbit=new OrbitControls(this.camera,this.renderer.domElement);this.orbit.target.set(0,10,0);this.orbit.enableDamping=true;this.orbit.minZoom=.35;this.orbit.maxZoom=6;
    // Studio reflections reveal metal contacts and fine CAD edges without adding UI color.
    const pmrem=new THREE.PMREMGenerator(this.renderer),room=new RoomEnvironment();
    this.scene.environment=pmrem.fromScene(room,.04).texture;this.scene.environmentIntensity=.6;room.dispose();pmrem.dispose();
    this.scene.add(new THREE.HemisphereLight(0xffffff,0x808080,1.6));
    const key=new THREE.DirectionalLight(0xffffff,2.5);key.position.set(-100,250,120);key.castShadow=true;key.shadow.mapSize.set(4096,4096);Object.assign(key.shadow.camera,{left:-180,right:180,top:180,bottom:-180,near:1,far:600});key.shadow.bias=-.001;key.shadow.normalBias=.6;this.scene.add(key);
    const fill=new THREE.DirectionalLight(0xffffff,1.2);fill.position.set(150,80,-100);this.scene.add(fill);
    const floor=new THREE.Mesh(new THREE.PlaneGeometry(2500,2500),new THREE.MeshStandardMaterial({color:'#fafafa',roughness:1}));floor.rotation.x=-Math.PI/2;floor.position.y=-2.4;floor.receiveShadow=true;this.scene.add(floor);
    const grid=new THREE.GridHelper(600,60,0xd4d4d4,0xe5e5e5);grid.position.y=-2.3;grid.material.transparent=true;grid.material.opacity=.5;this.scene.add(grid);
    this.leaders=document.createElementNS('http://www.w3.org/2000/svg','svg');this.leaders.classList.add('label-leaders');this.host.append(this.leaders);
    this.assembly=new THREE.Group();this.scene.add(this.assembly);this.enclosure=new THREE.Group();this.scene.add(this.enclosure);this.wires=new THREE.Group();this.scene.add(this.wires);
    this.transform=new TransformControls(this.camera,this.renderer.domElement);this.transform.setSize(.75);this.transform.setTranslationSnap(1);this.transform.setRotationSnap(Math.PI/12);this.scene.add(this.transform.getHelper());
    this.transform.addEventListener('mouseDown',()=>onDragStart());
    this.transform.addEventListener('dragging-changed',e=>{this.orbit.enabled=!e.value;this.dragging=e.value;});
    this.transform.addEventListener('objectChange',()=>{
      const g=this.transform.object;if(!g||!this.dragging)return;
      onMove(g.userData.partId,g.position.toArray(),[g.rotation.x,g.rotation.y,g.rotation.z].map(v=>v*180/Math.PI));
    });
    this.transform.addEventListener('mouseUp',()=>onDragEnd());
    this.selection=new THREE.Box3Helper(new THREE.Box3(),0x171717);this.selection.visible=false;this.scene.add(this.selection);
    const ray=new THREE.Raycaster(),pointer=new THREE.Vector2();let start=[0,0];
    this.renderer.domElement.addEventListener('pointerdown',e=>{start=[e.clientX,e.clientY];});
    this.renderer.domElement.addEventListener('pointerup',e=>{
      if(this.dragging||this.transform.axis||Math.hypot(e.clientX-start[0],e.clientY-start[1])>5)return;
      const rect=host.getBoundingClientRect();pointer.set((e.clientX-rect.left)/rect.width*2-1,-(e.clientY-rect.top)/rect.height*2+1);ray.setFromCamera(pointer,this.camera);
      const hit=ray.intersectObjects(this.assembly.children,true)[0];if(hit){let o=hit.object;while(o&&!o.userData.partId)o=o.parent;if(o)onSelect(o.userData.partId);}
    });
    this.observer=new ResizeObserver(()=>this.resize());this.observer.observe(host);this.resize();this.frame();
  }
  resize(){const w=this.host.clientWidth,h=this.host.clientHeight;if(!w||!h)return;this.renderer.setSize(w,h);const span=100;this.camera.left=-span*w/h;this.camera.right=span*w/h;this.camera.top=span;this.camera.bottom=-span;this.camera.updateProjectionMatrix();}
  async load(part){
    if(this.cache.has(part.id))return this.cache.get(part.id);
    const promise=(async()=>{
      if(part.id.startsWith('custom-'))return new THREE.Mesh(new RoundedBoxGeometry(...part.dimensions,2,.5),new THREE.MeshStandardMaterial({color:part.color,roughness:.5}));
      try{const gltf=await new GLTFLoader().loadAsync(`${import.meta.env.BASE_URL}models/${part.id}.glb?detail=2`);const group=gltf.scene;const box=new THREE.Box3().setFromObject(group);const size=box.getSize(new THREE.Vector3());const center=box.getCenter(new THREE.Vector3());group.position.sub(center);const normalized=new THREE.Group();normalized.add(group);const ratios=part.dimensions.map((d,i)=>d/[size.x,size.y,size.z][i]);if(part.id==='xiao')normalized.scale.setScalar(Math.min(...ratios));else normalized.scale.set(...ratios);return normalized;}
      catch(error){this.callbacks.onError(`Could not load ${part.short}; showing a dimension box.`);return new THREE.Mesh(new THREE.BoxGeometry(...part.dimensions),new THREE.MeshStandardMaterial({color:part.color}));}
    })();this.cache.set(part.id,promise);return promise;
  }
  async sync(state,selected){
    this.state=state;this.selected=selected;const generation=(this.generation||0)+1;this.generation=generation;
    const ids=new Set(state.instances.map(i=>i.id));for(const [id,g]of this.groups)if(!ids.has(id)){this.assembly.remove(g);this.groups.delete(id);this.labels.get(id)?.remove();this.labels.delete(id);this.leaders.querySelector(`[data-part="${id}"]`)?.remove();}
    await Promise.all(state.instances.map(async i=>{
      if(this.groups.has(i.id))return;
      const part=partFor(state,i.id),asset=await this.load(part);if(generation!==this.generation)return;
      const g=new THREE.Group();g.userData.partId=i.id;g.add(asset.clone(true));g.traverse(o=>{if(o.isMesh){o.castShadow=true;o.receiveShadow=true;}});this.groups.set(i.id,g);this.assembly.add(g);
      const label=document.createElement('button');label.className='part-label';label.textContent=part.short;label.onclick=()=>this.callbacks.onSelect(i.id);label.setAttribute('aria-label',`Select ${part.name} in model`);this.host.append(label);this.labels.set(i.id,label);const line=document.createElementNS('http://www.w3.org/2000/svg','line');line.dataset.part=i.id;this.leaders.append(line);
    }));
    if(generation!==this.generation)return;this.updatePlacement();this.makeEnclosure();this.setSelected(selected);this.makeWires();
  }
  updatePlacement(){
    if(!this.state)return;
    this.state.instances.forEach((i,index)=>{const g=this.groups.get(i.id);if(!g)return;g.position.fromArray(i.position);g.position.y+=this.explode*(index*14);g.rotation.set(...radians(i.rotation));const p=partFor(this.state,i.id);g.scale.set(...i.dimensions.map((n,a)=>n/p.dimensions[a]));});
  }
  disposeGroup(g){for(const child of [...g.children]){child.traverse(o=>{o.geometry?.dispose();if(o.material){for(const m of Array.isArray(o.material)?o.material:[o.material])m.dispose();}});g.remove(child);}}
  makeEnclosure(){
    this.disposeGroup(this.enclosure);if(!this.state.enclosureVisible)return;
    const [w,h,d]=this.state.enclosure;
    const edges=new THREE.LineSegments(new THREE.EdgesGeometry(new THREE.BoxGeometry(w,h,d)),new THREE.LineDashedMaterial({color:0xa3a3a3,dashSize:2,gapSize:1.5,transparent:true,opacity:.5}));edges.computeLineDistances();edges.position.y=h/2;this.enclosure.add(edges);
    const tray=new THREE.Mesh(new RoundedBoxGeometry(w+3,2,d+3,4,1),new THREE.MeshStandardMaterial({color:'#d4d4d4',roughness:.7,transparent:true,opacity:.4,depthWrite:false}));tray.position.y=-1;tray.receiveShadow=true;this.enclosure.add(tray);
  }
  makeWires(){
    this.disposeGroup(this.wires);if(!this.showWires||!this.state)return;
    this.assembly.updateMatrixWorld(true);
    for(const c of activeConnections(this.state)){
      const a=endpoint(this.state,c.from),b=endpoint(this.state,c.to);if(!a||!b)continue;
      const ga=this.groups.get(a.part),gb=this.groups.get(b.part);if(!ga||!gb)continue;
      const anchor=(e,g)=>{const p=partFor(this.state,e.part);return new THREE.Vector3(...e.anchor.map((v,i)=>v*p.dimensions[i]/2)).applyMatrix4(g.matrixWorld);};
      const from=anchor(a,ga),to=anchor(b,gb),mid=from.clone().lerp(to,.5);mid.y+=8;
      // Round, smooth cable geometry is illustrative: length and gauge remain user records.
      const curve=new THREE.CatmullRomCurve3([from,mid,to]);
      const cable=new THREE.Mesh(new THREE.TubeGeometry(curve,64,/coax/i.test(c.type)?.5:.32,10,false),new THREE.MeshStandardMaterial({color:c.color,roughness:.55,transparent:c.status!=='Bench checked',opacity:c.status==='Bench checked'?1:.72}));
      cable.userData.connectionId=c.id;cable.castShadow=true;this.wires.add(cable);
    }
  }
  setSelected(id){this.selected=id;this.transform.detach();const g=this.groups.get(id);const locked=id==='xiao'&&this.state?.lockCore&&this.groups.has('expansion');if(g&&this.mode!=='inspect'&&!this.explode&&!locked){this.transform.attach(g);this.transform.setMode(this.mode);}this.labels.forEach((l,k)=>l.classList.toggle('selected',k===id));}
  setMode(mode){this.mode=mode;this.setSelected(this.selected);}
  setExplode(value){this.explode=value;this.updatePlacement();this.makeWires();this.setSelected(this.selected);}
  setView(view){this.orbit.target.set(0,12,0);this.camera.up.set(0,1,0);if(view==='top'){this.camera.position.set(0,300,.01);this.camera.up.set(0,0,-1);}else if(view==='front')this.camera.position.set(0,30,-300);else this.camera.position.set(150,190,200);this.camera.zoom=1.25;this.camera.updateProjectionMatrix();this.orbit.update();}
  frame(){
    requestAnimationFrame(()=>this.frame());this.orbit.update();const selected=this.groups.get(this.selected);this.selection.visible=!!selected;if(selected)this.selection.box.setFromObject(selected);
    const placed=[];
    const offsets={expansion:[-90,-10],xiao:[80,-25],battery:[85,30],thermal:[-75,-5],strip:[35,-20]};
    this.labels.forEach((label,id)=>{const g=this.groups.get(id);if(!g)return;const p=g.position.clone();const inst=this.state.instances.find(i=>i.id===id);p.y+=(inst?.dimensions[1]||10)/2+3;p.project(this.camera);const px=(p.x*.5+.5)*this.host.clientWidth,py=(-p.y*.5+.5)*this.host.clientHeight;const offset=offsets[id]||[65,-15];const w=label.offsetWidth||90;let x=Math.max(w/2+8,Math.min(this.host.clientWidth-w/2-8,px+offset[0])),y=Math.max(65,Math.min(this.host.clientHeight-95,py+offset[1]));
      for(let tries=0;tries<8&&placed.some(r=>Math.abs(r.x-x)<(r.w+w)/2+5&&Math.abs(r.y-y)<24);tries++)y+=25;
      placed.push({x,y,w});label.style.left=`${x}px`;label.style.top=`${y}px`;label.hidden=!this.showLabels||p.z>1||px<0||px>this.host.clientWidth||py<0||py>this.host.clientHeight;
      const line=this.leaders.querySelector(`[data-part="${id}"]`);if(line){line.setAttribute('x1',px);line.setAttribute('y1',py);line.setAttribute('x2',x);line.setAttribute('y2',y-9);line.style.display=label.hidden?'none':'';}
    });
    this.renderer.render(this.scene,this.camera);
  }
  async exportGLB(){
    const group=new THREE.Group();for(const i of this.state.instances){const original=this.groups.get(i.id);if(!original)continue;const copy=original.clone(true);copy.position.fromArray(i.position);copy.name=i.id;group.add(copy);}
    return new Promise((resolve,reject)=>new GLTFExporter().parse(group,resolve,reject,{binary:true}));
  }
}
