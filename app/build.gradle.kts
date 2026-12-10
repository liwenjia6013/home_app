import java.util.Properties

plugins {
    id("com.android.application")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// 版本号规则：versionCode = major*10000 + minor*100 + patch，由 versionName 推导，避免两者走偏。
// 2.21.0 → 22100。改 versionName 后不用再手改 versionCode（规则见 README「构建」）。
val appVersionName = "2.21.0"
val appVersionCode = appVersionName.split('.').let { parts ->
    require(parts.size == 3) { "versionName 必须是 major.minor.patch，当前为 $appVersionName" }
    parts[0].toInt() * 10000 + parts[1].toInt() * 100 + parts[2].toInt()
}

android {
    namespace = "com.home.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.home.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        create("release") {
            val store = localProps.getProperty("release.storeFile")
            if (store != null) {
                storeFile = rootProject.file(store)
                storePassword = localProps.getProperty("release.storePassword")
                keyAlias = localProps.getProperty("release.keyAlias")
                keyPassword = localProps.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (localProps.getProperty("release.storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    lint {
        // 恢复 release 构建的 lint 检查（之前被关掉了，问题没人看），但不阻断构建
        checkReleaseBuilds = true
        abortOnError = false
        // 只放行自绘相关的可解释告警，其他一律照常报（理由见 README「构建」）
        disable += listOf(
            // 自绘控件统一在 onTouchEvent 里判定点击，不走 setOnClickListener
            "ClickableViewAccessibility",
            // 颜色/背景均由 Ui 里自建的 Paint / ShapeDrawable 控制，不使用 drawable 资源
            "UseCompatLoadingForDrawables"
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
