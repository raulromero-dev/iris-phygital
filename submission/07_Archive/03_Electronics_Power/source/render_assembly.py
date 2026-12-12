"""Rebuild the saved Haldzemo internal assembly and render stills or animations.

Run in Blender (not system Python):
  blender --background --python source/render_assembly.py -- --mode stills
  blender --background --python source/render_assembly.py -- --mode videos

The GLB is the actual Studio export. Its coordinates are millimetres despite
glTF's usual metre convention, so a single parent scale converts them to metres.
No component is resized or repositioned in the assembled view. The exploded
view adds explicitly illustrative vertical offsets and is not an assembly order.
"""

import argparse
import json
import math
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
OUT = HERE.parent
parser = argparse.ArgumentParser()
parser.add_argument('--mode', choices=['preview', 'stills', 'videos', 'all'], default='all')
parser.add_argument('--width', type=int, default=1920)
parser.add_argument('--fps', type=int, default=24)
parser.add_argument('--seconds', type=float, default=8)
args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.context.preferences.filepaths.save_version = 0
bpy.ops.import_scene.gltf(filepath=str(HERE / 'haldzemo-internals.glb'))
scene = bpy.context.scene
root = next(o for o in scene.objects if o.parent is None)
root.name = 'Haldzemo assembly — mm to m'
root.scale = (0.001,) * 3
parts = list(root.children)
assert len(parts) == 15, f'Expected 11 components and 4 support concepts; found {len(parts)}'
original = {p.name: p.location.copy() for p in parts}
state = json.loads((HERE / 'haldzemo-project.json').read_text())
names = {p['id']: p.get('name', p['id']) for p in state.get('custom', [])}
for p in parts:
    p['studio_id'] = p.name
    p['description'] = names.get(p.name, p.name)

scene.unit_settings.system = 'METRIC'
scene.unit_settings.length_unit = 'MILLIMETERS'
scene.render.engine = 'CYCLES'
scene.cycles.samples = 24
scene.cycles.use_denoising = True
scene.cycles.device = 'CPU'
try:
    prefs = bpy.context.preferences.addons['cycles'].preferences
    prefs.compute_device_type = 'METAL'
    prefs.get_devices()
    gpu = False
    for device in prefs.devices:
        device.use = device.type == 'METAL'
        gpu = gpu or device.use
    if gpu:
        scene.cycles.device = 'GPU'
except (TypeError, RuntimeError):
    pass  # CPU rendering remains available on machines without Metal.
scene.render.resolution_x = args.width
scene.render.resolution_y = args.width * 9 // 16
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = 'PNG'
scene.render.image_settings.color_mode = 'RGB'
scene.render.film_transparent = False
scene.render.fps = args.fps
scene.view_settings.view_transform = 'AgX'
scene.world = bpy.data.worlds.new('Soft studio')
scene.world.use_nodes = True
scene.world.node_tree.nodes['Background'].inputs[0].default_value = (0.82, 0.86, 0.89, 1)
scene.world.node_tree.nodes['Background'].inputs[1].default_value = 0.30

# Metallic parts use their imported materials. Studio lights reveal the small
# side-entry sockets without adding fictitious plugs or changing the part meshes.
def area(name, xyz, power, size, color=(1, 1, 1)):
    data = bpy.data.lights.new(name, 'AREA')
    data.energy, data.shape, data.size, data.color = power, 'DISK', size, color
    obj = bpy.data.objects.new(name, data)
    scene.collection.objects.link(obj)
    obj.location = xyz
    obj.rotation_euler = (Vector((0, 0, 0.035)) - obj.location).to_track_quat('-Z', 'Y').to_euler()

