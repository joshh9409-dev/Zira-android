# Zira 3D Object Intelligence v1.0

A first geometry-inspection module for Zira. It can inspect local **GLB, GLTF, OBJ and STL** files and return a structured report containing mesh/component counts, dimensions in the model's own units, triangle counts, watertightness and basic mesh observations.

## What this version does
- Reads a user-selected local model file.
- Lists mesh components and basic geometry statistics.
- Flags non-watertight meshes and single-mesh models.
- Produces JSON suitable for a future Zira UI or AI analysis stage.
- Does not execute scripts embedded in a model and does not use network access.

## What it does not do
It does not prove that a design is mechanically sound, detect every clash, infer material properties, establish manufacturing tolerances, or certify a design as safe. It does not reliably identify the real-world purpose of each component. Those tasks need additional CAD constraints, engineering rules and human review.

## Install
```bash
python -m pip install trimesh
```

## Run
```bash
python -m zira_3d.cli path/to/model.glb --output report.json
```

Supported formats: `.glb`, `.gltf`, `.obj`, `.stl`. Maximum file size: 100 MB.

## Tests
```bash
python -m unittest discover -s tests -v
```

## Integration path
1. Add this package to Zira Core's Python environment.
2. Expose `analyze_model()` through an authenticated upload endpoint with strict file-size and type validation.
3. Show the report in Zira's project workspace.
4. Pass the report and the user's design brief to the configured AI provider for a clearly-labelled design review.
5. Keep geometry observations separate from AI hypotheses and engineering conclusions.

Do not expose an unauthenticated upload endpoint. Keep model files in a controlled storage directory, generate server-side random filenames, and apply retention/deletion controls.
