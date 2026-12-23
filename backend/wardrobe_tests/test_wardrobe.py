import tempfile
import unittest
from pathlib import Path
from zira_wardrobe import WardrobeStudio

class FakeProvider:
    def generate(self, prompt, *, size="1024x1024"):
        return {"status": "mock_generated", "image_ref": "mock://image", "size": size, "prompt_length": len(prompt)}

class WardrobeTests(unittest.TestCase):
    def test_identity_lock_in_prompt(self):
        with tempfile.TemporaryDirectory() as d:
            studio = WardrobeStudio(Path(d) / "wardrobe.json")
            prompt = studio.build_zira_prompt("ship command deck")
            self.assertIn("Preserve Zira's approved identity exactly", prompt)
            self.assertIn("high tousled bun", prompt)

    def test_preferences_persist(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "wardrobe.json"
            studio = WardrobeStudio(path)
            studio.set_preferences(colours=["blue", "black"], styles=["glamorous"])
            reloaded = WardrobeStudio(path)
            self.assertEqual(reloaded.profile.preferred_colours, ["blue", "black"])
            self.assertEqual(reloaded.profile.preferred_styles, ["glamorous"])

    def test_generation_delegates_and_saves_gallery(self):
        with tempfile.TemporaryDirectory() as d:
            studio = WardrobeStudio(Path(d) / "wardrobe.json")
            result = studio.generate_image(FakeProvider(), "Zira in a moonlit observation room", "glamour")
            self.assertEqual(result["provider_result"]["status"], "mock_generated")
            self.assertEqual(len(studio.list_gallery()), 1)

    def test_custom_outfit(self):
        with tempfile.TemporaryDirectory() as d:
            studio = WardrobeStudio(Path(d) / "wardrobe.json")
            outfit = studio.add_outfit("Gold Circuit", "custom", "Gold and blue holographic formalwear")
            self.assertIn(outfit.id, studio.outfits)

if __name__ == "__main__":
    unittest.main()
