"""同步测试：push / pull、增量、冲突（新覆盖旧 + 相等云端优先）。"""
import time


def _now():
    return int(time.time() * 1000)


def test_push_then_pull_incremental(client, headers):
    t1 = _now()
    # push 一条 reminder
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "reminders": {"upsert": [{"clientId": "1:提醒A", "updatedAt": t1,
                                   "title": "提醒A", "repeat": "不重复", "repeatIndex": 0}]}}})
    assert r.status_code == 200, r.text
    res = r.json()["data"]["categories"]["reminders"]["upsert"][0]
    assert res["status"] == "accepted"
    cloud_id = res["cloudId"]

    # pull since=0 应返回这条
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"reminders": {"since": 0}}})
    ups = r.json()["data"]["categories"]["reminders"]["upsert"]
    assert len(ups) == 1
    assert ups[0]["cloudId"] == cloud_id
    assert ups[0]["id"] == 1
    cursor = r.json()["data"]["categories"]["reminders"]["cursor"]

    # pull since=cursor 应为空（增量）
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"reminders": {"since": cursor}}})
    assert r.json()["data"]["categories"]["reminders"]["upsert"] == []


def test_conflict_newer_wins(client, headers):
    t1 = _now()
    t2 = t1 + 1000
    t3 = t1 + 500  # 比云端 t2 旧
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": t1, "name": "张三", "role": "户主"}]}}})
    # 云端更新到 t2
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": t2, "name": "张三", "role": "户主"}]}}})
    assert r.json()["data"]["categories"]["members"]["upsert"][0]["status"] == "accepted"

    # App 拿 t3（< t2）推，应 conflict 返回云端值（role 仍是户主）
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": t3, "name": "张三", "role": "家属"}]}}})
    item = r.json()["data"]["categories"]["members"]["upsert"][0]
    assert item["status"] == "conflict"
    assert item["data"]["role"] == "户主"


def test_conflict_equal_cloud_priority(client, headers):
    t = _now()
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "李四", "updatedAt": t, "name": "李四", "role": "户主"}]}}})
    # 相等时间戳：云端优先，应 conflict，role 不改为「家属」
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "李四", "updatedAt": t, "name": "李四", "role": "家属"}]}}})
    item = r.json()["data"]["categories"]["members"]["upsert"][0]
    assert item["status"] == "conflict"
    assert item["data"]["role"] == "户主"


def test_delete_tombstone_sync(client, headers):
    t1 = _now()
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "bills": {"upsert": [{"clientId": "电费", "updatedAt": t1, "name": "电费", "day": 15}]}}})
    # 删除
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "bills": {"deleted": [{"clientId": "电费"}]}}})
    d = r.json()["data"]["categories"]["bills"]["deleted"][0]
    assert d["status"] == "accepted"
    assert d["clientId"] == "电费"  # 回显 clientId，客户端据此精确清墓碑
    assert d["deletedAt"]  # 回显删除时间

    # pull 应返回 deleted
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"bills": {"since": 0}}})
    cat = r.json()["data"]["categories"]["bills"]
    assert cat["deleted"], "应返回墓碑"
    assert cat["upsert"] == []


def test_settings_not_synced(client, headers):
    """设置 settings 不参与同步：push/pull 安全忽略，但 Web 端 settings 读写仍可用。"""
    t = _now()
    # Web 端写 setting
    client.put("/api/v1/settings", headers=headers, json={"upcomingMode": 1})

    # push settings（旧 App 行为）：不 500，且不改变 settings
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "settings": {"upsert": [{"upcomingMode": {"value": 0, "updatedAt": t}}]}}})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["categories"]["settings"]["upsert"] == []  # 不再处理 settings
    r = client.get("/api/v1/settings", headers=headers)
    assert r.json()["data"]["upcomingMode"] == 1  # 未被同步覆盖

    # pull settings：返回空
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"settings": {"since": 0}}})
    assert r.status_code == 200
    assert r.json()["data"]["categories"]["settings"]["upsert"] == []

    # status 不含 settings
    r = client.get("/api/v1/sync/status", headers=headers)
    assert "settings" not in r.json()["data"]


