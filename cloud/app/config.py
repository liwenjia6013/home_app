"""云端服务配置。"""
import os
from pathlib import Path

# 数据与文件根目录（持久卷挂载点；默认项目下 data/）
DATA_DIR = Path(os.environ.get("HOME_CLOUD_DATA", Path(__file__).resolve().parent.parent / "data"))
FILES_DIR = DATA_DIR / "files"
DB_PATH = DATA_DIR / "home-cloud.db"
DATA_DIR.mkdir(parents=True, exist_ok=True)
FILES_DIR.mkdir(parents=True, exist_ok=True)

DATABASE_URL = f"sqlite:///{DB_PATH}"

# JWT 密钥：无默认值；未设置时启动校验会拒绝（NAS 部署安全）
SECRET_KEY = os.environ.get("SECRET_KEY", "")
JWT_ALG = "HS256"
TOKEN_TTL_SECONDS = 30 * 24 * 3600  # 30 天

# 初始化账号
ADMIN_USERNAME = os.environ.get("ADMIN_USERNAME", "admin")
INITIAL_PASSWORD = os.environ.get("INITIAL_PASSWORD", "")  # 无默认；启动校验拒绝空

# 登录限流：每 IP 5 次失败 / 5 分钟锁
LOGIN_MAX_ATTEMPTS = 5
LOGIN_WINDOW_SECONDS = 300
LOGIN_LOCKOUT_SECONDS = 300

# 墓碑保留 90 天
TOMBSTONE_TTL_SECONDS = 90 * 24 * 3600

# 文件上传上限（与 App FileBox.LIMIT 对齐 20MB）
MAX_UPLOAD_BYTES = 20 * 1024 * 1024


def validate_config():
    """启动配置校验：拒绝默认密钥/空密码，避免 NAS 部署成公开口令。

    测试环境（conftest）会先设置 SECRET_KEY / INITIAL_PASSWORD，故能通过。
    """
    errors = []
    if (not SECRET_KEY or len(SECRET_KEY) < 32
            or "change-me" in SECRET_KEY or "please-change" in SECRET_KEY or "dev-secret" in SECRET_KEY):
        errors.append(
            "SECRET_KEY 未设置或长度不足 32 字节，请设置环境变量 SECRET_KEY（>=32 字节随机串，如 "
            "`python3 -c \"import secrets;print(secrets.token_hex(32))\"`）"
        )
    if not INITIAL_PASSWORD or len(INITIAL_PASSWORD) < 6:
        errors.append("INITIAL_PASSWORD 未设置或少于 6 位，请设置环境变量 INITIAL_PASSWORD（强密码）")
    if errors:
        raise RuntimeError(
            "云端服务启动配置校验失败（拒绝以默认/空凭据启动）：\n  - "
            + "\n  - ".join(errors)
            + "\n请参照 .env.example 配置后重启。"
        )
