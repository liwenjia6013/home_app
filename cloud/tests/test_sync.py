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
