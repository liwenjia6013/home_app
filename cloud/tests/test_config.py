"""启动配置校验测试（P1-1）：拒绝默认/空凭据。"""
import pytest


def test_validate_config_rejects_defaults(monkeypatch):
    from app import config

    # 缺省密钥
    monkeypatch.setattr(config, "SECRET_KEY", "")
    monkeypatch.setattr(config, "INITIAL_PASSWORD", "strongpass123")
    with pytest.raises(RuntimeError):
        config.validate_config()

    # 占位密钥
    monkeypatch.setattr(config, "SECRET_KEY", "dev-secret-key-change-me")
    with pytest.raises(RuntimeError):
        config.validate_config()

    # 空密码
    monkeypatch.setattr(config, "SECRET_KEY", "a" * 40)
    monkeypatch.setattr(config, "INITIAL_PASSWORD", "")
    with pytest.raises(RuntimeError):
        config.validate_config()

    # 短密码
    monkeypatch.setattr(config, "INITIAL_PASSWORD", "123")
    with pytest.raises(RuntimeError):
        config.validate_config()


def test_validate_config_passes_valid(monkeypatch):
    from app import config
    monkeypatch.setattr(config, "SECRET_KEY", "a" * 40)
    monkeypatch.setattr(config, "INITIAL_PASSWORD", "strongpass123")
    config.validate_config()  # 不抛异常
