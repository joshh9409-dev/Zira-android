from __future__ import annotations
from pathlib import Path
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from threading import Thread
import re
import zipfile

def _safe_slug(value: str) -> str:
    slug = re.sub(r"[^a-z0-9-]+", "-", value.lower()).strip("-")
    if not slug:
        raise ValueError("Website name must contain letters or numbers")
    return slug[:48]

def _escape(value: str) -> str:
    return (str(value).replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace('"', "&quot;").replace("'", "&#39;"))

def build_static_site(name: str, headline: str, description: str,
                      call_to_action: str = "Contact us",
                      contact_email: str = "hello@example.com",
                      output_dir: str = "websites",
                      pages: dict[str, dict[str, str]] | None = None) -> dict:
    """Build a responsive, multi-page static site using escaped text only."""
    slug = _safe_slug(name)
    target = (Path(output_dir) / slug).resolve()
    base = Path(output_dir).resolve()
    if target != base and base not in target.parents:
        raise ValueError("Invalid output path")
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", contact_email):
        raise ValueError("A valid contact email address is required")
    target.mkdir(parents=True, exist_ok=True)

    page_data = {"index": {"title": "Home", "headline": headline, "description": description}}
    if pages:
        for raw_slug, content in pages.items():
            page_slug = _safe_slug(raw_slug)
            if page_slug == "index":
                raise ValueError("The index page is reserved for the home page")
            page_data[page_slug] = {
                "title": str(content.get("title", page_slug.title())),
                "headline": str(content.get("headline", "")),
                "description": str(content.get("description", "")),
            }
    nav = "".join(f'<a href="{_escape(key)}.html">{_escape(value["title"])}</a>'
                  for key, value in page_data.items())
    for page_slug, content in page_data.items():
        html = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{_escape(content["title"])} | {_escape(name)}</title>
<meta name="description" content="{_escape(content["description"])}">
<style>
:root{{--ink:#172033;--accent:#b48a45;--paper:#f5f3ef}}
*{{box-sizing:border-box}}body{{margin:0;background:var(--paper);color:var(--ink);font:16px/1.6 system-ui,sans-serif}}
header{{padding:22px 7vw;background:#172033;color:white;display:flex;justify-content:space-between;gap:20px;flex-wrap:wrap}}
nav{{display:flex;gap:18px;flex-wrap:wrap}}nav a{{color:white;text-decoration:none}}
main{{min-height:72vh;display:grid;place-items:center;padding:70px 7vw}}article{{max-width:850px}}
h1{{font-size:clamp(2.5rem,7vw,5.5rem);line-height:1.03;margin:0 0 24px}}
p{{font-size:clamp(1.05rem,2vw,1.3rem);max-width:680px;color:#4a5364}}
a.button{{display:inline-block;margin-top:24px;padding:13px 22px;background:var(--accent);color:#111;text-decoration:none;font-weight:700;border-radius:5px}}
footer{{padding:24px 7vw;background:#e8e5df;color:#4a5364}}
</style></head><body><header><strong>{_escape(name)}</strong><nav>{nav}</nav></header>
<main><article><h1>{_escape(content["headline"])}</h1><p>{_escape(content["description"])}</p>
<a class="button" href="mailto:{_escape(contact_email)}">{_escape(call_to_action)}</a>
</article></main><footer>© {_escape(name)}</footer></body></html>"""
        filename = "index.html" if page_slug == "index" else f"{page_slug}.html"
        (target / filename).write_text(html, encoding="utf-8")
    return {"name": name, "slug": slug, "directory": str(target),
            "entry_file": str(target / "index.html"), "pages": list(page_data),
            "status": "built"}

def package_static_site(directory: str, output_file: str | None = None) -> dict:
    """Create a deployment-ready ZIP of a generated static site."""
    source = Path(directory).resolve()
    if not source.is_dir() or not (source / "index.html").is_file():
        raise ValueError("A generated site directory containing index.html is required")
    archive = Path(output_file or (str(source) + ".zip")).resolve()
    archive.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as zf:
        for file in sorted(source.rglob("*")):
            if file.is_file():
                zf.write(file, file.relative_to(source))
    return {"status": "packaged", "archive": str(archive), "bytes": archive.stat().st_size}

class LocalWebsiteServer:
    """Serve a generated site on localhost only for preview."""
    def __init__(self, directory: str, port: int = 8766):
        self.directory = str(Path(directory).resolve())
        self.port = port
        self.server = None
        self.thread = None

    def start(self) -> dict:
        if self.server:
            return {"status": "running", "url": f"http://127.0.0.1:{self.port}/", "host": "127.0.0.1"}
        directory = self.directory
        class Handler(SimpleHTTPRequestHandler):
            def __init__(self, *args, **kwargs):
                super().__init__(*args, directory=directory, **kwargs)
            def log_message(self, fmt, *args):
                pass
        self.server = ThreadingHTTPServer(("127.0.0.1", self.port), Handler)
        self.port = self.server.server_address[1]
        self.thread = Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        return {"status": "running", "url": f"http://127.0.0.1:{self.port}/", "host": "127.0.0.1"}

    def stop(self):
        if self.server:
            self.server.shutdown()
            self.server.server_close()
            self.server = None
            self.thread = None
