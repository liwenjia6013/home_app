"""Pydantic 请求/响应模型。"""
from typing import Any, Optional

from pydantic import BaseModel


# ---- 认证 ----
class LoginRequest(BaseModel):
    username: str
    password: str


class TokenResponse(BaseModel):
    token: str
    username: str


# ---- 通用 ----
class Message(BaseModel):
    code: int = 0
    message: str = "ok"
    data: Any = None


# ---- 同步协议（§4.6）----
class PullCategory(BaseModel):
    since: int = 0
    cursor: Optional[str] = None


class PushRecord(BaseModel):
    client_id: Optional[str] = None
    cloud_id: Optional[str] = None
    updated_at: int = 0
    fields: dict = {}


class PushCategory(BaseModel):
    upsert: list[dict] = []
    deleted: list[dict] = []


class SyncResult(BaseModel):
    categories: dict = {}