def test_pull_returns_cloud_id_for_reminder(client, headers):
    t = _now()
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "reminders": {"upsert": [{"clientId": "9:提醒B", "updatedAt": t, "title": "提醒B", "repeatIndex": 0}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"reminders": {"since": 0}}})
    ups = r.json()["data"]["categories"]["reminders"]["upsert"]
    assert ups[0]["id"] == 9
    assert ups[0]["cloudId"]
    assert ups[0]["cloudId"] != 9


def test_rename_keeps_same_record_by_cloudid(client, headers):
    """改名（业务键变）后，带 cloudId push 应就地更新同一条，client_id 不变。"""
    t1 = _now()
    t2 = t1 + 1000
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "李建国", "updatedAt": t1, "name": "李建国", "role": "户主"}]}}})
    cloud_id = r.json()["data"]["categories"]["members"]["upsert"][0]["cloudId"]

    # 改名：带 cloudId + 新 clientId + 新 name
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"cloudId": cloud_id, "clientId": "李建国Web改",
                                 "updatedAt": t2, "name": "李建国Web改", "role": "户主"}]}}})
    assert r.json()["data"]["categories"]["members"]["upsert"][0]["status"] == "accepted"

    r = client.get("/api/v1/members", headers=headers)
    rows = r.json()["data"]
    assert len(rows) == 1  # 就地更新，不新增
    assert rows[0]["name"] == "李建国Web改"
    assert rows[0]["clientId"] == "李建国"  # 身份标识不变
    assert rows[0]["cloudId"] == cloud_id


def test_notes_sync_identity_by_uid(client, headers):
    """notes 身份走 uid（clientId），改名（title 变）后按 cloudId 就地更新、client_id 不变。"""
    t1 = _now()
    t2 = t1 + 1000
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "notes": {"upsert": [{"clientId": "uid-abc", "updatedAt": t1, "title": "笔记A", "body": "x"}]}}})
    cloud_id = r.json()["data"]["categories"]["notes"]["upsert"][0]["cloudId"]

    # 改名：clientId 仍是 uid-abc（uid 不可变），title 变
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "notes": {"upsert": [{"cloudId": cloud_id, "clientId": "uid-abc",
                               "updatedAt": t2, "title": "笔记A改名", "body": "x"}]}}})
    assert r.json()["data"]["categories"]["notes"]["upsert"][0]["status"] == "accepted"

    r = client.get("/api/v1/notes", headers=headers)
    rows = r.json()["data"]
    assert len(rows) == 1
    assert rows[0]["title"] == "笔记A改名"
    assert rows[0]["clientId"] == "uid-abc"  # uid 不变
    assert rows[0]["cloudId"] == cloud_id


