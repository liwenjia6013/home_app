"""认证路由。"""
from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.orm import Session

from . import config, schemas
from .database import get_db
from .deps import get_current_user
from .models import User
from .security import (create_token, hash_password, is_locked, lock_remaining,
                       record_failure, reset_failures, verify_password)

router = APIRouter(prefix="/auth", tags=["auth"])


def _client_ip(request: Request) -> str:
    return request.client.host if request.client else "unknown"


@router.post("/login", response_model=schemas.TokenResponse)
def login(body: schemas.LoginRequest, request: Request, db: Session = Depends(get_db)):
    ip = _client_ip(request)
    if is_locked(body.username, ip):
        raise HTTPException(status_code=429, detail=f"尝试过多，请 {lock_remaining(body.username, ip)} 秒后再试")
    user = db.query(User).filter(User.username == body.username).first()
    if user is None or not verify_password(body.password, user.password_hash):
        record_failure(body.username, ip)
        raise HTTPException(status_code=401, detail="账号或密码错误")
    reset_failures(body.username, ip)
    token = create_token(user.username, user.id)
    return schemas.TokenResponse(token=token, username=user.username)


@router.post("/change-password")
def change_password(body: dict, request: Request, db: Session = Depends(get_db),
                    user: User = Depends(get_current_user)):
    old = body.get("oldPassword", "")
    new = body.get("newPassword", "")
    if not verify_password(old, user.password_hash):
        raise HTTPException(status_code=400, detail="旧密码错误")
    if len(new) < 6:
        raise HTTPException(status_code=400, detail="新密码至少 6 位")
    user.password_hash = hash_password(new)
    db.commit()
    return {"code": 0, "message": "密码已修改"}


@router.get("/me")
def me(user: User = Depends(get_current_user)):
    return {"username": user.username}
