"""认证安全：Argon2id 密码哈希、JWT、登录限流。"""
import time
from collections import defaultdict, deque

import jwt
from argon2 import PasswordHasher
from argon2.exceptions import VerifyMismatchError

from . import config

_ph = PasswordHasher()  # argon2-cffi 默认 Argon2id


def hash_password(plain: str) -> str:
    return _ph.hash(plain)


def verify_password(plain: str, hashed: str) -> bool:
    try:
        return _ph.verify(hashed, plain)
    except (VerifyMismatchError, Exception):
        return False


def create_token(username: str, user_id: str) -> str:
    payload = {
        "sub": user_id,
        "username": username,
        "exp": int(time.time()) + config.TOKEN_TTL_SECONDS,
    }
    return jwt.encode(payload, config.SECRET_KEY, algorithm=config.JWT_ALG)


def decode_token(token: str):
    """校验并返回 payload；无效返回 None。"""
    try:
        return jwt.decode(token, config.SECRET_KEY, algorithms=[config.JWT_ALG])
    except jwt.PyJWTError:
        return None


# ---- 登录限流：按用户名+IP 维度，窗口内失败 N 次锁 M 秒 ----
_failures: dict[str, deque] = defaultdict(deque)
_locked_until: dict[str, float] = {}


def _key(username: str, ip: str) -> str:
    return f"{username}|{ip}"


def is_locked(username: str, ip: str) -> bool:
    until = _locked_until.get(_key(username, ip), 0)
    return until > time.time()


def lock_remaining(username: str, ip: str) -> int:
    return max(0, int(_locked_until.get(_key(username, ip), 0) - time.time()))


def record_failure(username: str, ip: str):
    k = _key(username, ip)
    now = time.time()
    dq = _failures[k]
    dq.append(now)
    while dq and dq[0] < now - config.LOGIN_WINDOW_SECONDS:
        dq.popleft()
    if len(dq) >= config.LOGIN_MAX_ATTEMPTS:
        _locked_until[k] = now + config.LOGIN_LOCKOUT_SECONDS


def reset_failures(username: str, ip: str):
    _failures.pop(_key(username, ip), None)
    _locked_until.pop(_key(username, ip), None)
