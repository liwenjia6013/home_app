"""数据模型测试：建表、通用列、序列化映射。"""
from app import catalog, models
from app.database import SessionLocal


def test_admin_initialized():
    db = SessionLocal()
    u = db.query(models.User).filter(models.User.username == "admin").first()
    assert u is not None
    assert u.password_hash != "test123"  # 不落明文
    db.close()


def test_categories_registered():
    keys = set(catalog.CATEGORIES.keys())
    assert keys == {"members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards"}


def test_member_serialize_id_is_id_no():
    spec = catalog.CATEGORIES["members"]
    m = models.Member(name="张三", role="户主", id_no="110101199001011234",
                      phones=["13812345678"], updated_at=100)
    m.id = "uuid-123"  # 模拟已落库的主键
    d = catalog.serialize(spec, m)
    assert d["name"] == "张三"
    assert d["id"] == "110101199001011234"  # family.json 的 id = 身份证号
    assert d["cloudId"] == "uuid-123"  # 云端主键是 uuid
    assert d["updatedAt"] == 100


def test_reminder_client_id_local_id():
    spec = catalog.CATEGORIES["reminders"]
    r = models.Reminder(client_id="7:生日提醒 · 妈妈", title="生日提醒 · 妈妈", updated_at=100)
    d = catalog.serialize(spec, r)
    assert d["id"] == 7  # 本地自增 id 从 client_id 前缀解出
    assert d["cloudId"] != 7
    assert d["clientId"] == "7:生日提醒 · 妈妈"


def test_reminder_make_client_id():
    spec = catalog.CATEGORIES["reminders"]
    cid = catalog.make_client_id(spec, {"id": 7, "title": "标题"})
    assert cid == "7:标题"


def test_doc_id_from_client():
    spec = catalog.CATEGORIES["contracts"]
    c = models.Contract(client_id="abc12345", name="合同A", updated_at=100)
    d = catalog.serialize(spec, c)
    assert d["id"] == "abc12345"
