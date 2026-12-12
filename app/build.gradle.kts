plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.uit.nt118.expenseapp"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.uit.nt118.expenseapp"
        minSdk = 24
        targetSdk = 36
        // Phiên bản do CI sinh ra: mỗi lần workflow chạy thì GITHUB_RUN_NUMBER tăng 1,
        // nhờ vậy mọi APK tải từ GitHub đều có số phiên bản khác nhau và cài đè lên nhau được.
        // Build trong Android Studio (không có biến này) vẫn ra 1 / "1.0" như cũ.
        val ciRun = (System.getenv("GITHUB_RUN_NUMBER") ?: "").toIntOrNull() ?: 0
        versionCode = 1 + ciRun
        versionName = if (ciRun > 0) "1.0.$ciRun" else "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Vuốt xuống để tải lại báo cáo (thay nút "Làm mới" ở đáy màn hình)
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    // WorkManager: kiểm tra thông báo định kỳ cả khi app đã đóng
    implementation("androidx.work:work-runtime:2.10.0")
// Thư viện biểu đồ MPAndroidChart
implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
// OCR chạy trên thiết bị; ảnh hóa đơn không cần tải lên máy chủ.
implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