def test_empty_db_first_push_property(client, headers):
    """空库首次 push property 不应 500（updated_at default 未 flush 为 None），应 accepted 并落库。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "property": {"upsert": [{"name": "阳光小区", "area": "120", "updatedAt": t}]}}})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["categories"]["property"]["upsert"][0]["status"] == "accepted"
    r = client.get("/api/v1/property", headers=headers)
    assert r.json()["data"]["name"] == "阳光小区"


def test_me_not_synced(client, headers):
    """昵称 me 不参与同步：push/pull 安全忽略，但 Web 端 me 读写仍可用。"""
    t = _now()
    # Web 端设昵称（me 表有数据）
    client.put("/api/v1/me", headers=headers, json={"name": "本机昵称"})

    # 旧 App push me：不 500，且不改变 me 数据
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "me": {"upsert": [{"name": "云端不该写入的昵称", "updatedAt": t}]}}})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["categories"]["me"]["upsert"] == []  # 不再处理 me
    r = client.get("/api/v1/me", headers=headers)
    assert r.json()["data"]["name"] == "本机昵称"  # 未被同步覆盖

    # pull me：返回空 upsert
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"me": {"since": 0}}})
    assert r.status_code == 200
    assert r.json()["data"]["categories"]["me"]["upsert"] == []

    # status 不含 me 游标
    r = client.get("/api/v1/sync/status", headers=headers)
    assert "me" not in r.json()["data"]


def test_cursor_not_missed_by_old_timestamp(client, headers):
    """P1-2：更旧时间戳的记录不会被游标漏掉（服务端 seq 与客户端时间戳无关）。"""
    t = _now()
    t_old = t - 100000
    # A push 记录（时间戳 t）
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "爸爸", "updatedAt": t, "name": "爸爸"}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": 0}}})
    cursor = r.json()["data"]["categories"]["members"]["cursor"]
    assert cursor > 0
    # B push 更旧时间戳的记录
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "妈妈", "updatedAt": t_old, "name": "妈妈"}]}}})
    # A pull since=cursor：能拉到妈妈的记录
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": cursor}}})
    names = [u["name"] for u in r.json()["data"]["categories"]["members"]["upsert"]]
    assert "妈妈" in names


def test_cursor_not_frozen_by_future_timestamp(client, headers):
    """P1-2：未来时间戳被钳制，不会冻结增量同步（用非零 cursor 复验，旧实现必失败）。"""
    t_future = _now() + 10 ** 12
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "bills": {"upsert": [{"clientId": "水费", "updatedAt": t_future, "name": "水费"}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"bills": {"since": 0}}})
    cursor = r.json()["data"]["categories"]["bills"]["cursor"]
    assert cursor > 0
    # 未来时间戳之后，正常时间戳的记录仍能拉到（游标不被冻结）
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "bills": {"upsert": [{"clientId": "电费", "updatedAt": _now(), "name": "电费"}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"bills": {"since": cursor}}})
    names = [u["name"] for u in r.json()["data"]["categories"]["bills"]["upsert"]]
    assert "电费" in names


def test_old_timestamp_cursor_normalized(client, headers):
    """P1-②：旧 App 游标是毫秒时间戳（~1.7e12），pull since 远大于 seq 应按 0 全量处理。

    用未来时间戳作 since：旧实现（updated_at > since）恒空必红，新实现归一按 0 拉到。
    """
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": _now(), "name": "张三"}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={
        "categories": {"members": {"since": _now() + 10 ** 12}}})
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert any(u["name"] == "张三" for u in ups)


def test_web_crud_advances_seq(client, headers):
    """P1-①：Web create/update/delete 都推进 seq（直接查库断言 seq>0 且递增）。"""
    from app.database import SessionLocal
    from app import models

    def seq_of(mid):
        db = SessionLocal()
        try:
            row = db.query(models.Member).filter(models.Member.id == mid).first()
            return row.seq if row else None
        finally:
            db.close()

    # Web create
    r = client.post("/api/v1/members", headers=headers, json={"name": "Web新建", "role": "户主"})
    assert r.status_code == 200
    mid = r.json()["data"]["cloudId"]
    s1 = seq_of(mid)
    assert s1 and s1 > 0  # create 推进 seq

    # Web update：seq 增加
    client.put(f"/api/v1/members/{mid}", headers=headers, json={"name": "Web改"})
    s2 = seq_of(mid)
    assert s2 > s1

    # Web delete：seq 再增加
    client.delete(f"/api/v1/members/{mid}", headers=headers)
    s3 = seq_of(mid)
    assert s3 > s2

    # pull 能拉到墓碑（seq 推进后 App 可见）
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": 0}}})
    assert any(d["cloudId"] == mid for d in r.json()["data"]["categories"]["members"]["deleted"])


def test_get_property_no_side_effect_then_push(client, headers):
    """P1-3：GET /property 不落盘；首次 push 旧房产 accepted 而非 conflict 死锁。"""
    # GET 不落盘（空对象，updatedAt=0）
    r = client.get("/api/v1/property", headers=headers)
    assert r.json()["data"]["updatedAt"] == 0

    # 首次 push 旧时间戳房产：应 accepted（不是 conflict）
    t_old = 1000
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "property": {"upsert": [{"name": "阳光小区", "area": "120", "updatedAt": t_old}]}}})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["categories"]["property"]["upsert"][0]["status"] == "accepted"

    # 数据落库
    r = client.get("/api/v1/property", headers=headers)
    assert r.json()["data"]["name"] == "阳光小区"


def test_property_push_missing_updated_at(client, headers):
    """P1-3：property push 缺 updatedAt 按服务端时刻处理，不 0>=0 conflict。"""
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "property": {"upsert": [{"name": "阳光小区"}]}}})
    assert r.status_code == 200, r.text
    assert r.json()["data"]["categories"]["property"]["upsert"][0]["status"] == "accepted"


def test_put_property_advances_seq(client, headers):
    """P2-2：Web put_property 推进 seq（直接查库断言 seq>0）。"""
    from app.database import SessionLocal
    from app import models

    client.put("/api/v1/property", headers=headers, json={"name": "Web房产"})
    db = SessionLocal()
    try:
        p = db.query(models.Property).first()
        assert p.seq > 0  # put_property 推进 seq
    finally:
        db.close()
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"property": {"since": 0}}})
    assert r.json()["data"]["categories"]["property"]["cursor"] > 0
    assert r.json()["data"]["categories"]["property"]["upsert"][0]["name"] == "Web房产"


def test_future_updated_at_clamped(client, headers):
    """P2-②：未来 updated_at 被钳到服务端时刻，落库不是未来值。"""
    t_future = _now() + 10 ** 12
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": t_future, "name": "张三"}]}}})
    r = client.get("/api/v1/members", headers=headers)
    row = r.json()["data"][0]
    assert row["updatedAt"] < t_future  # 被钳制，不是未来值
    assert row["updatedAt"] > 0


def test_existing_record_zero_updated_at_not_override(client, headers):
    """P2-3：已存在记录收到 updatedAt=0 不得当最新覆盖（防 SPOOF）。"""
    t = _now()
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": t, "name": "张三", "note": "旧备注"}]}}})
    # 已存在记录缺时间戳 push：应 conflict，云端 note 不变
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": 0, "name": "张三", "note": "恶意覆盖"}]}}})
    assert r.json()["data"]["categories"]["members"]["upsert"][0]["status"] == "conflict"
    r = client.get("/api/v1/members", headers=headers)
    assert r.json()["data"][0]["note"] == "旧备注"


def test_pull_since_invalid_returns_400(client, headers):
    """P2-4：pull 的 since 为 null/字符串时返回 400 而非 500。"""
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": None}}})
    assert r.status_code == 400
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": "abc"}}})
    assert r.status_code == 400


# ---- P1-2：push 毒丸逐条隔离 ----

def test_push_bad_record_does_not_poison_batch(client, headers):
    """一条 fields=null 坏记录不拖垮整批：好记录落库，坏记录进 errors[]。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好记录", "updatedAt": t, "name": "好记录", "role": "户主"},
            {"clientId": "坏记录", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200, r.text
    data = r.json()["data"]
    # 好记录落库、坏记录不落
    r = client.get("/api/v1/members", headers=headers)
    names = [m["name"] for m in r.json()["data"]]
    assert "好记录" in names
    assert "坏记录" not in names
    # errors[] 带类别/身份/原因
    errs = data.get("errors", [])
    assert any(e["category"] == "members" and e["clientId"] == "坏记录" for e in errs)
    # per-record status=error
    ups = data["categories"]["members"]["upsert"]
    assert any(u.get("status") == "error" and u.get("clientId") == "坏记录" for u in ups)


def test_push_empty_name_twice_no_permanent_500(client, headers):
    """空姓名重复 push 不再永久 500：逐条隔离为 error，重试同样 200。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "", "updatedAt": t, "name": ""},
            {"clientId": "", "updatedAt": t, "name": ""},
        ]}}})
    assert r.status_code == 200, r.text
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert all(u.get("status") == "error" for u in ups)
    # 重试同样不 500
    r2 = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "", "updatedAt": t, "name": ""}]}}})
    assert r2.status_code == 200, r2.text


def test_push_updated_at_non_numeric_no_500(client, headers):
    """updatedAt 非数值 → 单条 error（稳定短原因），不 500。"""
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": "abc", "name": "张三"}]}}})
    assert r.status_code == 200, r.text
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert ups[0]["status"] == "error"
    assert ups[0]["reason"] == "字段格式不合法"


def test_push_cross_category_bad_record_isolated(client, headers):
    """跨类别：一条 notes 坏记录不连累 members。"""
    t = _now()
    pr = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "妈妈", "updatedAt": t, "name": "妈妈"}]},
        "notes": {"upsert": [{"clientId": "uid-x", "updatedAt": t, "fields": None}]},
    }})
    assert pr.status_code == 200, pr.text
    r = client.get("/api/v1/members", headers=headers)
    assert any(m["name"] == "妈妈" for m in r.json()["data"])
    assert pr.json()["data"]["categories"]["notes"]["upsert"][0]["status"] == "error"


def test_pull_runs_after_partial_push_failure(client, headers):
    """push 部分失败后 pull 照常返回好记录。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好", "updatedAt": t, "name": "好"},
            {"clientId": "坏", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": 0}}})
    assert r.status_code == 200
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert any(u["name"] == "好" for u in ups)


# ---- P2：入口校验 + client_id 唯一 ----

def test_push_upsert_not_list_400(client, headers):
    """upsert 传字符串 → 400 而非 500。"""
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": "abc"}}})
    assert r.status_code == 400


def test_push_categories_not_dict_400(client, headers):
    """categories 非对象 → 400 而非 500。"""
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": None})
    assert r.status_code == 400


def test_notes_client_id_unique_index_enforced(client, headers):
    """P2-5：notes.client_id 唯一部分索引存在，同 client_id 直插被拒。"""
    import pytest
    from sqlalchemy import text
    from sqlalchemy.exc import IntegrityError
    from app.database import SessionLocal, engine
    from app import models

    with engine.connect() as conn:
        names = [r[1] for r in conn.execute(text("PRAGMA index_list('notes')")).fetchall()]
    assert "ux_notes_client_id" in names

    db = SessionLocal()
    try:
        db.add(models.Note(title="a", body="x", client_id="dup-uid", updated_at=1))
        db.commit()
        db.add(models.Note(title="b", body="y", client_id="dup-uid", updated_at=2))
        with pytest.raises(IntegrityError):
            db.commit()
        db.rollback()
    finally:
        db.close()


# ---- P1-A / P1-B：errors[] 契约 + 删除失败非 2xx ----

def test_errors_structure_has_op_and_top_level(client, headers):
    """P1-A：errors[] 每条含 op；顶层 errors_count / partial。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好", "updatedAt": t, "name": "好"},
            {"clientId": "坏", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["errors_count"] == 1
    assert body["partial"] is True
    errs = body["data"]["errors"]
    assert errs[0]["op"] == "upsert"
    assert errs[0]["category"] == "members"
    assert errs[0]["clientId"] == "坏"
    assert "reason" in errs[0]


def test_push_deleted_failure_returns_non_2xx(client, headers):
    """P1-B：deleted 任一失败 → 409（非 2xx），已完成部分已提交，App 保留墓碑重试。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {
            "upsert": [{"clientId": "好记录", "updatedAt": t, "name": "好记录"}],
            "deleted": ["bad-record"],
        }}})
    assert r.status_code == 409, r.text
    body = r.json()
    # 已完成部分（好记录）已提交
    r2 = client.get("/api/v1/members", headers=headers)
    assert any(m["name"] == "好记录" for m in r2.json()["data"])
    # errors 带 op=delete + 顶层 errors_count/partial
    assert body["errors_count"] >= 1
    assert body["partial"] is True
    assert any(e["op"] == "delete" for e in body["data"]["errors"])


