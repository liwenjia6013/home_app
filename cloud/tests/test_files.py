"""文件端点测试：上传返回 sha256、去重、下载、鉴权。"""
import hashlib


def test_upload_download(client, headers):
    content = b"hello world" * 100
    r = client.put("/api/v1/files", headers=headers,
                   files={"file": ("a.txt", content, "text/plain")})
    assert r.status_code == 200, r.text
    sha = r.json()["data"]["sha256"]
    assert sha == hashlib.sha256(content).hexdigest()
    assert r.json()["data"]["size"] == len(content)

    r = client.get(f"/api/v1/files/{sha}", headers=headers)
    assert r.status_code == 200
    assert r.content == content


def test_upload_dedup(client, headers):
    content = b"same content"
    r1 = client.put("/api/v1/files", headers=headers, files={"file": ("a.txt", content, "text/plain")})
    r2 = client.put("/api/v1/files", headers=headers, files={"file": ("b.txt", content, "text/plain")})
    assert r1.json()["data"]["sha256"] == r2.json()["data"]["sha256"]


def test_upload_requires_auth(client):
    r = client.put("/api/v1/files", files={"file": ("a.txt", b"x", "text/plain")})
    assert r.status_code == 401


def test_download_missing(client, headers):
    r = client.get("/api/v1/files/deadbeef", headers=headers)
    assert r.status_code == 404
