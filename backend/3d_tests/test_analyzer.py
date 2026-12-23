import tempfile
import unittest
from pathlib import Path
import trimesh
from zira_3d import analyze_model, AnalysisError

class AnalyzerTests(unittest.TestCase):
    def test_box_reports_geometry(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "box.stl"
            trimesh.creation.box(extents=[2, 3, 4]).export(p)
            report = analyze_model(p)
            self.assertEqual(report["component_count"], 1)
            self.assertGreater(report["totals"]["triangles"], 0)
            self.assertEqual(report["overall"]["dimensions_model_units"], [2.0, 3.0, 4.0])
            self.assertTrue(report["components"][0]["watertight"])

    def test_rejects_unsupported_extension(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "model.exe"
            p.write_bytes(b"not a model")
            with self.assertRaises(AnalysisError):
                analyze_model(p)

    def test_missing_file(self):
        with self.assertRaises(AnalysisError):
            analyze_model("/no/such/model.glb")

if __name__ == "__main__":
    unittest.main()
