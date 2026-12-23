from __future__ import annotations

from pathlib import Path
from typing import Any
import math

SUPPORTED = {".glb", ".gltf", ".obj", ".stl"}
MAX_FILE_BYTES = 100 * 1024 * 1024


class AnalysisError(ValueError):
    """Raised when a model cannot be safely or reliably inspected."""


def _finite_vec(values):
    out = [float(v) for v in values]
    if not all(math.isfinite(v) for v in out):
        raise AnalysisError("Model contains non-finite coordinates.")
    return out


def analyze_model(file_path: str | Path) -> dict[str, Any]:
    """
    Inspect a local 3D model without executing embedded scripts or contacting a network.
    Requires the optional 'trimesh' package. Results are geometric observations,
    not proof that a design is mechanically safe or manufacturable.
    """
    path = Path(file_path)
    if not path.is_file():
        raise AnalysisError("Model file was not found.")
    if path.suffix.lower() not in SUPPORTED:
        raise AnalysisError(f"Unsupported format. Use: {', '.join(sorted(SUPPORTED))}.")
    size = path.stat().st_size
    if size <= 0 or size > MAX_FILE_BYTES:
        raise AnalysisError("File is empty or exceeds the 100 MB inspection limit.")

    try:
        import trimesh
    except ImportError as exc:
        raise AnalysisError("Install the optional dependency with: pip install trimesh") from exc

    try:
        loaded = trimesh.load(str(path), force="scene", process=True)
    except Exception as exc:
        raise AnalysisError(f"Could not parse model: {type(exc).__name__}") from exc

    if isinstance(loaded, trimesh.Trimesh):
        scene = trimesh.Scene(loaded)
    elif isinstance(loaded, trimesh.Scene):
        scene = loaded
    else:
        raise AnalysisError("The file did not contain a supported mesh or scene.")

    components = []
    total_vertices = 0
    total_faces = 0
    all_bounds = []
    warnings = []

    # Scene geometry is inspected as meshes only. No file-provided code is executed.
    for index, (name, geom) in enumerate(scene.geometry.items()):
        if not isinstance(geom, trimesh.Trimesh):
            warnings.append(f"Geometry '{name}' is not a triangle mesh and was skipped.")
            continue
        vertices = len(geom.vertices)
        faces = len(geom.faces)
        total_vertices += vertices
        total_faces += faces
        bounds = _finite_vec(geom.bounds.reshape(-1).tolist()) if vertices else [0.0] * 6
        if vertices:
            all_bounds.append(geom.bounds)
        extents = (geom.extents.tolist() if vertices else [0, 0, 0])
        components.append({
            "name": str(name),
            "vertices": vertices,
            "triangles": faces,
            "bounds_min": bounds[:3],
            "bounds_max": bounds[3:],
            "dimensions_model_units": _finite_vec(extents),
            "watertight": bool(geom.is_watertight),
            "winding_consistent": bool(geom.is_winding_consistent),
            "volume_model_units_cubed": (
                float(geom.volume) if geom.is_watertight and math.isfinite(float(geom.volume)) else None
            ),
        })

    if not components:
        raise AnalysisError("No usable triangle meshes were found.")

    if all_bounds:
        overall_min = [float(min(b[0, i] for b in all_bounds)) for i in range(3)]
        overall_max = [float(max(b[1, i] for b in all_bounds)) for i in range(3)]
        overall_dimensions = [overall_max[i] - overall_min[i] for i in range(3)]
    else:
        overall_min = overall_max = overall_dimensions = [0.0, 0.0, 0.0]

    non_watertight = [c["name"] for c in components if not c["watertight"]]
    if non_watertight:
        warnings.append(
            "Some meshes are not watertight. This can be normal for surface models, "
            "but may need repair before solid-based manufacturing workflows."
        )
    if len(components) == 1:
        warnings.append("Only one mesh component was detected; separate parts may be merged.")

    return {
        "schema_version": "1.0",
        "file": path.name,
        "format": path.suffix.lower().lstrip("."),
        "file_size_bytes": size,
        "component_count": len(components),
        "totals": {"vertices": total_vertices, "triangles": total_faces},
        "overall": {
            "bounds_min": overall_min,
            "bounds_max": overall_max,
            "dimensions_model_units": overall_dimensions,
        },
        "components": components,
        "observations": warnings,
        "limitations": [
            "Units are taken from the model; they are not inferred or converted.",
            "Geometry checks do not establish strength, fit, tolerances, material suitability, or safety.",
            "Automatic component names may be generic and do not identify real-world function.",
            "A human engineering review and physical testing are required before manufacture or use.",
        ],
    }