def test_push_upsert_partial_still_200(client, headers):
    """P1-B 对照：仅 upsert 坏记录（无 delete 失败）仍 200 + errors。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好", "updatedAt": t, "name": "好"},
            {"clientId": "坏", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200, r.text
    assert r.json()["partial"] is True
    assert r.json()["errors_count"] == 1


# ---- A1 / A2：reason 脱敏 + errorsCount/errors_count + code 语义 ----

def test_full_success_code_zero_and_errors_count(client, headers):
    """A2：全成功 code=0、errorsCount=0、errors_count 别名=0、partial=false。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "好", "updatedAt": t, "name": "好"}]}}})
    assert r.status_code == 200
    b = r.json()
    assert b["code"] == 0
    assert b["errorsCount"] == 0
    assert b["errors_count"] == 0  # 兼容别名
    assert b["partial"] is False


def test_partial_upsert_code_nonzero_and_alias(client, headers):
    """A2：部分成功 code=1002（非 0）、errorsCount/errors_count 一致。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好", "updatedAt": t, "name": "好"},
            {"clientId": "坏", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200
    b = r.json()
    assert b["code"] == 1002
    assert b["partial"] is True
    assert b["errorsCount"] == 1
    assert b["errors_count"] == 1  # 兼容别名
    assert b["data"]["errors"][0]["reason"] == "字段格式不合法"


def test_empty_name_reason_missing(client, headers):
    """A1：空姓名 reason=必填字段缺失。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "", "updatedAt": t, "name": ""}]}}})
    assert r.status_code == 200
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert ups[0]["reason"] == "必填字段缺失"


