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
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "com.neddy.nnotes"
include(":androidApp")
include(":shared")
include(":desktopApp")
include(":pdfbox-desktop")
project(":pdfbox-desktop").projectDir = file("thirdparty/pdfbox-desktop")
include(":materialcolor")
project(":materialcolor").projectDir = file("thirdparty/materialcolor")
