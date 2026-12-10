"""各类别 REST CRUD + 单对象（property/me）+ settings + updates 只读。

通用类别走 CATEGORIES 工厂；property/me/settings/updates 单独处理。
删除统一软删除（写 deleted_at），触发 updated_at。
"""
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session

from . import models
from .catalog import CATEGORIES, apply_fields, serialize
from .database import get_db
from .deps import get_current_user
from .seq import touch_seq

router = APIRouter(tags=["crud"])


def now_ms() -> int:
    return int(datetime.now(timezone.utc).timestamp() * 1000)


def _log(db: Session, who: str, what: str):
    import time as _t
    db.add(models.UpdateLog(who=who, what=what,
                            when=datetime.now().strftime("%m月%d日 %H:%M"),
                            at=now_ms()))
    # 保持上限 30 条
    rows = db.query(models.UpdateLog).order_by(models.UpdateLog.at.desc()).all()
    for extra in rows[30:]:
        db.delete(extra)


def build_crud(spec):
    Model = spec.model

    def list_(db: Session = Depends(get_db), user=Depends(get_current_user),
              include_deleted: bool = Query(False)):
        q = db.query(Model)
        if not include_deleted:
            q = q.filter(Model.deleted_at.is_(None))
        q = q.order_by(Model.updated_at.desc())
        return {"code": 0, "data": [serialize(spec, o) for o in q.all()]}

    def create(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
        obj = Model()
        apply_fields(spec, obj, body)
        obj.updated_at = now_ms()
        touch_seq(db, obj)  # 推进服务端游标
        db.add(obj)
        db.commit()
        db.refresh(obj)
        _log(db, user.username, f"新增{spec.key}:{getattr(obj, 'name', getattr(obj, 'title', obj.id))}")
        db.commit()
        return {"code": 0, "data": serialize(spec, obj)}

    def get_one(id: str, db: Session = Depends(get_db), user=Depends(get_current_user)):
        obj = db.query(Model).filter(Model.id == id).first()
        if obj is None:
            raise HTTPException(status_code=404, detail="记录不存在")
        return {"code": 0, "data": serialize(spec, obj)}

    def update(id: str, body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
        obj = db.query(Model).filter(Model.id == id).first()
        if obj is None:
            raise HTTPException(status_code=404, detail="记录不存在")
        # 更新时保持 client_id 不变（身份标识，业务字段改名不换身份）
        apply_fields(spec, obj, body, keep_client_id=True)
        obj.updated_at = now_ms()
        obj.deleted_at = None
        touch_seq(db, obj)  # 推进服务端游标
        db.commit()
        db.refresh(obj)
        return {"code": 0, "data": serialize(spec, obj)}

    def delete(id: str, db: Session = Depends(get_db), user=Depends(get_current_user)):
        obj = db.query(Model).filter(Model.id == id).first()
        if obj is None:
            raise HTTPException(status_code=404, detail="记录不存在")
        obj.deleted_at = now_ms()
        obj.updated_at = now_ms()
        touch_seq(db, obj)  # 推进服务端游标（让对端拉到墓碑）
        db.commit()
        return {"code": 0, "message": "已删除"}

    return list_, create, get_one, update, delete


# 注册通用类别路由
for _spec in CATEGORIES.values():
    _list, _create, _get, _update, _delete = build_crud(_spec)
    router.get(f"/{_spec.key}", name=f"{_spec.key}_list")(_list)
    router.post(f"/{_spec.key}", name=f"{_spec.key}_create")(_create)
    router.get(f"/{_spec.key}/{{id}}", name=f"{_spec.key}_get")(_get)
    router.put(f"/{_spec.key}/{{id}}", name=f"{_spec.key}_update")(_update)
    router.delete(f"/{_spec.key}/{{id}}", name=f"{_spec.key}_delete")(_delete)


# ---- property（单对象）----
_PROPERTY_FIELDS = ["name", "room", "area", "layout", "address"]


def _property_dict(p: models.Property) -> dict:
    d = {f: getattr(p, f, None) for f in _PROPERTY_FIELDS}
    d["updatedAt"] = p.updated_at
    return d


@router.get("/property")
def get_property(db: Session = Depends(get_db), user=Depends(get_current_user)):
    """只读：无行时返回空对象，不落盘（避免 App 首次推旧房产被判 conflict 死锁）。"""
    p = db.query(models.Property).first()
    if p is None:
        return {"code": 0, "data": {"name": None, "room": None, "area": None,
                                    "layout": None, "address": None, "updatedAt": 0}}
    return {"code": 0, "data": _property_dict(p)}


@router.put("/property")
def put_property(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    p = db.query(models.Property).first()
    if p is None:
        p = models.Property()
        db.add(p)
    for f in _PROPERTY_FIELDS:
        if f in body:
            setattr(p, f, body[f])
    p.updated_at = now_ms()
    touch_seq(db, p)  # 推进服务端游标
    db.commit()
    db.refresh(p)
    return {"code": 0, "data": _property_dict(p)}


# ---- me（昵称，单对象）----
@router.get("/me")
def get_me(db: Session = Depends(get_db), user=Depends(get_current_user)):
    m = db.query(models.Me).first()
    if m is None:
        m = models.Me()
        db.add(m)
        db.commit()
        db.refresh(m)
    return {"code": 0, "data": {"name": m.name, "updatedAt": m.updated_at}}


@router.put("/me")
def put_me(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    m = db.query(models.Me).first()
    if m is None:
        m = models.Me()
        db.add(m)
    if "name" in body:
        m.name = body["name"] or "我"
    m.updated_at = now_ms()
    db.commit()
    db.refresh(m)
    return {"code": 0, "data": {"name": m.name, "updatedAt": m.updated_at}}


# ---- settings（key-value，白名单只同步 upcomingMode，但 Web 端可读全部）----
@router.get("/settings")
def get_settings(db: Session = Depends(get_db), user=Depends(get_current_user)):
    rows = db.query(models.Setting).all()
    return {"code": 0, "data": {r.key: r.value for r in rows}}


@router.get("/settings/{key}")
def get_setting(key: str, db: Session = Depends(get_db), user=Depends(get_current_user)):
    r = db.query(models.Setting).filter(models.Setting.key == key).first()
    return {"code": 0, "data": r.value if r else None}


@router.put("/settings")
def put_settings(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
    for k, v in body.items():
        r = db.query(models.Setting).filter(models.Setting.key == k).first()
        if r is None:
            r = models.Setting(key=k, value=v, updated_at=now_ms())
            db.add(r)
        else:
            r.value = v
            r.updated_at = now_ms()
    db.commit()
    return {"code": 0, "message": "ok"}


# ---- updates（只读）----
@router.get("/updates")
def get_updates(db: Session = Depends(get_db), user=Depends(get_current_user)):
    rows = db.query(models.UpdateLog).order_by(models.UpdateLog.at.desc()).limit(30).all()
    return {"code": 0, "data": [
        {"who": r.who, "what": r.what, "when": r.when, "at": r.at} for r in rows
    ]}
