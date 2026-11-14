"""Rebuild the editable Blender library and browser GLBs. Dimensions are millimetres.
Models are planning proxies, not manufacturer CAD. Each part's provenance lives
in src/catalog.js. Browser coordinates are X right, Y up, -Z forward.
"""
import bpy, math, json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
bpy.ops.object.select_all(action='SELECT'); bpy.ops.object.delete(use_global=False)
materials={}
def mat(name, color, metal=0, rough=.45):
    m=bpy.data.materials.new(name); m.diffuse_color=(*color,1); m.use_nodes=True
    n=m.node_tree.nodes.get('Principled BSDF'); n.inputs['Base Color'].default_value=(*color,1); n.inputs['Metallic'].default_value=metal; n.inputs['Roughness'].default_value=rough
    materials[name]=m; return m
mat('PCB jade',(.025,.23,.17)); mat('PCB charcoal',(.035,.045,.045)); mat('Gold',(.65,.43,.12),.75,.26); mat('Tin',(.52,.58,.59),.8,.25)
mat('Black',(.018,.025,.03)); mat('Ceramic',(.77,.75,.64)); mat('Screen',(.012,.052,.06),.35,.18); mat('Screen ink',(.32,.85,.75))
mat('Foil',(.64,.68,.70),.7,.36); mat('Kapton',(.77,.51,.06),.25,.35); mat('Wire red',(.55,.025,.025)); mat('Purple',(.23,.15,.42)); mat('Blue',(.06,.23,.39))
root=None
# Convert browser coordinates into Blender's Z-up convention. glTF reverses this.
def loc(p): return (p[0],-p[2],p[1])
def box(name, dims, p, material, bevel=.3):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc(p)); o=bpy.context.object; o.name=name; o.dimensions=(dims[0],dims[2],dims[1]); bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    if bevel:
        mod=o.modifiers.new('Soft manufactured edges','BEVEL'); mod.width=bevel; mod.segments=3
        bpy.context.view_layer.objects.active=o; bpy.ops.object.modifier_apply(modifier=mod.name)
    o.data.materials.append(materials[material]); o.parent=root; return o
def cylinder(name,r,h,p,material,axis='y'):
    bpy.ops.mesh.primitive_cylinder_add(vertices=40,radius=r,depth=h,location=loc(p)); o=bpy.context.object; o.name=name
    if axis=='z': o.rotation_euler[0]=math.pi/2
    if axis=='x': o.rotation_euler[1]=math.pi/2
    o.data.materials.append(materials[material]); o.parent=root
    for poly in o.data.polygons: poly.use_smooth=True
    return o
def text(label,p,size=1.8,material='Ceramic'):
    bpy.ops.object.text_add(location=loc(p)); o=bpy.context.object; o.name=label; o.data.body=label; o.data.size=size; o.data.align_x='CENTER'; o.data.align_y='CENTER'; o.data.extrude=.012; o.data.materials.append(materials[material]); o.parent=root
    bpy.ops.object.convert(target='MESH')
def pcb(w,d,y=-2,material='PCB jade'):
    box('Circuit board',(w,1.6,d),(0,y,0),material,.55)
    for x in [-w/2+2,w/2-2]:
        for z in [-d/2+2,d/2-2]:
            cylinder('Mounting pad',1.25,.08,(x,y+.85,z),'Gold'); cylinder('Mounting hole',.65,.1,(x,y+.9,z),'Black')
def chips(xs,y=0):
    for x,z,w,d in xs:
        box('IC',(w,.9,d),(x,y,z),'Black',.12)
        for dx in [-w/2,w/2]: box('Solder',(.55,.45,d*.85),(x+dx,y-.1,z),'Tin',.06)
