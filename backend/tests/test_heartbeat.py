import os, tempfile, unittest
from pathlib import Path
from fastapi.testclient import TestClient
from zira.api import build_app
from zira.db import ProjectDB
from zira.orchestrator import Zira

class EmptyProvider:
    async def complete(self, system, prompt):
        return "No-op"

class HeartbeatTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        db=ProjectDB(str(Path(self.temp.name)/"zira.sqlite3"))
        self.zira=Zira(db,EmptyProvider(),EmptyProvider())
        self.client=TestClient(build_app(self.zira))
        os.environ["ZIRA_HEARTBEAT_TOKEN"]="test-secret"

    def tearDown(self):
        os.environ.pop("ZIRA_HEARTBEAT_TOKEN",None)
        self.temp.cleanup()

    def test_requires_bearer_token(self):
        self.assertEqual(self.client.get("/heartbeat").status_code,401)

    def test_returns_quiet_status_with_valid_token(self):
        response=self.client.get("/heartbeat",headers={"Authorization":"Bearer test-secret"})
        self.assertEqual(response.status_code,200)
        self.assertFalse(response.json()["isImportant"])
        self.assertIn("summary",response.json())

    def test_missing_server_token_disables_endpoint(self):
        os.environ.pop("ZIRA_HEARTBEAT_TOKEN")
        self.assertEqual(self.client.get("/heartbeat",headers={"Authorization":"Bearer test-secret"}).status_code,503)

if __name__=="__main__": unittest.main()
