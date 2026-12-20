"""Setup: python3 -m pip install requests. Run: python3 client.py list|model|chat|stream"""
import json
import os
import sys
from urllib.parse import quote
import requests

def events(lines):
    parts = []
    for line in lines:  # readline joins transport fragments up to a complete SSE line.
        line = line.rstrip(b"\r\n")
        if line.startswith(b"data:"):
            parts.append(line[5:].removeprefix(b" "))
        elif not line and parts:
            payload = b"\n".join(parts).decode("utf-8")
            parts.clear()
            if payload == "[DONE]":
                return
            item = json.loads(payload)
            if "error" in item:
                raise ValueError(item["error"]["message"])
            print(item["choices"][0]["delta"].get("content", ""), end="", flush=True)
    raise ValueError("Stream closed before [DONE]")

def main(action):
    base = os.environ["TINYMODELS_BASE_URL"].rstrip("/")
    headers = {"Authorization": "Bearer " + os.environ["TINYMODELS_API_KEY"]}
    model = os.getenv("TINYMODELS_MODEL")
    if action == "list":
        method, path, body = "GET", "/models", None
    elif action == "model" and model:
        method, path, body = "GET", "/models/" + quote(model, safe=""), None
    elif action in ("chat", "stream") and model:
        method, path = "POST", "/chat/completions"
        body = {"model": model, "stream": action == "stream", "messages": [
            {"role": "user", "content": "Name a planet."},
            {"role": "assistant", "content": "Mars."},
            {"role": "user", "content": "Give one fact about it."}]}
    else:
        raise ValueError("Use list, model, chat or stream; set TINYMODELS_MODEL after listing.")
    with requests.request(method, base + path, headers=headers, json=body, stream=action == "stream",
                          timeout=(8, 300), allow_redirects=False) as response:
        if not 200 <= response.status_code < 300:
            raise ValueError("HTTP " + str(response.status_code))
        if action == "stream":
            events(iter(response.raw.readline, b"")); print()
        elif action == "list":
            for record in response.json()["data"]:
                print(record["id"])
        elif action == "model":
            print(json.dumps(response.json(), indent=2))
        else:
            print(response.json()["choices"][0]["message"]["content"])

if __name__ == "__main__":
    try:
        main(sys.argv[1] if len(sys.argv) > 1 else "list")
    except (requests.RequestException, ValueError, KeyError) as error:
        sys.exit(str(error))