area('Large soft key', (0.16, 0.12, 0.30), 3, 0.25)
area('Soft fill', (-0.18, -0.08, 0.18), 1.5, 0.22)
area('Edge separation', (0.04, -0.20, 0.24), 2.5, 0.18)
mat = bpy.data.materials.new('Warm white ground')
mat.use_nodes = True
mat.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (0.83, 0.85, 0.84, 1)
mat.node_tree.nodes['Principled BSDF'].inputs['Roughness'].default_value = 0.88
bpy.ops.mesh.primitive_plane_add(size=200, location=(0, 0, -0.001))
floor = bpy.context.object
floor.name = 'Studio ground — not part of assembly'
floor.data.materials.append(mat)
camera_data = bpy.data.cameras.new('Assembly camera')
camera = bpy.data.objects.new('Assembly camera', camera_data)
scene.collection.objects.link(camera)
scene.camera = camera
camera_data.type = 'ORTHO'
camera_data.clip_start = 0.001
camera_data.clip_end = 10

def points():
    bpy.context.view_layer.update()
    return [o.matrix_world @ Vector(c) for o in root.children_recursive if o.type == 'MESH' for c in o.bound_box]

def bounds():
    ps = points()
    return Vector([min(p[i] for p in ps) for i in range(3)]), Vector([max(p[i] for p in ps) for i in range(3)])

def pose(direction, target=None, scale=None):
    lo, hi = bounds()
    center = (lo + hi) / 2 if target is None else Vector(target)
    camera.location = center + Vector(direction).normalized() * 0.5
    camera.rotation_euler = (center - camera.location).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.view_layer.update()
    inv = camera.matrix_world.inverted()
    ps = [inv @ p for p in points()]
    # Center the projected geometry, since a world-axis bounding-box center can
    # leave asymmetric views tight against an edge even at the correct scale.
    mid_x = (max(p.x for p in ps) + min(p.x for p in ps)) / 2
    mid_y = (max(p.y for p in ps) + min(p.y for p in ps)) / 2
    if target is None:
        camera.location += camera.rotation_euler.to_matrix() @ Vector((mid_x, mid_y, 0))
    width = max(p.x for p in ps) - min(p.x for p in ps)
    height = max(p.y for p in ps) - min(p.y for p in ps)
    aspect = scene.render.resolution_x / scene.render.resolution_y
    camera_data.ortho_scale = scale or max(width, height * aspect) * 1.22

def explode(t):
    # Pair XIAO and carrier. Supports follow their motor shelf. These offsets are
    # a viewing aid only: they do not alter the saved assembly JSON or GLB.
    shifts = {'battery': 0, 'lcd-haldzemo-28': 0, 'expansion': 24, 'xiao': 24,
              'haptic-hub': 26, 'thermal': 65, 'grove-haptic-1': 65,
              'grove-haptic-2': 50, 'grove-haptic-3': 50, 'grove-haptic-4': 50}
    for obj in parts:
        shift = shifts.get(obj.name, 50 if 'support' in names.get(obj.name, '').lower() else 24)
        obj.location = original[obj.name] + Vector((0, 0, shift * t))
    bpy.context.view_layer.update()

lo, hi = bounds()
mm = (hi - lo) * 1000
assert abs(mm.x - 79) < 0.1 and abs(mm.y - 161) < 0.1 and abs(mm.z - 69) < 0.1, list(mm)
(OUT / 'source' / 'render-verification.json').write_text(json.dumps({
    'studio_part_count': len(parts), 'physical_components': 11, 'concept_supports': 4,
    'rendered_envelope_width_length_height_mm': [round(v, 3) for v in mm],
    'components_without_supports_width_length_height_mm': [78, 161, 69],
    'blender_version': bpy.app.version_string, 'source_glb_units': 'millimetres',
    'blender_units': 'metres', 'cables': 'not included in Studio GLB export; see connections.csv',
    'exploded_offsets': 'illustrative only',
}, indent=2) + '\n')
pose((1.2, 1.7, 1.35))
scene['assembly_note'] = 'Exact saved placements; 11 components + 4 conceptual ledges. No enclosure or cable geometry. See README.'
bpy.ops.wm.save_as_mainfile(filepath=str(HERE / 'haldzemo-render.blend'), compress=True)

def still(name, direction, separated=0, underside=False):
    explode(separated)
    floor.hide_render = underside
    pose(direction)
    path = OUT / 'renders' / (name + '.png')
    path.parent.mkdir(exist_ok=True)
    scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)
    print('SAVED_STILL', path, flush=True)

