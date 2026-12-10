"""测试夹具：独立临时数据库 + 每个测试前重建 + 认证客户端。"""
import os
import tempfile

# 必须在 import app 之前设置，让 config 指向临时目录
_tmp = tempfile.mkdtemp(prefix="home_cloud_test_")
os.environ["HOME_CLOUD_DATA"] = _tmp
os.environ["SECRET_KEY"] = "test-secret-key-32-bytes-long-00000000"
os.environ["INITIAL_PASSWORD"] = "test123"
os.environ["ADMIN_USERNAME"] = "admin"

import pytest
from fastapi.testclient import TestClient

from app.database import Base, engine, SessionLocal
from app.main import app, init_db


@pytest.fixture(autouse=True)
def clean_db():
    Base.metadata.drop_all(engine)
    Base.metadata.create_all(engine)
    init_db()
    yield


@pytest.fixture
def client(clean_db):
    with TestClient(app) as c:
        yield c


@pytest.fixture
def headers(client):
    r = client.post("/api/v1/auth/login", json={"username": "admin", "password": "test123"})
    assert r.status_code == 200, r.text
    return {"Authorization": f"Bearer {r.json()['token']}"}
