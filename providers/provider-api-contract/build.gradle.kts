plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.salviapicalo.providers.contract"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  api(project(":core-model"))
  implementation(libs.kotlinx.coroutines.core)
}
