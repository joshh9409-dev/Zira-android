import os
import tempfile
import unittest
from unittest.mock import AsyncMock, patch
from fastapi.testclient import TestClient
from zira import mobile_cloud

class ContextTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.token="unit-test-private-token-not-real-123456"
        self.env=patch.dict(os.environ,{"ZIRA_CHAT_TOKEN":self.token,"OPENAI_API_KEY":"unit-test",
            "ZIRA_CHAT_BUDGET_DB":self.tmp.name+"/budget.sqlite","ZIRA_MONTHLY_BUDGET_USD":"5"})
        self.env.start()
        self.client=TestClient(mobile_cloud.app)
        self.auth={"Authorization":"Bearer "+self.token}
    def tearDown(self):
        self.client.close();self.env.stop();self.tmp.cleanup()
    @patch("zira.mobile_cloud.call_openai",new_callable=AsyncMock)
    def test_explicit_context_is_included(self, call):
        call.return_value="A clamp, sir."
        r=self.client.post("/v1/mobile/chat",headers=self.auth,json={"message":"What is my idea?","context":"User: My idea is a clamp."})
        self.assertEqual(r.status_code,200)
        self.assertIn("My idea is a clamp",call.call_args.args[1])
    @patch("zira.mobile_cloud.call_openai",new_callable=AsyncMock)
    def test_default_request_does_not_have_context(self, call):
        call.return_value="Hi, sir."
        r=self.client.post("/v1/mobile/chat",headers=self.auth,json={"message":"Hello"})
        self.assertEqual(r.status_code,200)
        self.assertEqual(call.call_args.args[1],"User: Hello")
    @patch("zira.mobile_cloud.call_openai",new_callable=AsyncMock)
    def test_private_context_is_rejected(self, call):
        r=self.client.post("/v1/mobile/chat",headers=self.auth,json={"message":"Hello","context":"Read notifications"})
        self.assertEqual(r.status_code,200)
        call.assert_not_called()

if __name__=="__main__": unittest.main()
