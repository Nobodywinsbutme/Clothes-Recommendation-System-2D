"""Exercise a running demo using two new test accounts and one shared look.

Run with the same Python environment as the AI service:
    python scripts/check_studio_demo.py http://localhost:8080
"""
import sys
import uuid

import requests


def check(server):
    base = server.rstrip("/") + "/api"

    def call(method, path, token=None, body=None):
        response = requests.request(method, base + path, json=body, timeout=180,
                                    headers={"Authorization": "Bearer " + token} if token else {})
        response.raise_for_status()
        return response.json()

    def account():
        return call("POST", "/auth/register", body={
            "email": uuid.uuid4().hex + "@example.invalid", "password": uuid.uuid4().hex,
            "displayName": "Studio demo",
        })["token"]

    owner, viewer = account(), account()
    answers = {"layout": ["Top + trousers"], "occasion": ["School"], "trouserType": ["Jeans"]}
    source = call("POST", "/studio/suggest", owner, {"answers": answers})
    look = call("POST", "/studio/suggest", owner, {
        "answers": answers, "previousId": source["id"],
        "feedback": {"keep": ["Keep the trousers / skirt"], "topType": ["Blouse"]},
    })
    top, bottom = look["items"]
    assert top["id"] != source["items"][0]["id"] and bottom["id"] == source["items"][1]["id"]
    for item in look["items"]:
        image = requests.get(base + "/catalog/" + item["image"], timeout=10)
        assert image.ok and image.content.startswith(b"\xff\xd8")

    key = look["id"]
    path = "/studio/" + key
    call("PUT", path + "/love", owner, {"liked": True})
    call("PUT", path + "/save", owner, {"title": "School outfit"})
    assert all(row["id"] != key for row in call("GET", "/studio", viewer)["looks"])
    call("PUT", path + "/share", owner)
    assert any(row["id"] == key for row in call("GET", "/studio")["looks"])
    for _ in range(2):
        call("PUT", path + "/love", viewer, {"liked": True})
    board = call("GET", "/studio", viewer)
    assert key in board["liked"] and next(row["likes"] for row in board["looks"] if row["id"] == key) == 2
    call("PUT", path + "/love", viewer, {"liked": False})
    assert key not in call("GET", "/studio", viewer)["liked"]
    assert key in call("GET", "/studio", owner)["liked"]
    print("PASS: catalog photos, locked replacement, private wardrobe, public Discovery, Love and Unlike.")


if __name__ == "__main__":
    check(sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080")
