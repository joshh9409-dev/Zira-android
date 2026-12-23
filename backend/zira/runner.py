from __future__ import annotations
import asyncio, subprocess, sys
from pathlib import Path

class SafeTestRunner:
    """Runs only the project's Python unittest discovery command.

    The workspace must be a directory explicitly configured by the operator.
    This is a safety boundary, not a full hostile-code sandbox. Use a container
    with no secrets and restricted network for untrusted AI-generated code.
    """
    def __init__(self, workspace: str, timeout: int = 180):
        self.workspace = Path(workspace).resolve()
        self.timeout = timeout
        if not self.workspace.is_dir():
            raise ValueError("workspace must be an existing directory")

    async def run_tests(self) -> dict:
        cmd = [sys.executable, "-m", "unittest", "discover", "-s", "tests", "-v"]
        try:
            p = await asyncio.to_thread(subprocess.run, cmd, cwd=self.workspace,
                capture_output=True, text=True, timeout=self.timeout)
            return {"passed": p.returncode == 0, "returncode": p.returncode,
                    "stdout": p.stdout[-12000:], "stderr": p.stderr[-12000:]}
        except subprocess.TimeoutExpired:
            return {"passed": False, "returncode": -1, "stdout": "", "stderr": "Test run timed out"}