def test_reason_does_not_leak_sqlalchemy(client, headers):
    """A1：reason 不暴露 SQLAlchemy 异常原文/表名列名。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "坏", "updatedAt": t, "fields": None},
            {"clientId": "空", "updatedAt": t, "name": ""},
        ]}}})
    assert r.status_code == 200
    errs = r.json()["data"]["errors"]
    for e in errs:
        assert "sqlalchemy" not in e["reason"].lower()
        assert "constraint" not in e["reason"].lower()
        assert "members" not in e["reason"]


# ---- C1：批次原子性 ----

def test_batch_atomic_on_entry_400(client, headers):
    """C1（信封校验前置）：后置类别的 upsert 非数组 → 400，前序类别也不落库。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "原子-好", "updatedAt": t, "name": "原子-好"}]},
        "notes": {"upsert": "abc"},  # 非数组 → 400
    }})
    assert r.status_code == 400
    # 前序 members 记录不应落库
    r2 = client.get("/api/v1/members", headers=headers)
    assert not any(m["name"] == "原子-好" for m in r2.json()["data"])


def test_malformed_envelope_deleted_not_list_no_write(client, headers):
    """信封校验前置：deleted 非数组 → 400，同批 upsert 不落库。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {
            "upsert": [{"clientId": "删-好", "updatedAt": t, "name": "删-好"}],
            "deleted": "not-a-list",
        }}})
    assert r.status_code == 400
    r2 = client.get("/api/v1/members", headers=headers)
    assert not any(m["name"] == "删-好" for m in r2.json()["data"])


def test_malformed_envelope_payload_not_dict_no_write(client, headers):
    """信封校验前置：类别载荷非对象 → 400，同批其它类别不落库。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "载-好", "updatedAt": t, "name": "载-好"}]},
        "notes": "not-a-dict",
    }})
    assert r.status_code == 400
    r2 = client.get("/api/v1/members", headers=headers)
    assert not any(m["name"] == "载-好" for m in r2.json()["data"])