def build(id):
    if id=='expansion':
        # Layout follows the user's bench photograph: XIAO north, OLED centre,
        # two Grove sockets per side and battery connector south. Still a proxy.
        pcb(42,58,-4.2,'PCB charcoal')
        box('OLED frame',(16,2,27),(0,-1,7),'Black'); box('OLED glass',(12,.3,24),(0,.16,7),'Screen',.5)
        text('PHYGITAL',(0,.36,5),1.6,'Screen ink'); text('HEAT / WIFI',(0,.36,10),1,'Screen ink')
        for x in [-10,10]:
            box('XIAO socket',(2.7,7,21),(x,.4,-17),'Black',.2)
            for z in range(-25,-6,3): cylinder('Socket',.48,.15,(x,4,z),'Gold')
        for x,z in [(-17,0),(-17,14),(17,0),(17,14)]:
            box('Grove socket',(7,5,8),(x,-.8,z),'Ceramic',.4); box('Grove opening',(5,.2,5),(x,1.8,z),'Black',.1)
        box('Battery JST',(7,5,6),(-10,-.8,25),'Ceramic',.4)
        box('D1 button',(4,2,4),(-17,-1,-21),'Tin'); cylinder('Button',1.2,1.5,(-17,.8,-21),'Black')
        chips([(3,24,3,3),(12,24,3,3),(17,-20,3,6)],-2.7)
        text('XIAO EXPANSION',(0,-3.3,20),1.3)
    elif id=='xiao':
        pcb(21,17.8,-2.7)
        box('ESP32 shield',(13,2,11),(1,-.8,1),'Tin'); text('ESP32-S3',(1,.24,1),1.6,'Black')
        box('USB-C',(8.5,3.2,6),(-4,1.85,-5.5),'Tin',.7); box('USB-C opening',(6.4,1.5,.2),(-4,1.85,-8.55),'Black',.5)
        for x in [-9,9]:
            for z in [-7.5,-5,-2.5,0,2.5,5,7.5]: box('Castellated pad',(1.5,.15,1.4),(x,-1.84,z),'Gold',.1)
        cylinder('U.FL',1.15,1,(7,1,6.4),'Gold'); cylinder('U.FL core',.45,1.1,(7,1,6.4),'Ceramic')
    elif id=='thermal':
        pcb(22,24,-8.2,'PCB charcoal'); cylinder('Lens barrel',6.3,14,(-2,-.4,-2),'Black'); cylinder('Lens collar',7.1,1.3,(-2,-6.5,-2),'Tin')
        cylinder('Lens ring',5.7,.6,(-2,6.9,-2),'Tin'); cylinder('IR optical window',4.9,.65,(-2,7.25,-2),'Screen')
        box('I2C connector',(7,6,6),(5,-4.2,7.5),'Ceramic'); text('MLX90640',(0,-7.3,-10),1.3)
    elif id=='battery':
        box('Protected pouch',(55,5,73),(0,0,0),'Kapton',1.3); box('Aluminium pouch',(52,.12,64),(0,2.56,2),'Foil',1)
        box('Protection circuit',(49,.4,5),(0,2.15,-32),'PCB jade'); text('505573',(0,2.67,-3),4,'Black'); text('3.7 V   2500 mAh',(0,2.67,5),2.5,'Black'); text('+                     −',(0,2.67,-28),3,'Black')
    elif id=='rod':
        cylinder('Antenna housing',6,137,(0,0,-5),'Black','z'); cylinder('RP-SMA base',6.5,12,(0,0,68),'Black','z'); cylinder('RF thread',3.8,4,(0,0,73),'Gold','z')
        for z in [45,48,51]: cylinder('Moulded grip',6.3,1.2,(0,0,z),'Black','z')
    elif id=='strip':
        box('Flexible film',(45,.4,10),(0,0,0),'Kapton',.8)
        for x in range(-19,20,5): box('Copper trace',(2,.15,7),(x,.3,0),'Gold',.05)
        box('Feed trace',(40,.1,1),(0,.3,-3),'Gold',.05); text('2.4 GHz',(0,.4,0),1.6,'Black')
    elif id=='rf':
        pcb(35,35,-3.2,'PCB charcoal'); box('RF shield',(24,5,24),(0,.3,0),'Tin',.7); text('AD8317',(0,2.86,0),3,'Black')
        cylinder('RF input',2.6,5,(-14,0,0),'Gold','x'); cylinder('Vout connector',2.6,5,(14,0,0),'Gold','x')
    elif id=='motor':
        cylinder('Motor case',5,2.8,(0,0,0),'Tin'); cylinder('Adhesive pad',4.6,.18,(0,1.5,0),'Black')
    elif id in ['jst','grove','grove-tail','jumper']:
        box('JST-PH shell',(8,5,8),(0,0,0),'Ceramic',.5)
        for x in [-1,1]: box('Contact well',(1.3,2,2),(x,0,-3.1),'Black',.1)
    elif id=='headers':
        box('Header spacer',(101.6,2.6,2.54),(0,-1.5,0),'Black',.2)
        for i in range(40): box('Pin',(.64,11,.64),(-49.53+i*2.54,0,0),'Gold',.05)
    elif id=='driver':
        pcb(18,17,-1.2,'Purple'); chips([(0,0,5,5)],.5); text('DRV2605L',(0,-.3,5),1.3)
    elif id=='charger':
        pcb(30,25,-2.7,'Blue'); chips([(0,0,5,5),(8,-4,3,5)],-.8); box('USB',(8,4,6),(-8,0,-9),'Tin'); box('Battery jack',(7,5,5),(9,.1,9),'Ceramic'); text('BQ24074',(0,-1.8,7),1.6)

ids=['expansion','xiao','thermal','battery','rod','strip','rf','motor','jst','headers','driver','charger','grove','grove-tail','jumper']
ROOT.joinpath('public/models').mkdir(parents=True,exist_ok=True)
for index,id in enumerate(ids):
    bpy.ops.object.empty_add(); root=bpy.context.object; root.name=id; root['part_id']=id; root['units']='millimetres'; root['accuracy']='planning proxy; see catalog'
    build(id)
    bpy.ops.object.select_all(action='DESELECT'); root.select_set(True)
    for o in root.children_recursive: o.select_set(True)
    bpy.context.view_layer.objects.active=root
    bpy.ops.export_scene.gltf(filepath=str(ROOT/'public/models'/f'{id}.glb'),export_format='GLB',use_selection=True,export_yup=True,export_extras=True)
    root.location=(index%4*120,index//4*190,0)
bpy.context.scene.unit_settings.system='METRIC'; bpy.context.scene.unit_settings.scale_length=.001
bpy.ops.wm.save_as_mainfile(filepath=str(ROOT/'blender/parts-library.blend'))
print(f'Saved editable library and {len(ids)} GLB proxies.')
