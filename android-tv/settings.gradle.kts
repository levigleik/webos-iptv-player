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

rootProject.name = "iptv-android-tv"

include(":app")
include(":core:model")
include(":core:parsers")
include(":core:domain")
include(":core:database")
include(":core:network")
include(":core:player")
include(":core:lan-server")
include(":core:designsystem")
include(":core:i18n")
include(":feature:navigation")
include(":feature:live")
include(":feature:player")
include(":feature:epg")
include(":feature:reminders")
include(":feature:home")
include(":feature:catalog")
include(":feature:search")
include(":feature:parental")
include(":feature:settings")