def test_normal_batch_still_partial_isolated(client, headers):
    """信封合法 + 业务级坏记录：仍 200 + errors（逐条隔离不被改成整批回滚）。"""
    t = _now()
    r = client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [
            {"clientId": "好", "updatedAt": t, "name": "好"},
            {"clientId": "坏", "updatedAt": t, "fields": None},
        ]}}})
    assert r.status_code == 200
    b = r.json()
    assert b["code"] == 1002
    assert b["errorsCount"] == 1
    r2 = client.get("/api/v1/members", headers=headers)
    assert any(m["name"] == "好" for m in r2.json()["data"])
    assert not any(m["name"] == "坏" for m in r2.json()["data"])


def test_member_medical_roundtrip(client, headers):
    """members 同步带 medical：push 后 pull 原样返回。"""
    medical = '{"v":1,"blood":"O","allergies":"青霉素过敏","conditions":"","medications":"","surgeries":"","family":"","note":""}'
    client.post("/api/v1/sync/push", headers=headers, json={"categories": {
        "members": {"upsert": [{"clientId": "张三", "updatedAt": _now(), "name": "张三", "medical": medical}]}}})
    r = client.post("/api/v1/sync/pull", headers=headers, json={"categories": {"members": {"since": 0}}})
    ups = r.json()["data"]["categories"]["members"]["upsert"]
    assert any(u["medical"] == medical for u in ups)
