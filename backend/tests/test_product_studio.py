import asyncio, unittest
from zira.product_studio import ProductBrief, ProductStudio

class Fake:
    def __init__(self, text): self.text=text; self.calls=0
    async def complete(self, system, prompt):
        self.calls += 1
        assert system and prompt
        return self.text

class ProductStudioTests(unittest.IsolatedAsyncioTestCase):
    async def test_three_reviews_and_synthesis(self):
        inventor, challenger, commercial, zira = [Fake(x) for x in
            ["concept", "challenge", "commercial", "decision"]]
        studio = ProductStudio(inventor, challenger, commercial, zira)
        result = await studio.develop(ProductBrief("Hose cleaner", "Clean garden hoses"))
        self.assertEqual(result.inventor_concept, "concept")
        self.assertEqual(result.independent_challenge, "challenge")
        self.assertEqual(result.commercial_assessment, "commercial")
        self.assertEqual(result.zira_decision_brief, "decision")
        self.assertTrue(all(x.calls == 1 for x in [inventor, challenger, commercial, zira]))
        self.assertIn("not yet performed", result.evidence_status)

    async def test_brief_constraints_reach_models(self):
        f = Fake("ok")
        result = await ProductStudio(f,f,f,f).develop(
            ProductBrief("Clip", "Hold cable", constraints="No metal", budget_gbp=50))
        self.assertEqual(result.brief["constraints"], "No metal")
        self.assertEqual(f.calls, 4)

if __name__ == "__main__": unittest.main()
