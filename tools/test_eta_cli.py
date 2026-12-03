import json, threading, unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
import eta_cli


class _Stub(BaseHTTPRequestHandler):
    def log_message(self, format, *args): return
    def do_GET(self):
        raw = json.dumps({"status": "ok"} if self.path == "/v1/health" else {"tasks": [{"id": "t1"}]}).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(raw))); self.end_headers(); self.wfile.write(raw)


class EtaCliTest(unittest.TestCase):
    def test_doctor_and_tasks(self):
        srv = HTTPServer(("127.0.0.1", 0), _Stub)
        t = threading.Thread(target=srv.serve_forever, daemon=True); t.start()
        try:
            c = eta_cli.EtaClient(f"http://127.0.0.1:{srv.server_address[1]}", "tok")
            self.assertEqual(c.doctor()[0], 200)
            self.assertEqual(c.tasks()[0], 200)
        finally:
            srv.shutdown(); srv.server_close()


if __name__ == "__main__":
    unittest.main()
