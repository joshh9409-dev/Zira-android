import tempfile
import unittest
from pathlib import Path
from zira_wardrobe import WardrobeStudio
from zira_wardrobe.integration import ZiraStyleCoordinator, DemoPersonality, DemoMemory

class IntegrationTests(unittest.TestCase):
    def test_personality_and_memory_context(self):
        with tempfile.TemporaryDirectory() as d:
            studio = WardrobeStudio(Path(d) / "wardrobe.json")
            c = ZiraStyleCoordinator(studio, DemoPersonality("inventor", "focused"), DemoMemory())
            result = c.choose_zira_outfit()
            self.assertEqual(result["context"]["active_mode"], "inventor")
            self.assertEqual(result["context"]["occasion"], "inventor design session")
            self.assertEqual(studio.profile.preferred_styles, ["glamorous", "sleek"])

    def test_prompt_preserves_identity(self):
        with tempfile.TemporaryDirectory() as d:
            studio = WardrobeStudio(Path(d) / "wardrobe.json")
            c = ZiraStyleCoordinator(studio, DemoPersonality(), DemoMemory())
            result = c.build_self_image_prompt("beside a holographic product model")
            self.assertIn("Preserve Zira's approved identity exactly", result["prompt"])
            self.assertIn(result["outfit"]["description"], result["prompt"])

if __name__ == "__main__":
    unittest.main()
