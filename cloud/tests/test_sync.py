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
