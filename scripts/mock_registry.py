"""A stand-in for the model registry, for the laptop.

The app calls POST {app.downstream.base-url}/models/{id}/publish when a lead promotes a model.
On the dev profile that base URL is http://localhost:9090, so start this first:

    python scripts/mock_registry.py            # answers 204 (the registry accepted the model)
    python scripts/mock_registry.py 503        # answers 503 (the registry is down: promote becomes 503 DOWNSTREAM)
    python scripts/mock_registry.py 404        # answers 404 (promote becomes 422 DOWNSTREAM_REJECTED)
    python scripts/mock_registry.py 204 3      # waits 3 seconds first (longer than timeout: 2s, so promote is 503)

No packages are needed. It prints the X-Correlation-Id it received, which is the same id the page showed.
"""
import sys
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

STATUS = int(sys.argv[1]) if len(sys.argv) > 1 else 204
DELAY = float(sys.argv[2]) if len(sys.argv) > 2 else 0.0
PORT = 9090


class Registry(BaseHTTPRequestHandler):
    def do_POST(self):
        time.sleep(DELAY)
        print(f"POST {self.path} correlationId={self.headers.get('X-Correlation-Id', '-')} -> {STATUS}", flush=True)
        self.send_response(STATUS)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    print(f"mock registry on http://localhost:{PORT}, answering {STATUS} after {DELAY}s", flush=True)
    HTTPServer(("127.0.0.1", PORT), Registry).serve_forever()
