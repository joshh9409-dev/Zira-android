import asyncio, tempfile, unittest, urllib.request
from pathlib import Path
from zira.opportunities import OpportunityBrief, OpportunityIntelligence, Evidence
from zira.website import build_static_site, LocalWebsiteServer

class Fake:
    async def complete(self, system, prompt):
        self.system, self.prompt = system, prompt
        return "Evidence is limited. Interview potential buyers before prototyping."

class NewFeatureTests(unittest.IsolatedAsyncioTestCase):
    async def test_opportunity_assessment_uses_supplied_evidence(self):
        fake=Fake()
        result=await OpportunityIntelligence(fake).assess(OpportunityBrief(
            "Cable cover", "Hide wall-mounted TV cable", "Homeowners",
            [Evidence("People dislike visible cables", "Customer interview notes")]))
        self.assertEqual(result["evidence_count"],1)
        self.assertIn("Customer interview notes", fake.prompt)
        self.assertIn("Evidence is limited", result["analysis"])

    async def test_site_build_escapes_content_and_writes_index(self):
        with tempfile.TemporaryDirectory() as td:
            result=build_static_site("NEXORON", "Smarter products", "<script>bad</script>",
                                     output_dir=td)
            html=Path(result["entry_file"]).read_text()
            self.assertIn("&lt;script&gt;", html)
            self.assertNotIn("<script>bad</script>", html)

    async def test_local_preview_server_serves_site(self):
        with tempfile.TemporaryDirectory() as td:
            result=build_static_site("Preview", "Hello", "Preview page", output_dir=td)
            server=LocalWebsiteServer(result["directory"], port=0)
            # Port 0 asks the OS for an available local port.
            started=server.start()
            port=server.server.server_address[1]
            body=urllib.request.urlopen(f"http://127.0.0.1:{port}/", timeout=2).read().decode()
            self.assertIn("Hello", body)
            self.assertEqual(started["host"],"127.0.0.1")
            server.stop()

if __name__ == "__main__": unittest.main()
