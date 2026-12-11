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


# ---- P1-1：软删墓碑撞业务唯一键 ----

def test_create_after_soft_delete_same_name_revives(client, headers):
    """删除后同名重建：复活同一行（保留 cloudId），不 500。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "张三", "role": "户主"})
    assert r.status_code == 200
    mid = r.json()["data"]["cloudId"]
    assert r.json()["data"]["clientId"] == "张三"

    r = client.delete(f"/api/v1/members/{mid}", headers=headers)
    assert r.status_code == 200

    # 同名重建 → 复活同一行
    r = client.post("/api/v1/members", headers=headers, json={"name": "张三", "role": "家属"})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["cloudId"] == mid          # 保留同一行与 id
    assert d["role"] == "家属"           # 按新内容更新
    assert d["deletedAt"] is None
    r = client.get("/api/v1/members", headers=headers)
    assert len(r.json()["data"]) == 1   # 复活而非新增


def test_create_after_soft_delete_same_name_bills_welfare(client, headers):
    """bills / welfare_cards 删除后同名重建同样复活，不 500。"""
    for endpoint, field, payload in [
        ("bills", "name", {"name": "电费", "day": 15}),
        ("welfare_cards", "name", {"name": "购物卡", "cardNo": "123"}),
    ]:
        r = client.post(f"/api/v1/{endpoint}", headers=headers, json=payload)
        assert r.status_code == 200, r.text
        oid = r.json()["data"]["cloudId"]
        client.delete(f"/api/v1/{endpoint}/{oid}", headers=headers)
        r = client.post(f"/api/v1/{endpoint}", headers=headers, json=payload)
        assert r.status_code == 200, r.text
        assert r.json()["data"]["cloudId"] == oid
        assert r.json()["data"]["deletedAt"] is None


def test_create_duplicate_active_name_409(client, headers):
    """活动记录重名 → 409，不 500。"""
    client.post("/api/v1/members", headers=headers, json={"name": "李四", "role": "户主"})
    r = client.post("/api/v1/members", headers=headers, json={"name": "李四", "role": "家属"})
    assert r.status_code == 409


def test_update_rename_to_existing_name_409(client, headers):
    """改名撞已有/已删名字 → 409，不 500。"""
    client.post("/api/v1/members", headers=headers, json={"name": "甲", "role": "户主"})
    r = client.post("/api/v1/members", headers=headers, json={"name": "乙", "role": "家属"})
    bid = r.json()["data"]["cloudId"]
    r = client.put(f"/api/v1/members/{bid}", headers=headers, json={"name": "甲"})
    assert r.status_code == 409


# ---- P1-3：Web 新建提醒身份为空 ----

def test_web_reminder_without_id_generates_identity(client, headers):
    """Web 新建提醒留空 id：服务端生成稳定身份，绝不落 "None"，同标题不共享身份。"""
    r = client.post("/api/v1/reminders", headers=headers, json={"title": "交水费", "repeatIndex": 0})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["id"] not in (None, "None")
    assert d["clientId"] and d["clientId"] != "None:交水费"

    r2 = client.post("/api/v1/reminders", headers=headers, json={"title": "交水费", "repeatIndex": 0})
    assert r2.status_code == 200, r2.text
    assert r2.json()["data"]["clientId"] != d["clientId"]  # 同标题身份不共享


def test_web_reminder_explicit_null_id_generates_identity(client, headers):
    """Web 表单显式提交 id:null（空数字字段发 null）也不落 "None"。"""
    r = client.post("/api/v1/reminders", headers=headers, json={"id": None, "title": "买菜", "repeatIndex": 0})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["id"] not in (None, "None")
    assert d["clientId"] and "None" not in d["clientId"]


def test_web_contract_without_id_generates_id(client, headers):
    """合同/证件留空 id：服务端生成 8 位随机 Doc.id。"""
    r = client.post("/api/v1/contracts", headers=headers, json={"name": "租房合同"})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["id"] not in (None, "None", "")
    assert d["clientId"] == d["id"]


# ---- P2-B：空白名 400 ----

def test_create_blank_name_400(client, headers):
    """空白名（空格）→ 400，不落脏数据、第二次不 500。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "   ", "role": "户主"})
    assert r.status_code == 400
    r = client.post("/api/v1/members", headers=headers, json={"name": "   ", "role": "家属"})
    assert r.status_code == 400  # 第二次仍是 400，不 500
    r = client.get("/api/v1/members", headers=headers)
    assert len(r.json()["data"]) == 0  # 没有脏数据落库


def test_create_missing_name_400(client, headers):
    """缺 name → 400，不 500。"""
    r = client.post("/api/v1/members", headers=headers, json={"role": "户主"})
    assert r.status_code == 400


def test_update_blank_name_400(client, headers):
    """改名为空白 → 400，不 500。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "张三", "role": "户主"})
    mid = r.json()["data"]["cloudId"]
    r = client.put(f"/api/v1/members/{mid}", headers=headers, json={"name": "  "})
    assert r.status_code == 400
    # 原名字不变
    r = client.get("/api/v1/members", headers=headers)
    assert r.json()["data"][0]["name"] == "张三"


# ---- D1：复活重算 client_id ----

def test_revive_recalculates_client_id(client, headers):
    """D1：改名→删除→重建同名后 clientId == 新名，不残留旧名。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "曾用名", "role": "户主"})
    mid = r.json()["data"]["cloudId"]
    assert r.json()["data"]["clientId"] == "曾用名"

    # 改名（S39：client_id 保持旧名，身份不变）
    r = client.put(f"/api/v1/members/{mid}", headers=headers, json={"name": "新名字"})
    assert r.json()["data"]["clientId"] == "曾用名"

    # 删除
    client.delete(f"/api/v1/members/{mid}", headers=headers)

    # 重建同名「新名字」→ 复活，client_id 重算为新名字
    r = client.post("/api/v1/members", headers=headers, json={"name": "新名字", "role": "家属"})
    assert r.status_code == 200, r.text
    d = r.json()["data"]
    assert d["cloudId"] == mid          # 仍同一行
    assert d["clientId"] == "新名字"     # 复活重算，不残留旧名


def test_web_update_not_clear_medical(client, headers):
    """Web 更新其它字段不带 medical 时，不清空已有 medical。"""
    from app.database import SessionLocal
    from app import models

    # 直接落一条带 medical 的记录（模拟 App push）
    db = SessionLocal()
    try:
        db.add(models.Member(name="张三", role="户主", medical='{"v":1,"blood":"O"}', updated_at=1))
        db.commit()
        mid = db.query(models.Member).filter(models.Member.name == "张三").first().id
    finally:
        db.close()

    # Web 更新只改 name（不带 medical）
    r = client.put(f"/api/v1/members/{mid}", headers=headers, json={"name": "张三改"})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["medical"] == '{"v":1,"blood":"O"}'  # 未被清空


def test_member_no_medical_reads_ok(client, headers):
    """老数据无 medical（NULL）读取正常，返回 None 不崩。"""
    r = client.post("/api/v1/members", headers=headers, json={"name": "李四", "role": "户主"})
    assert r.status_code == 200
    r = client.get("/api/v1/members", headers=headers)
    rows = r.json()["data"]
    assert any(m["name"] == "李四" for m in rows)
    # 无 medical 的成员，medical 为 None（App 端 optString 读成 ""）
    assert any(m.get("medical") in (None, "") for m in rows if m["name"] == "李四")
