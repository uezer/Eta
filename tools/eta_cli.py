#!/usr/bin/env python3
"""Eta Companion CLI (Phase 7 E3)."""
import argparse, json, sys, urllib.error, urllib.request


class EtaClient:
    def __init__(self, base_url: str, token: str):
        self.base_url = base_url.rstrip("/")
        self.token = token

    def _req(self, method: str, path: str, payload=None):
        data = json.dumps(payload).encode("utf-8") if payload is not None else None
        headers = {"Authorization": f"Bearer {self.token}", "Content-Type": "application/json"}
        req = urllib.request.Request(f"{self.base_url}{path}", data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=10) as resp:
                raw = resp.read().decode("utf-8")
                return resp.status, json.loads(raw) if raw else {}
        except urllib.error.HTTPError as e:
            raw = e.read().decode("utf-8")
            return e.code, json.loads(raw) if raw else {"error": str(e)}

    def doctor(self): return self._req("GET", "/v1/health")
    def tasks(self): return self._req("GET", "/v1/tasks")
    def steer(self, task_id: str, instruction: str): return self._req("POST", f"/v1/tasks/{task_id}/steer", {"instruction": instruction})
    def cancel(self, task_id: str): return self._req("POST", f"/v1/tasks/{task_id}/cancel", {})
    def wake(self): return self._req("POST", "/v1/device/wake", {})
    def unlock(self, pin: str): return self._req("POST", "/v1/device/unlock", {"pin": pin})
    def mcp_tools(self): return self._req("POST", "/mcp", {"jsonrpc": "2.0", "id": 1, "method": "tools/list"})


def main(argv=None):
    p = argparse.ArgumentParser(prog="eta_cli")
    p.add_argument("--url", default="http://127.0.0.1:18765")
    p.add_argument("--token", default="")
    sub = p.add_subparsers(dest="cmd", required=True)
    for name in ("doctor", "tasks", "wake", "mcp-tools"): sub.add_parser(name)
    s1 = sub.add_parser("steer"); s1.add_argument("task_id"); s1.add_argument("instruction")
    s2 = sub.add_parser("cancel"); s2.add_argument("task_id")
    s3 = sub.add_parser("unlock"); s3.add_argument("pin")
    args = p.parse_args(argv)
    c = EtaClient(args.url, args.token)
    code, body = getattr(c, args.cmd.replace("-", "_"))(*([args.task_id, args.instruction] if args.cmd == "steer" else [args.task_id] if args.cmd == "cancel" else [args.pin] if args.cmd == "unlock" else []))
    print(json.dumps({"http": code, "body": body}, ensure_ascii=False, indent=2))
    return 0 if 200 <= code < 300 else 1


if __name__ == "__main__":
    sys.exit(main())
