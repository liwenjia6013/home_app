"""认证测试：登录、失败、限流、改密、me。"""
from app.security import reset_failures


def test_login_success(client):
    r = client.post("/api/v1/auth/login", json={"username": "admin", "password": "test123"})
    assert r.status_code == 200
    data = r.json()
    assert data["token"]
    assert data["username"] == "admin"


def test_login_wrong_password(client):
    r = client.post("/api/v1/auth/login", json={"username": "admin", "password": "wrong"})
    assert r.status_code == 401


def test_login_rate_limit(client):
    # 用不存在用户，避免锁 admin 影响其它测试
    for _ in range(5):
        r = client.post("/api/v1/auth/login", json={"username": "ghost", "password": "x"})
        assert r.status_code == 401
    r = client.post("/api/v1/auth/login", json={"username": "ghost", "password": "x"})
    assert r.status_code == 429  # 第 6 次被限流
    reset_failures("ghost", "testclient")


def test_me_requires_token(client):
    r = client.get("/api/v1/auth/me")
    assert r.status_code == 401
    r = client.get("/api/v1/auth/me", headers={"Authorization": "Bearer bad"})
    assert r.status_code == 401


def test_me_with_token(client, headers):
    r = client.get("/api/v1/auth/me", headers=headers)
    assert r.status_code == 200
    assert r.json()["username"] == "admin"


def test_change_password(client, headers):
    r = client.post("/api/v1/auth/change-password", headers=headers,
                    json={"oldPassword": "test123", "newPassword": "newpass123"})
    assert r.status_code == 200
    # 旧密码失效、新密码可登录
    assert client.post("/api/v1/auth/login", json={"username": "admin", "password": "test123"}).status_code == 401
    assert client.post("/api/v1/auth/login", json={"username": "admin", "password": "newpass123"}).status_code == 200


def test_change_password_wrong_old(client, headers):
    r = client.post("/api/v1/auth/change-password", headers=headers,
                    json={"oldPassword": "nope", "newPassword": "newpass123"})
    assert r.status_code == 400
