import tempfile, unittest
from pathlib import Path
from zira.portfolio import ProductPortfolio
from zira.product_studio import ProductBrief, ProductReview

class PortfolioTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.portfolio = ProductPortfolio(str(Path(self.tmp.name)/"zira.sqlite3"))
    def tearDown(self): self.tmp.cleanup()

    def test_persists_ideas_and_filters_status(self):
        p = self.portfolio.add(ProductBrief("Cable film", "Hide TV cable"))
        self.assertEqual(self.portfolio.get(p["id"])["status"], "idea")
        self.assertEqual(len(self.portfolio.list("idea")), 1)

    def test_decision_requires_review(self):
        p = self.portfolio.add(ProductBrief("Clip", "Hold hose"))
        with self.assertRaises(ValueError):
            self.portfolio.set_decision(p["id"], "prototype", "Build it")
        review = ProductReview(p["brief"], "concept", "challenge", "commercial", "decision")
        self.portfolio.attach_review(p["id"], review)
        out = self.portfolio.set_decision(p["id"], "validate_market", "Interview ten buyers")
        self.assertEqual(out["status"], "validate_market")

    def test_rejects_unknown_decision_and_missing_id(self):
        p = self.portfolio.add(ProductBrief("Clip", "Hold hose"))
        with self.assertRaises(ValueError):
            self.portfolio.set_decision(p["id"], "launch", "Go")
        with self.assertRaises(KeyError):
            self.portfolio.get("missing") is None
            self.portfolio.set_decision("missing", "hold", "No")
