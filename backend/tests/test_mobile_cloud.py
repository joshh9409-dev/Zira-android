import os
import tempfile
import unittest
from unittest.mock import AsyncMock, patch

from fastapi.testclient import TestClient
from zira import mobile_cloud

TOKEN = "test-token-for-unit-tests-only-123456"

class CloudTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.env = patch.dict(os.environ, {
            "ZIRA_CHAT_TOKEN": TOKEN,
            "OPENAI_API_KEY": "unit-test-placeholder",
            "ZIRA_MONTHLY_BUDGET_USD": "5",
            "ZIRA_CHAT_BUDGET_DB": self.tmp.name + "/budget.sqlite",
        })
        self.env.start()
        self.client = TestClient(mobile_cloud.app)
        self.headers = {"Authorization": "Bearer " + TOKEN}

    def tearDown(self):
        self.client.close()
        self.env.stop()
        self.tmp.cleanup()

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_authenticated_tiers(self, mock):
        mock.return_value = "hello Josh"
        for tier, model in [("luna", "gpt-6-luna"), ("sol", "gpt-6.2-sol")]:
            result = self.client.post("/v1/mobile/chat", headers=self.headers, json={"message":"hello", "tier":tier})
            self.assertEqual(result.status_code, 200, result.text)
            self.assertEqual(result.json()["reply"], "hello Josh")
            self.assertEqual(mock.call_args.args[0], model)

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_no_auth_rejected_before_provider(self, mock):
        result = self.client.post("/v1/mobile/chat", json={"message":"hello"})
        self.assertEqual(result.status_code, 401)
        mock.assert_not_called()

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_budget_blocks_provider(self, mock):
        with patch.dict(os.environ, {"ZIRA_MONTHLY_BUDGET_USD":"0"}):
            result = self.client.post("/v1/mobile/chat", headers=self.headers, json={"message":"hello"})
        self.assertEqual(result.status_code, 429)
        mock.assert_not_called()

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_disconnected_key_no_provider(self, mock):
        with patch.dict(os.environ, {"OPENAI_API_KEY":""}):
            result = self.client.post("/v1/mobile/chat", headers=self.headers, json={"message":"hello"})
        self.assertEqual(result.status_code, 503)
        mock.assert_not_called()

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_failed_provider_does_not_retry(self, mock):
        mock.side_effect = RuntimeError("timeout")
        response = self.client.post("/v1/mobile/chat", headers=self.headers, json={"message":"hi"})
        self.assertEqual(response.status_code, 502)
        self.assertEqual(mock.await_count, 1)

    @patch("zira.mobile_cloud.call_openai", new_callable=AsyncMock)
    def test_reject_unbounded_prompt(self, mock):
        result = self.client.post("/v1/mobile/chat", headers=self.headers, json={"message":"a"*2001})
        self.assertEqual(result.status_code, 422)
        mock.assert_not_called()

if __name__ == "__main__":
    unittest.main()
