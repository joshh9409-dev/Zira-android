import unittest
from zira_personality import ZiraPersonality

class PersonalityTests(unittest.TestCase):
    def test_auto_routes_inventor(self):
        z = ZiraPersonality("auto")
        self.assertEqual(z.route_style("Help improve this prototype design"), "inventor")
    def test_auto_routes_professional(self):
        z = ZiraPersonality("auto")
        self.assertEqual(z.route_style("Review this contract and budget"), "professional")
    def test_auto_routes_briefing(self):
        z = ZiraPersonality("auto")
        self.assertEqual(z.route_style("Give me a quick update"), "briefing")
    def test_manual_override(self):
        z = ZiraPersonality("professional")
        self.assertEqual(z.route_style("Let's invent a new product"), "professional")
    def test_auto_default_companion(self):
        z = ZiraPersonality("auto")
        self.assertEqual(z.route_style("Hello Zira"), "companion")
    def test_emotion_and_presentation(self):
        z = ZiraPersonality("auto")
        result = z.prepare_turn("Thanks, that's brilliant!")
        self.assertEqual(result["presentation"]["emotion"], "happy")
        self.assertIn("system_prompt", result)
    def test_identity_constant(self):
        z = ZiraPersonality("auto")
        a = z.prepare_turn("Review this contract")["system_prompt"]
        b = z.prepare_turn("Improve this product design")["system_prompt"]
        self.assertIn("You are Zira", a)
        self.assertIn("You are Zira", b)
    def test_bad_style_rejected(self):
        with self.assertRaises(ValueError): ZiraPersonality("random")

if __name__ == "__main__": unittest.main()
