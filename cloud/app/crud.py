"""各类别 REST CRUD + 单对象（property/me）+ settings + updates 只读。

通用类别走 CATEGORIES 工厂；property/me/settings/updates 单独处理。
删除统一软删除（写 deleted_at），触发 updated_at。
"""
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from . import models
from .catalog import CATEGORIES, apply_fields, find_by_business_key, serialize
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


def _require_business_key(spec, body: dict, required: bool = False):
    """业务唯一键（name）必须是非空白字符串，否则 400（P2-B：空白名不 500、不落脏数据）。"""
    if not spec.business_key:
        return
    if spec.business_key not in body:
        if required:
            raise HTTPException(status_code=400, detail=f"{spec.business_key} 不能为空")
        return
    val = body[spec.business_key]
    if val is None or (isinstance(val, str) and val.strip() == ""):
        raise HTTPException(status_code=400, detail=f"{spec.business_key} 不能为空")


def build_crud(spec):
    Model = spec.model

    def list_(db: Session = Depends(get_db), user=Depends(get_current_user),
              include_deleted: bool = Query(False)):
        q = db.query(Model)
        if not include_deleted:
            q = q.filter(Model.deleted_at.is_(None))
        q = q.order_by(Model.updated_at.desc())
        return {"code": 0, "data": [serialize(spec, o) for o in q.all()]}

    def _revive(db, obj, body, user):
        """复活墓碑：保留同一行（id），按新内容覆盖，清 deleted_at，推进 seq。

        D1：按新业务键重算 client_id（keep_client_id=False），避免改名→删除→重建后
        身份与名字错位；旧设备若仍按旧 clientId 推送，会以旧身份新建一条记录。
        """
        apply_fields(spec, obj, body, keep_client_id=False)
        obj.deleted_at = None
        obj.updated_at = now_ms()
        touch_seq(db, obj)
        db.commit()
        db.refresh(obj)
        _log(db, user.username, f"新增{spec.key}:{getattr(obj, 'name', getattr(obj, 'title', obj.id))}")
        db.commit()
        return {"code": 0, "data": serialize(spec, obj)}

    def create(body: dict, db: Session = Depends(get_db), user=Depends(get_current_user)):
        # P2-B：业务唯一键必须是非空白字符串
        _require_business_key(spec, body, required=True)
        # P1-1：创建前先按业务唯一键查同名——活动记录 409，墓碑复活，绝不 500
        active, tomb = find_by_business_key(spec, db, body)
        if active is not None:
            raise HTTPException(status_code=409, detail=f"已存在同名{spec.key}，请勿重复创建")
        if tomb is not None:
            return _revive(db, tomb, body, user)
        obj = Model()
        apply_fields(spec, obj, body)
        obj.updated_at = now_ms()
        touch_seq(db, obj)  # 推进服务端游标
        db.add(obj)
        try:
            db.commit()
        except IntegrityError:
            # 并发竞争兜底：另一请求已插入同名，回查后复活或 409
            db.rollback()
            active, tomb = find_by_business_key(spec, db, body)
            if active is not None:
                raise HTTPException(status_code=409, detail=f"已存在同名{spec.key}，请勿重复创建")
            if tomb is not None:
                return _revive(db, tomb, body, user)
            raise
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
        # P2-B：改名必须是非空白字符串
        _require_business_key(spec, body)
        # P1-1：改名撞名（活动或墓碑）→ 409，绝不 500
        if spec.business_key and spec.business_key in body:
            active, tomb = find_by_business_key(spec, db, body, exclude_id=id)
            if active is not None or tomb is not None:
                raise HTTPException(status_code=409, detail=f"已存在同名{spec.key}（含已删除），请换一个名字")
        # 更新时保持 client_id 不变（身份标识，业务字段改名不换身份）
        apply_fields(spec, obj, body, keep_client_id=True)
        obj.updated_at = now_ms()
        obj.deleted_at = None
        touch_seq(db, obj)  # 推进服务端游标
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            active, tomb = find_by_business_key(spec, db, body, exclude_id=id)
            if active is not None or tomb is not None:
                raise HTTPException(status_code=409, detail=f"已存在同名{spec.key}（含已删除），请换一个名字")
            raise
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
