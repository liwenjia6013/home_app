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

# JWT 密钥：生产用环境变量注入；缺省给一个开发默认值（仅本地测试用）
SECRET_KEY = os.environ.get("SECRET_KEY", "dev-secret-key-change-me")
JWT_ALG = "HS256"
TOKEN_TTL_SECONDS = 30 * 24 * 3600  # 30 天

# 初始化账号
ADMIN_USERNAME = os.environ.get("ADMIN_USERNAME", "admin")
INITIAL_PASSWORD = os.environ.get("INITIAL_PASSWORD", "")

# 登录限流：每 IP 5 次失败 / 5 分钟锁
LOGIN_MAX_ATTEMPTS = 5
LOGIN_WINDOW_SECONDS = 300
LOGIN_LOCKOUT_SECONDS = 300

# 墓碑保留 90 天
TOMBSTONE_TTL_SECONDS = 90 * 24 * 3600

# 文件上传上限（与 App FileBox.LIMIT 对齐 20MB）
MAX_UPLOAD_BYTES = 20 * 1024 * 1024