if args.mode == 'preview':
    scene.render.resolution_percentage = 50
    scene.cycles.samples = 8
    still('preview', (1.2, 1.7, 1.35))

if args.mode in ('stills', 'all'):
    scene.cycles.samples = 40
    still('01_internal_overview', (1.2, 1.7, 1.35))
    still('02_top_layout', (0, 0.001, 1))
    still('03_front_ports', (0.6, 2, 0.5))
    still('04_left_hub_and_battery', (-1.4, -1.6, 1.2))
    still('05_screen_underside', (0.6, 1.3, -1.5), underside=True)
    still('06_exploded_layers', (1.2, 1.7, 1.35), separated=1)
    explode(0)
    floor.hide_render = False

def video(kind):
    # Workbench provides stable technical shading for motion, avoiding Monte
    # Carlo denoiser flicker on the very small PCB parts. Meshes stay identical.
    scene.render.engine = 'BLENDER_WORKBENCH'
    shading = scene.display.shading
    shading.light = 'STUDIO'
    shading.studiolight_rotate_z = 0.5
    shading.color_type = 'MATERIAL'
    shading.show_shadows = True
    shading.show_cavity = True
    shading.cavity_type = 'BOTH'
    shading.curvature_ridge_factor = 1.3
    shading.curvature_valley_factor = 1.0
    shading.show_specular_highlight = True
    shading.background_type = 'WORLD'
    scene.world.color = (0.90, 0.92, 0.91)
    scene.display.render_aa = '16'
    floor.hide_render = True
    # glTF's node materials also receive viewport colors for Workbench shading.
    for m in bpy.data.materials:
        if m.use_nodes:
            bsdf = next((n for n in m.node_tree.nodes if n.type == 'BSDF_PRINCIPLED'), None)
            if bsdf:
                color = list(bsdf.inputs['Base Color'].default_value)
                m.diffuse_color = tuple(color)
    frames = round(args.seconds * args.fps)
    if kind == 'orbit':
        explode(0)
        target = (0, 0, 0.035)
        scale = 0.30
    else:
        explode(1)
        lo, hi = bounds()
        target = (lo + hi) / 2
        pose((1.2, 1.7, 1.35), target)
        scale = camera_data.ortho_scale * 1.02
    with tempfile.TemporaryDirectory(prefix='iris-assembly-') as tmp:
        for frame in range(frames):
            t = frame / (frames - 1)
            if kind == 'orbit':
                theta = math.atan2(1.7, 1.2) + 2 * math.pi * t
                pose((math.cos(theta), math.sin(theta), 0.8), target, scale)
            else:
                # Pause assembled, separate smoothly, pause, then reassemble.
                if t < .12: amount = 0
                elif t < .45: amount = (1 - math.cos(math.pi * (t - .12) / .33)) / 2
                elif t < .62: amount = 1
                elif t < .94: amount = (1 + math.cos(math.pi * (t - .62) / .32)) / 2
                else: amount = 0
                explode(amount)
                pose((1.2, 1.7, 1.35), target, scale)
            scene.render.filepath = str(Path(tmp) / f'{frame:05d}.png')
            bpy.ops.render.render(write_still=True)
            if frame % 24 == 0: print('VIDEO_PROGRESS', kind, frame, frames, flush=True)
        target_file = OUT / 'videos' / ('01_assembly_orbit.mp4' if kind == 'orbit' else '02_exploded_layers.mp4')
        target_file.parent.mkdir(exist_ok=True)
        ffmpeg = shutil.which('ffmpeg') or '/opt/homebrew/bin/ffmpeg'
        subprocess.run([ffmpeg, '-v', 'error', '-y', '-framerate', str(args.fps), '-i', str(Path(tmp) / '%05d.png'),
                        '-c:v', 'libx264', '-preset', 'medium', '-crf', '18', '-pix_fmt', 'yuv420p',
                        '-movflags', '+faststart', '-an', str(target_file)], check=True)
        print('SAVED_VIDEO', target_file, flush=True)
    explode(0)

if args.mode in ('videos', 'all'):
    video('orbit')
    video('explode')
