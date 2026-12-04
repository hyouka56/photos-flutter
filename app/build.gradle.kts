plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "com.hyouka.photos"
 compileSdk = 35
 defaultConfig { applicationId = "com.hyouka.photos"; minSdk = 23; targetSdk = 35; versionCode = 2; versionName = "2.0.0" }
 buildTypes { release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") }; debug { applicationIdSuffix = ".debug" } }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions {
   jvmTarget = "17"
   freeCompilerArgs += "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
 }
 buildFeatures { compose = true }
 packaging { jniLibs { useLegacyPackaging = false } }
}
dependencies {
 val bom = platform("androidx.compose:compose-bom:2025.04.01")
 implementation(bom); androidTestImplementation(bom)
 implementation("androidx.activity:activity-compose:1.10.1")
 implementation("androidx.compose.ui:ui"); implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.foundation:foundation"); implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
 implementation("io.coil-kt:coil-compose:2.7.0")
 testImplementation("junit:junit:4.13.2"); debugImplementation("androidx.compose.ui:ui-tooling")
}
tasks.register<Exec>("buildRust") {
 group = "build"; workingDir(rootProject.file("native"))
 commandLine("cargo", "ndk", "-t", "arm64-v8a", "-p", "23", "--out-dir",
   project.layout.projectDirectory.dir("src/main/jniLibs").asFile.absolutePath, "build", "--release")
}
tasks.named("preBuild").configure { dependsOn("buildRust") }
