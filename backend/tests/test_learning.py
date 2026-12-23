import tempfile, unittest
from pathlib import Path
from zira.learning import LearningMemory
from zira.product_studio import ProductBrief, ProductStudio

class Fake:
    def __init__(self, response): self.response=response; self.prompts=[]
    async def complete(self, system, prompt):
        self.prompts.append(prompt)
        return self.response

class LearningTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.mem=LearningMemory(str(Path(self.tmp.name)/"learn.sqlite3"))
    def tearDown(self): self.tmp.cleanup()

    def test_persistence_relevance_and_summary(self):
        self.mem.record("Avoid brittle plastic clips in outdoor hose products",
            category="engineering", tags=["hose","plastic"], outcome="Prototype cracked", rating=2)
        self.mem.record("Interview installers before selecting packaging",
            category="market", tags=["customer","installer"], rating=4)
        found=self.mem.retrieve("garden hose plastic clip", limit=5)
        self.assertEqual(found[0]["category"], "engineering")
        self.assertEqual(self.mem.summary()["total_lessons"], 2)
        self.assertEqual(self.mem.summary()["average_rating"], 3.0)

    def test_rating_validation(self):
        with self.assertRaises(ValueError):
            self.mem.record("bad rating", rating=6)

    def test_studio_injects_relevant_lessons(self):
        self.mem.record("Outdoor hose clips need UV resistant material",
            category="engineering", tags=["hose","outdoor"])
        a,b,c,d=[Fake(x) for x in ["concept","challenge","commercial","decision"]]
        import asyncio
        asyncio.run(ProductStudio(a,b,c,d,memory=self.mem).develop(
            ProductBrief("Garden hose clip", "Secure hose outdoors")))
        self.assertIn("UV resistant", a.prompts[0])

if __name__ == "__main__": unittest.main()
