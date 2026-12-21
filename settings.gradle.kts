pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "SalviaPicalo"

include(":app")
include(":core-model")
include(":core-security")
include(":core-media")
include(":core-network")
include(":core-database")
include(":providers:provider-api-contract")
include(":providers:provider-youcam")
include(":providers:provider-gradio-hf")
include(":providers:provider-lightx")
include(":providers:provider-rapidapi")
include(":providers:provider-gemini")
include(":providers:provider-wavespeed")
include(":providers:provider-muapi")
include(":providers:provider-cloud-ext")
include(":providers:provider-selfhosted")
