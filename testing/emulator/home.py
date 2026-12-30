"""Has the test home flip a light: home.py <entity>"""
import json, sys, urllib.parse, urllib.request

URL = "http://localhost:8123"


def ask(path, body, token=None, form=False):
    data = urllib.parse.urlencode(body).encode() if form else json.dumps(body).encode()
    headers = {} if form else {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return json.load(urllib.request.urlopen(urllib.request.Request(URL + path, data, headers)))


flow = ask("/auth/login_flow", {"client_id": URL + "/", "handler": ["homeassistant", None], "redirect_uri": URL + "/"})
done = ask("/auth/login_flow/" + flow["flow_id"], {"client_id": URL + "/", "username": "malu", "password": "malu-test-password"})
token = ask("/auth/token", {"grant_type": "authorization_code", "code": done["result"], "client_id": URL + "/"}, form=True)["access_token"]
print([(each["entity_id"], each["state"]) for each in ask("/api/services/homeassistant/toggle", {"entity_id": sys.argv[1]}, token)])
