import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// App demo tích hợp Tracking SDK 2.0. Code gọi SDK nằm trong DemoApp.kt, MainActivity.kt, DetailActivity.kt và event/.
plugins {
    id("com.android.application")
}

android {
    namespace = "vcc.tracking.demo"
    compileSdk = 37

    defaultConfig {
        applicationId = "vcc.tracking.demo"
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // URL server tracking. Mặc định là server giả trên máy tính (python3 tools/mock_server.py +
        // adb reverse tcp:8000 tcp:8000), không ghi vào dữ liệu thật. Đổi server: ./gradlew installDebug -PtrackingUrl=<url>
        val trackingUrl = providers.gradleProperty("trackingUrl").getOrElse("http://127.0.0.1:8000/tracking")
        buildConfigField("String", "TRACKING_URL", "\"$trackingUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            // Bật R8 như một app thật: rule giữ class event / proto do SDK tự gộp, app không cần thêm.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Mặc định bản release KHÔNG ký (chỉ để xem R8 build được). Muốn cài thử trên máy:
            // ./gradlew installRelease -PsignReleaseWithDebugKey=true (khóa debug, chỉ để thử). App thật ký bằng khóa
            // riêng, không bao giờ phát hành bản ký bằng khóa debug.
            if (providers.gradleProperty("signReleaseWithDebugKey").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    lint {
        // Demo viết chữ tiếng Việt thẳng trong code cho dễ đọc; app thật dùng string resource.
        disable += setOf("SetTextI18n", "HardcodedText")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Dòng duy nhất cần cho SDK: kéo theo phần lõi tracking, protobuf-javalite, GAID và Install Referrer.
    implementation("vcc.tracking.core:tracking-proto:2.0.0")

    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
}
