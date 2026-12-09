"""PostureGuard - Backend Main Application
Serves REST API endpoints for posture analysis, landmark extraction, RSI risk assessment,
and SQLite session analytics. Supports FastAPI/Uvicorn and a built-in WSGI/HTTP dispatcher.
"""

import json
import os
import sys
from typing import Any, Dict, Optional, Tuple
from urllib.parse import parse_qs, urlparse

# Ensure backend root is on path
_backend_dir = os.path.abspath(os.path.dirname(__file__))
if _backend_dir not in sys.path:
    sys.path.insert(0, _backend_dir)

from routes.posture import HAS_FASTAPI, HTTPException, router as posture_router

if HAS_FASTAPI:
    from fastapi import FastAPI
    from fastapi.middleware.cors import CORSMiddleware

    app = FastAPI(
        title="PostureGuard API",
        description="AI-Based Ergonomic Posture and RSI Risk Detection System Backend",
        version="1.2.0",
    )

    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    app.include_router(posture_router)

    @app.get("/")
    def read_root():
        return {
            "app": "PostureGuard API",
            "status": "online",
            "version": "1.2.0",
            "docs_url": "/docs",
        }
else:
    class LightweightBackendApp:
        """Zero-dependency REST dispatcher matching FastAPI routing for test & container execution."""

        def __init__(self):
            self.routes: Dict[Tuple[str, str], Any] = {}

        def include_router(self, r: Any) -> None:
            self.routes.update(r.routes)

        def get(self, path: str, **kwargs: Any):
            def decorator(fn: Any):
                self.routes[("GET", path)] = fn
                return fn
            return decorator

        def dispatch(self, method: str, url: str, json_body: Optional[Dict[str, Any]] = None) -> Tuple[int, Dict[str, Any]]:
            parsed = urlparse(url)
            path = parsed.path
            query = parse_qs(parsed.query)
            handler = self.routes.get((method.upper(), path))
            if not handler:
                return 404, {"detail": f"Route {method} {path} not found"}
            try:
                if method.upper() == "POST":
                    res = handler(json_body or {})
                else:
                    kwargs = {k: v[0] for k, v in query.items()}
                    res = handler(**kwargs) if kwargs else handler()
                if hasattr(res, "model_dump"):
                    res = res.model_dump()
                return 200, res
            except HTTPException as he:
                return he.status_code, {"detail": he.detail}
            except Exception as e:
                return 500, {"detail": str(e)}

    app = LightweightBackendApp()
    app.include_router(posture_router)

    @app.get("/")
    def read_root():
        return {
            "app": "PostureGuard API",
            "status": "online",
            "version": "1.2.0",
            "docs_url": "/docs",
        }


def run_server(host: str = "0.0.0.0", port: int = 8000) -> None:
    """Starts the PostureGuard backend server using Uvicorn or stdlib HTTP fallback."""
    if HAS_FASTAPI:
        try:
            import uvicorn
            uvicorn.run(app, host=host, port=port)
            return
        except ImportError:
            pass

    from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

    class _PostureRequestHandler(BaseHTTPRequestHandler):
        def _send_json(self, status_code: int, payload: Dict[str, Any]) -> None:
            body = json.dumps(payload).encode("utf-8")
            self.send_response(status_code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            self.send_header("Access-Control-Allow-Headers", "*")
            self.end_headers()
            self.wfile.write(body)

        def do_OPTIONS(self) -> None:
            self.send_response(204)
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            self.send_header("Access-Control-Allow-Headers", "*")
            self.end_headers()

        def do_GET(self) -> None:
            status, data = app.dispatch("GET", self.path)
            self._send_json(status, data)

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length", "0") or "0")
            raw = self.rfile.read(length) if length > 0 else b"{}"
            try:
                body = json.loads(raw.decode("utf-8")) if raw else {}
            except Exception:
                self._send_json(400, {"detail": "Invalid JSON body"})
                return
            status, data = app.dispatch("POST", self.path, json_body=body)
            self._send_json(status, data)

        def log_message(self, format: str, *args: Any) -> None:
            print(f"[HTTP] {self.address_string()} - {format % args}")

    server = ThreadingHTTPServer((host, port), _PostureRequestHandler)
    print(f"[PostureGuard API] Listening on http://{host}:{port} (stdlib HTTP server)")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    import argparse

    parser = argparse.ArgumentParser(description="PostureGuard Backend API Server")
    parser.add_argument("--host", default="0.0.0.0", help="Bind host (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=8000, help="Bind port (default: 8000)")
    cli_args = parser.parse_args()
    run_server(host=cli_args.host, port=cli_args.port)
