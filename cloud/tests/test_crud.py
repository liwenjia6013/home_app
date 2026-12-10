"""CRUD 测试：各类别增删改查 + 软删除。"""
import time


def _now():
    return int(time.time() * 1000)


def test_member_crud(client, headers):
    # create
    r = client.post("/api/v1/members", headers=headers, json={
        "name": "张三", "role": "户主", "birth": "1990-01-01", "id": "110101199001011234",
        "phones": ["13812345678"]})
    assert r.status_code == 200, r.text
    mid = r.json()["data"]["cloudId"]
    assert r.json()["data"]["id"] == "110101199001011234"

    # list
    r = client.get("/api/v1/members", headers=headers)
    assert len(r.json()["data"]) == 1

    # get
    r = client.get(f"/api/v1/members/{mid}", headers=headers)
    assert r.json()["data"]["name"] == "张三"

    # update
    r = client.put(f"/api/v1/members/{mid}", headers=headers, json={"note": "备注"})
    assert r.json()["data"]["note"] == "备注"

    # delete（软删除）
    r = client.delete(f"/api/v1/members/{mid}", headers=headers)
    assert r.status_code == 200
    # 默认列表不含已删除
    r = client.get("/api/v1/members", headers=headers)
    assert len(r.json()["data"]) == 0
    # include_deleted 能看到
    r = client.get("/api/v1/members", headers=headers, params={"include_deleted": "true"})
    assert len(r.json()["data"]) == 1
    assert r.json()["data"][0]["deletedAt"] is not None


def test_update_rename_keeps_client_id(client, headers):
    """Web PUT 改名后 client_id（身份）不变，不按业务键重算。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "王芳", "role": "户主"})
    mid = r.json()["data"]["cloudId"]
    assert r.json()["data"]["clientId"] == "王芳"

    r = client.put(f"/api/v1/members/{mid}", headers=headers, json={"name": "王芳改"})
    assert r.json()["data"]["name"] == "王芳改"
    assert r.json()["data"]["clientId"] == "王芳"  # 身份不变


def test_reminder_crud_preserves_local_id(client, headers):
    r = client.post("/api/v1/reminders", headers=headers, json={
        "id": 7, "title": "提醒A", "repeat": "不重复", "repeatIndex": 0})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["id"] == 7
    assert d["clientId"] == "7:提醒A"


def test_welfare_crud(client, headers):
    r = client.post("/api/v1/welfare_cards", headers=headers, json={
        "name": "购物卡", "cardNo": "1234", "password": "pwd"})
    assert r.status_code == 200
    assert r.json()["data"]["cardNo"] == "1234"


def test_property_singleton(client, headers):
    r = client.put("/api/v1/property", headers=headers, json={"name": "阳光小区", "area": "120"})
    assert r.status_code == 200
    r = client.get("/api/v1/property", headers=headers)
    assert r.json()["data"]["name"] == "阳光小区"
    # 单对象：多次 PUT 是同一行
    r = client.put("/api/v1/property", headers=headers, json={"room": "3-501"})
    r = client.get("/api/v1/property", headers=headers)
    assert r.json()["data"]["name"] == "阳光小区"
    assert r.json()["data"]["room"] == "3-501"


def test_me_singleton(client, headers):
    r = client.put("/api/v1/me", headers=headers, json={"name": "老王"})
    assert r.json()["data"]["name"] == "老王"
    r = client.get("/api/v1/me", headers=headers)
    assert r.json()["data"]["name"] == "老王"


def test_settings_crud(client, headers):
    r = client.put("/api/v1/settings", headers=headers, json={"upcomingMode": 1})
    assert r.status_code == 200
    r = client.get("/api/v1/settings", headers=headers)
    assert r.json()["data"]["upcomingMode"] == 1


def test_updates_readonly(client, headers):
    r = client.get("/api/v1/updates", headers=headers)
    assert r.status_code == 200
    assert isinstance(r.json()["data"], list)


def test_notes_allow_duplicate_title(client, headers):
    """标题允许重名：同名两条都成功，cloudId 不同。"""
    r1 = client.post("/api/v1/notes", headers=headers, json={"title": "待办", "body": "a"})
    r2 = client.post("/api/v1/notes", headers=headers, json={"title": "待办", "body": "b"})
    assert r1.status_code == 200 and r2.status_code == 200
    assert r1.json()["data"]["cloudId"] != r2.json()["data"]["cloudId"]
    # client_id 是服务端 UUID，不是 title
    assert r1.json()["data"]["clientId"] != "待办"


def test_notes_client_id_not_title(client, headers):
    r = client.post("/api/v1/notes", headers=headers, json={"title": "我的笔记"})
    cid = r.json()["data"]["clientId"]
    assert cid != "我的笔记"
    assert len(cid) == 36  # UUID


def test_notes_empty_title_ok(client, headers):
    r = client.post("/api/v1/notes", headers=headers, json={"title": "", "body": "无标题"})
    assert r.status_code == 200
    assert r.json()["data"]["title"] == ""
    assert r.json()["data"]["clientId"]  # 服务端生成 UUID
