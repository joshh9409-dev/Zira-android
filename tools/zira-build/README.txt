ZIRA 3D BUILD KIT - STARTER, NOT THE FINISHED CHARACTER

Goal
Build a reusable, rigged 3D character based on the Zira reference video, then
apply the electric-blue hologram look. This kit contains a Blender setup script.
It does not pretend to be the finished custom Zira model yet.

FREE BASE MODEL ROUTE
1. Open this page:
   https://grab3d.com/models/characters/woman-base-character/
2. Choose Version: Rigged (Walk / Run).
3. Choose Format: GLB.
4. Download the free rigged GLB. The page identifies the model as CC0 1.0,
   with no attribution required. Check the page's current options before use.
5. On a computer with Blender 4.2 or newer, open Blender.
6. Go to the Scripting workspace and open zira_hologram_setup.py.
7. Edit INPUT_GLB near the top so it points to the downloaded GLB.
8. Run the script. It creates Zira_Hologram_Working.blend and
   Zira_Hologram_Working.glb beside the downloaded model.

IMPORTANT LIMITATIONS
- This is a first-pass hologram material conversion, not a completed likeness.
- The free base model has its own face, hair and outfit. We still need to sculpt
  the face/body closer to the reference, create the long blue ponytail and build
  the fitted sci-fi suit panels and illuminated seams.
- The source page describes a rigged version with walk/run animations. Facial
  expression controls and lip-sync must be checked separately before promising
  those features in Zira.
- The script preserves imported rig/animation data but does not invent new
  gestures, facial blendshapes or a custom Zira identity.

ALTERNATIVE
MPFB is a free Blender character generator with parametric body editing and
automatic rigging. It requires Blender 4.2+ and separate asset packs:
https://extensions.blender.org/add-ons/mpfb/
https://www.makehumancommunity.org/mpfb/downloads.html
