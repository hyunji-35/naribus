import java.util.Properties

plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
}

// 관리자 비밀번호의 솔트·해시는 저장소에 올리지 않고 local.properties에서 읽는다 (README 참고)
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val adminSalt: String = localProps.getProperty("ADMIN_SALT", "")
val adminHash: String = localProps.getProperty("ADMIN_HASH", "")

android {
    namespace = "com.example.driver"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.driver"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "1.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "ADMIN_SALT", "\"$adminSalt\"")
        buildConfigField("String", "ADMIN_HASH", "\"$adminHash\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {

    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")

    //위치
    implementation("com.google.android.gms:play-services-location:21.2.0")
    //Firebase
    implementation("com.google.firebase:firebase-auth:24.0.1")
    implementation("com.google.firebase:firebase-database:20.3.0")
    implementation("com.google.firebase:firebase-firestore")
    implementation(platform("com.google.firebase:firebase-bom:34.10.0"))

}