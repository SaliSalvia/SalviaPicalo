plugins { alias(libs.plugins.android.library) }
android {
  namespace = "com.salviapicalo.providers.selfhosted"
  compileSdk { version = release(37) { minorApiLevel = 0 } }
  defaultConfig { minSdk = 24 }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
}
dependencies {
  implementation(project(":providers:provider-api-contract"))
  implementation(project(":core-network"))
  implementation(libs.okhttp)
  implementation(libs.kotlinx.coroutines.android)
}
