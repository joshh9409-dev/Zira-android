"""Zira hologram material setup for Blender 4.2+.

Run from Blender's Scripting workspace after downloading a rigged CC0 female GLB.
Edit INPUT_GLB below, then Run Script. The imported armature and animation data
are retained; mesh materials are replaced with a blue hologram finish.
"""
import bpy, os

# EDIT THIS to the path of the downloaded rigged GLB file.
INPUT_GLB = r"C:\\Users\\YourName\\Downloads\\woman-base-character-rigged.glb"
OUTPUT_BLEND = os.path.join(os.path.dirname(INPUT_GLB), "Zira_Hologram_Working.blend")
OUTPUT_GLB = os.path.join(os.path.dirname(INPUT_GLB), "Zira_Hologram_Working.glb")

# Import the rigged source without changing its armature or animation tracks.
bpy.ops.import_scene.gltf(filepath=INPUT_GLB)

# Holographic base material. Principled BSDF is used for broad GLB compatibility.
mat = bpy.data.materials.new("Zira | Electric Blue Hologram")
mat.diffuse_color = (0.015, 0.22, 0.85, 0.82)
mat.use_nodes = True
if hasattr(mat, 'blend_method'):
    mat.blend_method = 'BLEND'
elif hasattr(mat, 'surface_render_method'):
    mat.surface_render_method = 'DITHERED'
nodes = mat.node_tree.nodes
links = mat.node_tree.links
nodes.clear()
out = nodes.new("ShaderNodeOutputMaterial")
out.location = (520, 40)
bs = nodes.new("ShaderNodeBsdfPrincipled")
bs.location = (240, 40)
bs.inputs['Base Color'].default_value = (0.008, 0.09, 0.42, 1.0)
bs.inputs['Metallic'].default_value = 0.62
bs.inputs['Roughness'].default_value = 0.24
if 'Emission Color' in bs.inputs:
    bs.inputs['Emission Color'].default_value = (0.015, 0.32, 1.0, 1.0)
    bs.inputs['Emission Strength'].default_value = 1.7
elif 'Emission' in bs.inputs:
    bs.inputs['Emission'].default_value = (0.015, 0.32, 1.0, 1.0)
links.new(bs.outputs['BSDF'], out.inputs['Surface'])

# Cyan edge material for optional duplicated wireframe accents.
edge = bpy.data.materials.new("Zira | Cyan Circuit Lines")
edge.diffuse_color = (0.02, 0.65, 1.0, 1.0)
edge.use_nodes = True
en = edge.node_tree.nodes.get('Principled BSDF')
if en:
    en.inputs['Base Color'].default_value = (0.01, 0.25, 0.8, 1)
    en.inputs['Metallic'].default_value = 0.35
    en.inputs['Roughness'].default_value = 0.28
    if 'Emission Color' in en.inputs:
        en.inputs['Emission Color'].default_value = (0.02, 0.55, 1.0, 1)
        en.inputs['Emission Strength'].default_value = 3.0

mesh_objects = [o for o in bpy.context.scene.objects if o.type == 'MESH']
for obj in mesh_objects:
    obj.data.materials.clear()
    obj.data.materials.append(mat)
    obj['zira_hologram_material'] = True

# World and render setup for a dark sci-fi preview.
world = bpy.context.scene.world
if world:
    world.use_nodes = True
    bg = world.node_tree.nodes.get('Background')
    if bg:
        bg.inputs['Color'].default_value = (0.003, 0.008, 0.025, 1)
        bg.inputs['Strength'].default_value = 0.25

scene = bpy.context.scene
try:
    scene.render.engine = 'BLENDER_EEVEE_NEXT'
except Exception:
    pass
scene.render.resolution_x = 1080
scene.render.resolution_y = 1350
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = 'PNG'

# Save editable project and export a GLB for Android/Unity integration.
bpy.ops.wm.save_as_mainfile(filepath=OUTPUT_BLEND)
bpy.ops.export_scene.gltf(filepath=OUTPUT_GLB, export_format='GLB', export_animations=True, export_skins=True, export_morph=True)
print("Zira hologram setup complete:", OUTPUT_BLEND, OUTPUT_GLB)
